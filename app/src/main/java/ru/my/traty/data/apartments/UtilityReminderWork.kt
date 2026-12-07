package ru.my.traty.data.apartments

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ru.my.traty.ACTION_OPEN_APARTMENTS
import ru.my.traty.MainActivity
import ru.my.traty.TratyApp
import ru.my.traty.data.recurring.canNotify
import ru.my.traty.data.utilityReminders
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

private const val CHANNEL_ID = "apartments_reminders"
private const val PREFS_NAME = "utility_reminders"
private const val KEY_METERS_EPOCH_DAY = "last_meters_day"
private const val KEY_PAYMENT_EPOCH_DAY = "last_payment_day"
private const val METERS_NOTIFICATION_ID = 2_000_001
private const val PAYMENT_NOTIFICATION_ID = 2_000_002

/**
 * Раз в сутки (около 9 утра) проверяет сроки по квартирам:
 * напоминает передать показания счётчиков и оплатить ЖКУ, если ещё не сделано.
 */
class UtilityReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!applicationContext.canNotify()) return Result.success()
        val container = (applicationContext as TratyApp).container
        val reminderSettings = container.settings.current().utilityReminders()
        if (!reminderSettings.meters.enabled && !reminderSettings.payments.enabled) return Result.success()

        val log = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = LocalDate.now()
        val due = buildUtilityReminders(
            snapshot = container.apartments.snapshot(),
            allBills = container.utilityBills.getAll(),
            templates = container.utilityBills.getAllTemplates(),
            settings = reminderSettings,
            today = today,
            lastMetersSentEpochDay = log.getLong(KEY_METERS_EPOCH_DAY, -1L),
            lastPaymentSentEpochDay = log.getLong(KEY_PAYMENT_EPOCH_DAY, -1L),
        )
        if (due.isEmpty()) return Result.success()

        ensureChannel(applicationContext)
        val manager = NotificationManagerCompat.from(applicationContext)
        for (item in due) {
            val id = notificationId(item.kind)
            val open = PendingIntent.getActivity(
                applicationContext,
                id,
                Intent(applicationContext, MainActivity::class.java)
                    .setAction(ACTION_OPEN_APARTMENTS)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(item.title)
                .setContentText(item.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(item.body))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            try {
                manager.notify(id, notification)
                log.edit().putLong(sentKey(item.kind), today.toEpochDay()).apply()
            } catch (_: SecurityException) {
                // Право на уведомления отозвали между проверкой и показом
            }
        }
        return Result.success()
    }

    private fun notificationId(kind: UtilityReminderKind): Int = when (kind) {
        UtilityReminderKind.METERS -> METERS_NOTIFICATION_ID
        UtilityReminderKind.PAYMENTS -> PAYMENT_NOTIFICATION_ID
    }

    private fun sentKey(kind: UtilityReminderKind): String = when (kind) {
        UtilityReminderKind.METERS -> KEY_METERS_EPOCH_DAY
        UtilityReminderKind.PAYMENTS -> KEY_PAYMENT_EPOCH_DAY
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL_ID, "Квартиры и ЖКУ", NotificationManager.IMPORTANCE_DEFAULT)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}

object UtilityReminderWork {
    private const val NAME = "utility-reminders"

    /** Ставит ежедневную проверку; повторный вызов ничего не меняет. Первый запуск — в ближайшие 9:00. */
    fun schedule(context: Context) {
        val now = LocalDateTime.now()
        var first = now.toLocalDate().atTime(LocalTime.of(9, 0))
        if (!first.isAfter(now)) first = first.plusDays(1)
        val request = PeriodicWorkRequestBuilder<UtilityReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, first).toMinutes(), TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
