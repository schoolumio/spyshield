package io.spyshield.app.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.spyshield.app.MainActivity
import io.spyshield.app.R
import io.spyshield.app.data.AppSettings
import io.spyshield.app.protection.AlertSink
import io.spyshield.detection.Classification
import io.spyshield.detection.DetectionEvent

/** Builds the notification text for an event. Pure and unit-tested: wording must never overclaim. */
object AlertText {
    fun title(e: DetectionEvent) = when (e.classification) {
        Classification.CONFIRMED -> "Screen capture detected"
        Classification.SUSPICIOUS -> "Potential privacy risk"
        Classification.UNKNOWN -> "Call privacy cannot be verified"
        Classification.CLEAR -> "SpyShield"
    }

    fun body(e: DetectionEvent) = when (e.classification) {
        Classification.CONFIRMED -> "Screen capture activity detected affecting SpyShield."
        Classification.SUSPICIOUS -> "Potential privacy risk: your device's recording visibility has changed. Recording is not confirmed."
        Classification.UNKNOWN -> "Your call privacy status cannot be verified. Exercise caution when sharing sensitive information."
        Classification.CLEAR -> ""
    }
}

class AlertNotifier(private val context: Context) : AlertSink {
    private val nm = NotificationManagerCompat.from(context)

    fun createChannels() {
        val sys = context.getSystemService(NotificationManager::class.java)
        sys.createNotificationChannel(
            NotificationChannel(CH_SERVICE, "Protection status", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Ongoing notice while SpyShield monitors on-device indicators." },
        )
        // Alert channels are immutable after creation on Android 8+, so each vibrate/sound combination is its own channel.
        for (vibrate in listOf(true, false)) for (sound in listOf(true, false)) {
            val ch = NotificationChannel(alertChannel(vibrate, sound), "Privacy alerts" + suffix(vibrate, sound), NotificationManager.IMPORTANCE_HIGH)
            ch.description = "Alerts about supported privacy indicators."
            ch.enableVibration(vibrate)
            if (sound) ch.setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build(),
            ) else ch.setSound(null, null)
            sys.createNotificationChannel(ch)
        }
    }

    fun canNotify(): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            nm.areNotificationsEnabled()

    override fun alert(event: DetectionEvent, settings: AppSettings) {
        if (!canNotify()) return // permission or channel denied: the in-app alert and history remain
        val open = PendingIntent.getActivity(
            context, event.id.hashCode(),
            Intent(context, MainActivity::class.java).putExtra(EXTRA_INCIDENT_ID, event.id).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, alertChannel(settings.vibrate, settings.sound))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(AlertText.title(event))
            .setContentText(AlertText.body(event))
            .setStyle(NotificationCompat.BigTextStyle().bigText(AlertText.body(event)))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE) // nothing sensitive on the lock screen
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { nm.notify(event.id.hashCode(), n) } catch (_: SecurityException) { /* revoked between check and post */ }
    }

    fun serviceNotification(): Notification =
        NotificationCompat.Builder(context, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("SpyShield protection is on")
            .setContentText("Monitoring supported on-device privacy indicators. Nothing is recorded or uploaded.")
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()

    companion object {
        const val CH_SERVICE = "protection_status"
        const val EXTRA_INCIDENT_ID = "incident_id"
        const val SERVICE_NOTIFICATION_ID = 1001
        fun alertChannel(vibrate: Boolean, sound: Boolean) = "alerts_v${if (vibrate) 1 else 0}_s${if (sound) 1 else 0}"
        private fun suffix(v: Boolean, s: Boolean) = " (" + listOfNotNull(if (v) "vibrate" else null, if (s) "sound" else null).ifEmpty { listOf("silent") }.joinToString("+") + ")"
    }
}
