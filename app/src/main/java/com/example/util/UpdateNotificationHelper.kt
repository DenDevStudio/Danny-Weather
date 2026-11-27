package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.R
import com.example.ui.i18n.AppStrings

object UpdateNotificationHelper {

    private const val CHANNEL_ID = "danny_weather_updates"
    private const val CHANNEL_EMERGENCY_ID = "danny_weather_emergency"
    private const val NOTIFICATION_ID = 2104
    private const val NOTIFICATION_EMERGENCY_ID = 2109

    fun playMarketWebUrl(packageName: String = BuildConfig.APPLICATION_ID): String =
        "https://play.google.com/store/apps/details?id=$packageName"

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun showEmergencyNotification(
        context: Context,
        title: String,
        message: String
    ) {
        if (!canPostNotifications(context)) return

        val appContext = context.applicationContext
        ensureEmergencyChannel(appContext)

        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pendingIntent = if (launchIntent != null) {
            PendingIntent.getActivity(
                appContext,
                NOTIFICATION_EMERGENCY_ID,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            null
        }

        val builder = NotificationCompat.Builder(appContext, CHANNEL_EMERGENCY_ID)
            .setSmallIcon(R.drawable.ic_update_notification)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
        if (pendingIntent != null) {
            builder.setContentIntent(pendingIntent)
        }

        try {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_EMERGENCY_ID, builder.build())
        } catch (_: SecurityException) {
            // Ignored gracefully if notification permission was revoked
        }
    }

    fun showAccountUpdateNotification(
        context: Context,
        strings: AppStrings,
        targetVersion: String
    ) {
        if (!canPostNotifications(context)) return

        val appContext = context.applicationContext
        ensureChannel(appContext, strings)

        val playUrl = playMarketWebUrl()
        val openStoreIntent = Intent(Intent.ACTION_VIEW, Uri.parse(playUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            openStoreIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val versionLabel = targetVersion.trim().ifBlank { BuildConfig.VERSION_NAME }
        val title = "${strings.accountUpdateTitle} (v$versionLabel)"
        val bodyText = "${strings.accountUpdateBody}\n${strings.playMarketLinkLabel}: $playUrl"

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_update_notification)
            .setContentTitle(title)
            .setContentText(strings.accountUpdateSubtitle)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(
                0,
                strings.openPlayMarketButton,
                pendingIntent
            )
            .build()

        try {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Ignored gracefully if notification permission was revoked
        }
    }

    private fun ensureChannel(context: Context, strings: AppStrings) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            strings.cloudUpdatesTitle,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = strings.accountUpdateSubtitle
        }
        manager.createNotificationChannel(channel)
    }

    private fun ensureEmergencyChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_EMERGENCY_ID,
            "Екстрені повідомлення / Emergency Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Термінові погодні попередження та екстрені сповіщення (${SecurityWebhookReporter.EMERGENCY_ALERT_EMAIL})"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }
}
