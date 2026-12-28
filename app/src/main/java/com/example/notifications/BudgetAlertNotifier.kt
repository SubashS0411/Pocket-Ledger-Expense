package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.BudgetAlertLevel
import com.example.domain.BudgetAlertNotificationPayload

/**
 * Play-policy-compliant local Android notification dispatcher for INR budget alerts.
 * Never crashes or throws if POST_NOTIFICATIONS is denied or disabled by the user.
 */
class BudgetAlertNotifier(context: Context) {

    private val appContext = context.applicationContext

    init {
        ensureChannel()
    }

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = appContext.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                appContext.getString(R.string.budget_alert_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = appContext.getString(R.string.budget_alert_channel_desc)
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun areNotificationsEnabled(): Boolean {
        return hasNotificationPermission() &&
            NotificationManagerCompat.from(appContext).areNotificationsEnabled()
    }

    fun notifyAlerts(payloads: List<BudgetAlertNotificationPayload>): Set<String> {
        if (payloads.isEmpty() || !areNotificationsEnabled()) return emptySet()
        ensureChannel()
        val manager = NotificationManagerCompat.from(appContext)
        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            1001,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val postedKeys = mutableSetOf<String>()
        payloads.forEach { alert ->
            val priority = if (alert.level == BudgetAlertLevel.EXCEEDED_100) {
                NotificationCompat.PRIORITY_HIGH
            } else {
                NotificationCompat.PRIORITY_DEFAULT
            }
            val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_budget_alert)
                .setContentTitle(alert.title)
                .setContentText(alert.message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(alert.message))
                .setPriority(priority)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()
            try {
                manager.notify(alert.dedupKey.hashCode(), notification)
                postedKeys.add(alert.dedupKey)
            } catch (_: SecurityException) {
                return postedKeys
            }
        }
        return postedKeys
    }

    companion object {
        const val CHANNEL_ID = "budget_alerts"
    }
}
