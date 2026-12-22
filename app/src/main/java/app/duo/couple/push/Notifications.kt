package app.duo.couple.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.duo.couple.MainActivity
import app.duo.couple.R

object Notifications {
    const val CH_SERVICE = "duo_service"
    const val CH_MESSAGES = "duo_messages"
    const val CH_QUIET = "duo_messages_quiet"
    const val ID_SERVICE = 4001
    const val ID_MESSAGE = 4002

    fun createChannels(c: Context) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CH_SERVICE, c.getString(R.string.channel_service), NotificationManager.IMPORTANCE_LOW).apply {
                description = c.getString(R.string.channel_service_desc)
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_MESSAGES, c.getString(R.string.channel_messages), NotificationManager.IMPORTANCE_HIGH).apply {
                description = c.getString(R.string.channel_messages_desc)
                enableVibration(true)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_QUIET, c.getString(R.string.channel_messages_quiet), NotificationManager.IMPORTANCE_LOW).apply {
                description = c.getString(R.string.channel_messages_quiet_desc)
                setShowBadge(true)
            },
        )
    }

    fun openAppIntent(c: Context, requestCode: Int = 0): PendingIntent =
        PendingIntent.getActivity(
            c, requestCode,
            Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** A normal notification for a new message. [quiet] means the overlay already showed it. */
    fun showMessage(c: Context, sender: String, text: String, quiet: Boolean) {
        val nm = NotificationManagerCompat.from(c)
        if (!nm.areNotificationsEnabled()) return
        val n = NotificationCompat.Builder(c, if (quiet) CH_QUIET else CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_duo)
            .setContentTitle(sender.ifBlank { "DUO" })
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent(c, 10))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(if (quiet) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)
            .build()
        try {
            nm.notify(ID_MESSAGE, n)
        } catch (e: SecurityException) {
            // POST_NOTIFICATIONS revoked between the check and the call
        }
    }

    fun clearMessages(c: Context) = NotificationManagerCompat.from(c).cancel(ID_MESSAGE)
}
