package pk.org.x.stickerport

import android.app.Application
import android.os.StrictMode
import android.util.Log
import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.di.AppContainer
import pk.org.x.stickerport.crash.CrashReports
import pk.org.x.stickerport.ui.editor.BundledFonts
import pk.org.x.stickerport.reminder.ReminderScheduler
import pk.org.x.stickerport.update.UpdateScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class StickerPortApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashReports.install(this)
        AppPreferences(this).applyTheme()
        container = AppContainer(this)
        BundledFonts.init(this)
        UpdateScheduler.apply(this, container.preferences.updateNotifications)
        ReminderScheduler.apply(this, container.preferences.occasionReminders)
        // Packs in the bin longer than a week go for good.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { container.packBin.purgeExpired() }

        if (BuildConfig.DEBUG) {
            setupStrictMode()
        }
    }

    private fun setupStrictMode() {
        Log.w("StickerPort:Validation", "🔥 Strict Mode Enabled for Media & JNI Profiling")

        // Track UI thread blocks & latency
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .detectCustomSlowCalls() // Native encoding shouldn't block main
                .penaltyLog()
                .penaltyFlashScreen() // Obvious visual indicator on dev builds
                .build()
        )

        // Track Memory Boundaries, IO handles and Native Object lifecycles
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedSqlLiteObjects()
                .detectLeakedClosableObjects()      // Specifically looking for MediaCodec/Surface/FileDescriptors
                .detectActivityLeaks()
                .detectLeakedRegistrationObjects()
                .detectCleartextNetwork()
                .penaltyLog()
                // .penaltyDeath() // We'll disable death until the stress test finishes otherwise it halts the batch
                .build()
        )
    }
}
