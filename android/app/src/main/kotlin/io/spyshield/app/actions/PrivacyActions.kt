package io.spyshield.app.actions

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import io.spyshield.app.monitor.AppCatalog

/** Outcome shown verbatim to the user. [effective] is false whenever we cannot guarantee an effect. */
data class ActionResult(val effective: Boolean, val message: String)

/**
 * Quick actions. Each one uses a documented OS capability or hands the user to the right system screen.
 * None of them silently controls another app, and none claims to.
 */
class PrivacyActions(private val context: Context) {
    companion object {
        const val WARNING_TEXT = "Privacy heads-up: my privacy app flagged that this call may be at risk of being recorded " +
            "(it cannot be sure). Please be careful what you share, and consider ending the call and continuing another way."
    }


    /** Requests the system microphone mute. Calls in other apps are NOT guaranteed to honour it. */
    fun muteMicrophone(): ActionResult = try {
        val am = context.getSystemService(AudioManager::class.java)
        am.isMicrophoneMute = true
        ActionResult(
            am.isMicrophoneMute,
            if (am.isMicrophoneMute) "Microphone mute requested. Other apps may not respect it — also mute inside your call app."
            else "Android did not apply the mute. Use the mute button inside your call app.",
        )
    } catch (e: SecurityException) {
        ActionResult(false, "Android did not allow this. Use the mute button inside your call app.")
    }

    fun unmuteMicrophone() {
        runCatching { context.getSystemService(AudioManager::class.java).isMicrophoneMute = false }
    }

    /** Apps cannot disable the camera. Opens system privacy settings, where the user can. */
    fun openCameraPrivacy(): ActionResult {
        launch(Intent(Settings.ACTION_PRIVACY_SETTINGS))
        return ActionResult(false, "SpyShield cannot disable your camera. Opened Privacy settings — Android 12+ also has a camera toggle in Quick Settings.")
    }

    /** Cellular calls only, with the user's ANSWER_PHONE_CALLS permission. May be refused by OEMs. */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun endCellularCall(): ActionResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) {
            return ActionResult(false, "Permission to end calls is not granted. End the call from your phone app.")
        }
        return try {
            val ended = context.getSystemService(TelecomManager::class.java).endCall()
            if (ended) ActionResult(true, "Call ended.") else ActionResult(false, "Android did not end the call. Use your phone app.")
        } catch (e: SecurityException) {
            ActionResult(false, "Android refused. End the call from your phone app.")
        }
    }

    /** Opens WhatsApp so the user can manage their call. SpyShield cannot mute, hide or end WhatsApp calls. */
    fun openWhatsApp(): ActionResult {
        val pm = context.packageManager
        val pkg = AppCatalog.whatsappPackages.firstOrNull { pm.getLaunchIntentForPackage(it) != null }
            ?: return ActionResult(false, "WhatsApp is not installed.")
        launch(pm.getLaunchIntentForPackage(pkg)!!)
        return ActionResult(true, "Opened WhatsApp. Manage mute, camera and the call there — SpyShield cannot control it.")
    }

    /** Opens the system share sheet with a pre-written warning. The user picks the app/chat and sends it; we never send anything. */
    fun warnOtherParty(): ActionResult {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, WARNING_TEXT)
        launch(Intent.createChooser(send, "Warn the other person"))
        return ActionResult(true, "Choose where to send the warning. Nothing is sent until you press send.")
    }

    fun openNotificationListenerSettings() = launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    fun openUsageAccessSettings() = launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    fun openAppSettings() = launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
    fun openBatteryOptimizationSettings() = launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

    private fun launch(i: Intent) {
        runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
