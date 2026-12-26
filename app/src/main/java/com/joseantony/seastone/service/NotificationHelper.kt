package com.joseantony.seastone.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import com.joseantony.seastone.focus.counted
import android.os.Build
import androidx.core.app.NotificationCompat
import com.joseantony.seastone.MainActivity
import com.joseantony.seastone.R
import com.joseantony.seastone.focus.FocusState

class NotificationHelper(private val context: Context) {

    companion object {
        const val CHANNEL_ID_GENERAL = "seastone_general"
        const val CHANNEL_ID_REMINDERS = "seastone_reminders"
        const val CHANNEL_ID_SERVICE = "seastone_service"

        const val NOTIFICATION_ID_SERVICE = 1
        const val NOTIFICATION_ID_REMINDER = 2
        private const val NOTIFICATION_ID_LIMIT = 1004
        const val NOTIFICATION_ID_FOCUS_ENDING = 3
    }

    init {
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channels = listOf(
                NotificationChannel(
                    CHANNEL_ID_GENERAL,
                    "General",
                    NotificationManager.IMPORTANCE_DEFAULT
                ),
                NotificationChannel(
                    CHANNEL_ID_REMINDERS,
                    "Reminders",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Before a seal starts or ends"
                },
                NotificationChannel(
                    CHANNEL_ID_SERVICE,
                    "Keeping watch",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shown while apps are sealed"
                }
            )

            val notificationManager = context.getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannels(channels)
        }
    }

    fun createServiceNotification(): android.app.Notification {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_ID_SERVICE)
            .setContentTitle("Seastone is keeping watch")
            .setContentText(
                if (FocusState.get(context).nightEndsAt() != null) {
                    "Night seal is on"
                } else {
                    "Your picked apps are sealed"
                }
            )
            .setSmallIcon(R.drawable.ic_stat_stone)
            .setColor(context.getColor(R.color.stone_dark))
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun showNightStartingSoonNotification() {
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_REMINDERS)
            .setContentTitle("Night seal starts soon")
            .setContentText("It starts in 10 minutes. Finish up.")
            .setSmallIcon(R.drawable.ic_stat_stone)
            .setColor(context.getColor(R.color.stone_dark))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager.notify(NOTIFICATION_ID_REMINDER, notification)
    }

    fun showTimeLeft(packageName: String, minutes: Long) {
        val left = counted(minutes, "minute")
        val name = try {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            packageName
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID_REMINDERS)
            .setContentTitle("$left left")
            .setContentText("$name closes in $left.")
            .setSmallIcon(R.drawable.ic_stat_stone)
            .setColor(context.getColor(R.color.stone_dark))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID_LIMIT, notification)
        // Seen even where notifications were not allowed.
        Toast.makeText(context, "$left left for $name", Toast.LENGTH_LONG).show()
    }

    fun showFocusEndingSoonNotification() {
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_REMINDERS)
            .setContentTitle("Seal all ends soon")
            .setContentText("Your apps open again in 10 minutes.")
            .setSmallIcon(R.drawable.ic_stat_stone)
            .setColor(context.getColor(R.color.stone_dark))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager.notify(NOTIFICATION_ID_FOCUS_ENDING, notification)
    }

    fun cancelNotification(notificationId: Int) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager.cancel(notificationId)
    }
}
