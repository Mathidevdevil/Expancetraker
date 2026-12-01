package com.spendwise.app.loans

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
import androidx.work.*
import com.spendwise.app.MainActivity
import com.spendwise.app.R
import com.spendwise.app.data.local.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Daily 9:00 AM WorkManager worker for EMI payment reminders:
 * - Fires 3 days before due date and on the due date itself for active loans with reminders ON.
 * - Requests zero permissions silently; only posts if POST_NOTIFICATIONS is granted.
 */
class LoanReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val db = AppDatabase.getDatabase(context, CoroutineScope(SupervisorJob() + Dispatchers.IO))
        val loans = db.loanDao().getAllLoansOnce()
        val today = LocalDate.now()

        val dueAlerts = mutableListOf<Triple<String, String, Long>>() // title, text, notificationId

        for (loan in loans) {
            if (!loan.reminderEnabled || loan.status.equals("Closed", ignoreCase = true)) continue
            val payments = db.loanPaymentDao().getPaymentsForLoanOnce(loan.id)
            val summary = LoanCalculator.calculateSummary(
                loan = LoanCalcInput(
                    id = loan.id,
                    name = loan.name,
                    lender = loan.lender,
                    type = loan.type,
                    principalPaise = loan.principalPaise,
                    interestRateBps = loan.interestRateBps,
                    tenureMonths = loan.tenureMonths,
                    startDate = loan.startDate,
                    emiAmountPaise = loan.emiAmountPaise,
                    isCustomEmi = loan.isCustomEmi,
                    emiDueDay = loan.emiDueDay,
                    status = loan.status
                ),
                payments = payments.map {
                    LoanCalcPayment(it.id, it.date, it.amountPaise, it.kind, it.partPaymentMode, it.linkedTransactionId)
                },
                today = today
            )

            val nextDueIso = summary.nextDueDate ?: continue
            val nextDueDate = runCatching { LocalDate.parse(nextDueIso) }.getOrNull() ?: continue
            val amountStr = LoanCalculator.formatInrPaise(summary.nextDueAmountPaise)
            val daysUntil = java.time.temporal.ChronoUnit.DAYS.between(today, nextDueDate)

            when (daysUntil) {
                3L -> dueAlerts.add(
                    Triple(
                        "EMI due in 3 days: ${loan.name}",
                        "$amountStr (${loan.lender}) due on ${LoanCalculator.formatDateDisplay(nextDueIso)}",
                        loan.id.hashCode().toLong()
                    )
                )
                0L -> dueAlerts.add(
                    Triple(
                        "EMI due today: ${loan.name}",
                        "$amountStr (${loan.lender}) is due today",
                        (loan.id + "_due").hashCode().toLong()
                    )
                )
            }
        }

        if (dueAlerts.isNotEmpty() && hasNotificationPermission(context)) {
            ensureNotificationChannel(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("open_route", "loans")
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                1001,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val manager = NotificationManagerCompat.from(context)
            for ((title, body, idLong) in dueAlerts) {
                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .build()
                runCatching { manager.notify(idLong.toInt(), notification) }
            }
        }

        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "spendwise_daily_emi_reminders_9am"
        private const val CHANNEL_ID = "spendwise_emi_reminders"

        fun hasNotificationPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        private fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Loans & EMI Reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Reminders 3 days before and on your EMI due dates at 9:00 AM"
                }
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.createNotificationChannel(channel)
            }
        }

        fun scheduleDaily9Am(context: Context) {
            val now = LocalDateTime.now()
            val todayNine = LocalDateTime.of(now.toLocalDate(), LocalTime.of(9, 0))
            val nextRun = if (now.isBefore(todayNine)) todayNine else todayNine.plusDays(1)
            val initialDelayMinutes = Duration.between(now, nextRun).toMinutes().coerceAtLeast(1L)

            val request = PeriodicWorkRequestBuilder<LoanReminderWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
