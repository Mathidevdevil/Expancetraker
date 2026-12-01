package com.spendwise.app.budgets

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
import com.spendwise.app.MainActivity
import com.spendwise.app.R
import com.spendwise.app.util.CurrencyFormatter
import com.spendwise.app.util.PendingBudgetThresholdAlert

object BudgetAlertManager {
    private const val CHANNEL_ID = "spendwise_budget_alerts"

    fun dispatchAlerts(
        context: Context,
        alerts: List<PendingBudgetThresholdAlert>,
        categoryNames: Map<String, String>,
        currencySymbol: String
    ) {
        if (alerts.isEmpty() || !hasNotificationPermission(context)) return
        ensureNotificationChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_route", "budgets")
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            2041,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val mgr = NotificationManagerCompat.from(context)
        for (alert in alerts) {
            val catName = categoryNames[alert.categoryId] ?: "Category"
            val spentStr = CurrencyFormatter.format(alert.spent, currencySymbol, false)
            val limitStr = CurrencyFormatter.format(alert.limit, currencySymbol, false)
            val title = if (alert.threshold >= 100) {
                "Budget exceeded: $catName"
            } else {
                "80% budget alert: $catName"
            }
            val body = if (alert.threshold >= 100) {
                val over = (alert.spent - alert.limit).coerceAtLeast(0.0)
                val overStr = CurrencyFormatter.format(over, currencySymbol, false)
                "$spentStr spent ($overStr over your $limitStr limit)"
            } else {
                "${alert.percent.toInt()}% used ($spentStr of $limitStr)"
            }

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            val notificationId = ("budget_${alert.categoryId}_${alert.monthStart}_${alert.threshold}").hashCode()
            runCatching { mgr.notify(notificationId, notification) }
        }
    }

    private fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Monthly Budget Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Once-per-month alerts when a category reaches 80% or 100% of its budget"
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
