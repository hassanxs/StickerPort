package pk.org.x.stickerport.update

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
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import pk.org.x.stickerport.MainActivity
import pk.org.x.stickerport.R
import pk.org.x.stickerport.StickerPortApplication
import java.util.concurrent.TimeUnit

/**
 * Checks GitHub for a new version while the app is closed, about twice a day and only on a network,
 * and posts a notification once per new version. Tapping it opens the update sheet.
 */
class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as StickerPortApplication).container
        val preferences = container.preferences
        if (!preferences.updateNotifications) return Result.success()
        val result = container.updateManager.checkForUpdate(force = false)
        if (result is UpdateCheckResult.UpdateAvailable && result.release.versionName != preferences.notifiedUpdateVersion) {
            if (UpdateNotifier.show(applicationContext, result.release.versionName)) {
                preferences.notifiedUpdateVersion = result.release.versionName
            }
        }
        return Result.success()
    }
}

/** Starts or stops the background check. */
object UpdateScheduler {
    private const val WORK_NAME = "update_check"
    private const val INTERVAL_HOURS = 12L
    private const val FLEX_HOURS = 3L

    fun apply(context: Context, enabled: Boolean) {
        val work = WorkManager.getInstance(context)
        if (!enabled || !isUpdateSourceConfigured()) {
            work.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(INTERVAL_HOURS, TimeUnit.HOURS, FLEX_HOURS, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        work.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}

/** The "update available" notification. */
object UpdateNotifier {
    const val CHANNEL_ID = "app_updates"
    const val EXTRA_SHOW_UPDATE = "show_update"
    private const val NOTIFICATION_ID = 2001

    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID, context.getString(R.string.notification_channel_updates), NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = context.getString(R.string.notification_channel_updates_desc) }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    /** Posts the notification; false when notifications are not allowed. */
    fun show(context: Context, versionName: String): Boolean {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val manager = NotificationManagerCompat.from(context)
        if (!allowed || !manager.areNotificationsEnabled()) return false
        createChannel(context)
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_SHOW_UPDATE, true)
        val tap = PendingIntent.getActivity(
            context, NOTIFICATION_ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.update_notification_title, versionName))
            .setContentText(context.getString(R.string.update_notification_text))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        @Suppress("MissingPermission") // checked above
        manager.notify(NOTIFICATION_ID, notification)
        return true
    }

    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
}
