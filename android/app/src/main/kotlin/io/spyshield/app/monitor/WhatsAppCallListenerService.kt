package io.spyshield.app.monitor

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dagger.hilt.android.AndroidEntryPoint
import io.spyshield.app.protection.ProtectionCoordinator
import javax.inject.Inject

/**
 * Decides whether a notification indicates a WhatsApp call. Uses ONLY the package name, the
 * notification category and whether it is ongoing. Titles, text, people and message content are never
 * read, so audio vs video cannot be determined reliably and is reported as unknown.
 */
object WhatsAppNotificationClassifier {
    const val CATEGORY_CALL = "call"
    fun isCallNotification(packageName: String, category: String?, ongoing: Boolean) =
        packageName in AppCatalog.whatsappPackages && category == CATEGORY_CALL && ongoing
}

/** Active only if the user enabled it in Settings > Notifications > Device & app notifications. */
@AndroidEntryPoint
class WhatsAppCallListenerService : NotificationListenerService() {
    @Inject lateinit var coordinator: ProtectionCoordinator
    private val activeKeys = mutableSetOf<String>()

    override fun onListenerConnected() {
        coordinator.onWhatsAppListenerConnected(true)
        runCatching { activeNotifications }.getOrNull()?.forEach { consider(it, posted = true) }
    }

    override fun onListenerDisconnected() {
        activeKeys.clear()
        coordinator.onWhatsAppListenerConnected(false)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = consider(sbn, posted = true)
    override fun onNotificationRemoved(sbn: StatusBarNotification) = consider(sbn, posted = false)

    private fun consider(sbn: StatusBarNotification, posted: Boolean) {
        if (sbn.packageName !in AppCatalog.whatsappPackages) return // never look at other apps
        val n = sbn.notification
        val isCall = WhatsAppNotificationClassifier.isCallNotification(sbn.packageName, n.category, sbn.isOngoing)
        val key = sbn.key
        val before = activeKeys.isNotEmpty()
        if (posted && isCall) activeKeys += key else activeKeys -= key
        val after = activeKeys.isNotEmpty()
        if (before != after) coordinator.onWhatsAppCall(after)
    }
}
