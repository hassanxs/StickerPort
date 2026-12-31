package pk.org.x.stickerport.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import pk.org.x.stickerport.MainActivity
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.ui.editor.OccasionDay
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Month
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.util.concurrent.TimeUnit

/** A note before a day people send stickers on; [days] are the occasion stickers it opens, first. */
enum class Reminder(@StringRes val title: Int, @StringRes val text: Int, val days: List<OccasionDay>) {
    JUMMA(R.string.reminder_jumma_title, R.string.reminder_jumma_text, listOf(OccasionDay.JUMMA)),
    RAMADAN(R.string.reminder_ramadan_title, R.string.reminder_ramadan_text, listOf(OccasionDay.RAMADAN)),
    EID(R.string.reminder_eid_title, R.string.reminder_eid_text, listOf(OccasionDay.EID, OccasionDay.CHAAND_RAAT)),
    EID_ADHA(R.string.reminder_eid_adha_title, R.string.reminder_eid_adha_text, listOf(OccasionDay.EID_ADHA)),
    PAKISTAN_DAY(R.string.reminder_pakistan_day_title, R.string.reminder_pakistan_day_text, listOf(OccasionDay.PAKISTAN)),
    AZADI(R.string.reminder_azadi_title, R.string.reminder_azadi_text, listOf(OccasionDay.AZADI, OccasionDay.PAKISTAN))
}

/**
 * Which reminder, if any, is due on a day. Islamic dates come from the Umm al-Qura calendar; the moon
 * is often sighted a day later in Pakistan, so the notes say a day is near rather than naming it.
 */
object OccasionCalendar {
    private const val RAMADAN = 9
    private const val DHUL_HIJJAH = 12
    private const val LAST_FAST = 29
    private const val ARAFAH = 9
    private const val PAKISTAN_DAY_EVE = 22
    private const val AZADI_EVE = 13

    fun dueOn(date: LocalDate): Reminder? = islamicDue(date) ?: when {
        date.month == Month.AUGUST && date.dayOfMonth == AZADI_EVE -> Reminder.AZADI
        date.month == Month.MARCH && date.dayOfMonth == PAKISTAN_DAY_EVE -> Reminder.PAKISTAN_DAY
        date.dayOfWeek == DayOfWeek.FRIDAY -> Reminder.JUMMA
        else -> null
    }

    private fun islamicDue(date: LocalDate): Reminder? = try {
        val today = HijrahDate.from(date)
        val tomorrow = HijrahDate.from(date.plusDays(1))
        val month = today.get(ChronoField.MONTH_OF_YEAR)
        val day = today.get(ChronoField.DAY_OF_MONTH)
        when {
            tomorrow.get(ChronoField.MONTH_OF_YEAR) == RAMADAN && tomorrow.get(ChronoField.DAY_OF_MONTH) == 1 -> Reminder.RAMADAN
            month == RAMADAN && day == LAST_FAST -> Reminder.EID
            month == DHUL_HIJJAH && day == ARAFAH -> Reminder.EID_ADHA
            else -> null
        }
    } catch (_: DateTimeException) {
        null // outside the years the calendar knows
    }
}

/** Looks twice a day, about 9:00 and 21:00, for a reminder due today, and shows it once. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val prefs = AppPreferences(applicationContext)
        val now = LocalDateTime.now()
        // never in the night
        val due = if (prefs.occasionReminders && now.hour in FIRST_HOUR..LAST_HOUR) OccasionCalendar.dueOn(now.toLocalDate()) else null
        val key = due?.let { "${now.toLocalDate()}:${it.name}" }
        if (due != null && prefs.lastReminder != key && ReminderNotifier.show(applicationContext, due)) prefs.lastReminder = key
        return Result.success()
    }

    private companion object {
        const val FIRST_HOUR = 8
        const val LAST_HOUR = 21
    }
}

/** Starts or stops the reminder checks. */
object ReminderScheduler {
    private const val WORK_NAME = "occasion_reminders"
    private const val INTERVAL_HOURS = 12L
    private const val MORNING = 9
    private const val EVENING = 21
    private val TIMES = listOf(LocalTime.of(MORNING, 0), LocalTime.of(EVENING, 0))

    fun apply(context: Context, enabled: Boolean) {
        val work = WorkManager.getInstance(context)
        if (!enabled) {
            work.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(INTERVAL_HOURS, TimeUnit.HOURS)
            .setInitialDelay(untilNextCheck(LocalDateTime.now()))
            .build()
        work.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** How long from [now] to the next 9:00 or 21:00. */
    fun untilNextCheck(now: LocalDateTime): Duration {
        val next = TIMES.map { now.toLocalDate().atTime(it) }.firstOrNull { it.isAfter(now) }
            ?: now.toLocalDate().plusDays(1).atTime(TIMES.first())
        return Duration.between(now, next)
    }
}

/** The reminder notification; tapping it opens a new text sticker with the day's stickers at the top. */
object ReminderNotifier {
    const val CHANNEL_ID = "occasion_reminders"
    const val EXTRA_REMINDER = "occasion_reminder"
    private const val NOTIFICATION_ID = 2002

    private fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID, context.getString(R.string.notification_channel_reminders), NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = context.getString(R.string.notification_channel_reminders_desc) }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    /** Posts the notification; false when notifications are not allowed. */
    fun show(context: Context, reminder: Reminder): Boolean {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val manager = NotificationManagerCompat.from(context)
        if (!allowed || !manager.areNotificationsEnabled()) return false
        createChannel(context)
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_REMINDER, reminder.name)
        val tap = PendingIntent.getActivity(
            context, NOTIFICATION_ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(reminder.title))
            .setContentText(context.getString(reminder.text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(reminder.text)))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        @Suppress("MissingPermission") // checked above
        manager.notify(NOTIFICATION_ID, notification)
        return true
    }
}
