package pk.org.x.stickerport

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import androidx.core.os.bundleOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.databinding.ActivityMainBinding
import pk.org.x.stickerport.data.signal.SignalLink
import pk.org.x.stickerport.ui.importpack.SignalImportFragment
import pk.org.x.stickerport.ui.importpack.TelegramImportFragment
import pk.org.x.stickerport.ui.importpack.TelegramLink
import pk.org.x.stickerport.ui.manual.ManualUploadFragment
import pk.org.x.stickerport.crash.CrashAsk
import pk.org.x.stickerport.reminder.Reminder
import pk.org.x.stickerport.reminder.ReminderNotifier
import pk.org.x.stickerport.update.UpdateBottomSheetDialogFragment
import pk.org.x.stickerport.update.UpdateCheckResult
import pk.org.x.stickerport.update.UpdateNotifier
import pk.org.x.stickerport.ui.whatsnew.WhatsNewSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    companion object {
        const val PREFS = AppPreferences.PREFS_NAME
        const val KEY_ONBOARDING_DONE = "onboarding_complete"
        private const val KEY_STARTUP_UPDATE_CHECKED = "startup_update_checked"
        private const val ACTION_TEXT_STICKER = "pk.org.x.stickerport.action.TEXT_STICKER"
        private const val ACTION_EDIT_PHOTO = "pk.org.x.stickerport.action.EDIT_PHOTO"
        private const val ACTION_PASTE_LINK = "pk.org.x.stickerport.action.PASTE_LINK"
        private val TOP_LEVEL = setOf(R.id.homeFragment, R.id.storageManagementFragment, R.id.settingsFragment)
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController
    private var isTopLevel = true
    private var lastInsets: WindowInsetsCompat? = null
    private var startupUpdateChecked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        startupUpdateChecked = savedInstanceState?.getBoolean(KEY_STARTUP_UPDATE_CHECKED) == true
        val navHost = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        navController = navHost.navController
        val graph = navController.navInflater.inflate(R.navigation.nav_graph)
        val onboarded = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ONBOARDING_DONE, false)
        graph.setStartDestination(if (onboarded) R.id.homeFragment else R.id.onboardingFragment)

        navController.addOnDestinationChangedListener { _, destination, _ ->
            isTopLevel = destination.id in TOP_LEVEL
            applyBottomInsets(binding.root)
            ViewCompat.requestApplyInsets(binding.root)
            if (destination.id == R.id.homeFragment && !startupUpdateChecked) {
                startupUpdateChecked = true
                // After an update: what's new first; the next update, if any, waits for the next start.
                val container = (application as StickerPortApplication).container
                val prefs = container.preferences
                // A crash report waiting comes first; what's new and the update check wait for the next start.
                if (!CrashAsk.showIfPending(this, container) && !WhatsNewSheet.showIfUpdated(prefs, supportFragmentManager)) {
                    checkForUpdatesAtStartup()
                }
            }
        }
        navController.setGraph(graph, null) // restores the saved back stack after recreation

        binding.bottomNavigation.setupWithNavController(navController)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            lastInsets = insets
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            applyBottomInsets(view)
            insets
        }
        binding.root.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            applyBottomInsets(view)
        }

        val manager = (application as StickerPortApplication).container.updateManager
        lifecycleScope.launch(Dispatchers.IO) { manager.restoreCachedRelease() } // the in-app notice, without asking GitHub
        lifecycleScope.launch {
            manager.availableRelease.collect { release ->
                binding.bottomNavigation.getOrCreateBadge(R.id.settingsFragment).isVisible = release != null
            }
        }
        if (savedInstanceState == null) {
            lifecycleScope.launch(Dispatchers.IO) { manager.cleanupStaleApks() }
            openSharedLink(intent)
            showUpdateFromNotification(intent)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_STARTUP_UPDATE_CHECKED, startupUpdateChecked)
    }

    private fun checkForUpdatesAtStartup() {
        val manager = (application as StickerPortApplication).container.updateManager
        lifecycleScope.launch {
            val result = manager.checkForUpdate(force = false)
            val prefs = (application as StickerPortApplication).container.preferences
            // Checked on every start, but the sheet opens once per version; the Home card stays.
            if (result is UpdateCheckResult.UpdateAvailable && canShowUpdateSheet() &&
                result.release.versionName != prefs.updateSheetShownVersion
            ) {
                prefs.updateSheetShownVersion = result.release.versionName
                UpdateBottomSheetDialogFragment.newInstance(manualCheck = false)
                    .show(supportFragmentManager, UpdateBottomSheetDialogFragment.TAG)
            }
        }
    }

    private fun canShowUpdateSheet(): Boolean =
        navController.currentDestination?.id != R.id.onboardingFragment &&
            !supportFragmentManager.isStateSaved &&
            supportFragmentManager.findFragmentByTag(UpdateBottomSheetDialogFragment.TAG) == null

    /**
     * Pads only the portion of the IME or system bar that actually overlaps our root view.
     * Devices where windowSoftInputMode=adjustResize already shrinks the window have 0 overlap,
     * preventing double-padding from squeezing ScrollViews to zero height.
     */
    private fun applyBottomInsets(rootView: View) {
        val insets = lastInsets ?: return
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
        val imeOpen = insets.isVisible(WindowInsetsCompat.Type.ime()) && ime.bottom > 0

        val showNavBar = isTopLevel && !imeOpen
        binding.bottomNavigation.isVisible = showNavBar
        binding.bottomNavDivider.isVisible = showNavBar

        val targetBottom = when {
            imeOpen -> overlapFromWindowBottom(rootView, ime.bottom)
            showNavBar -> 0
            else -> overlapFromWindowBottom(rootView, bars.bottom)
        }
        if (binding.navHostFragment.paddingBottom != targetBottom) {
            binding.navHostFragment.updatePadding(bottom = targetBottom)
        }
    }

    private fun overlapFromWindowBottom(view: View, insetBottom: Int): Int {
        if (view.height == 0 || insetBottom <= 0) return 0
        val decorHeight = view.rootView.height
        if (decorHeight == 0) return insetBottom
        val loc = IntArray(2)
        view.getLocationInWindow(loc)
        val viewBottom = loc[1] + view.height
        return (viewBottom - (decorHeight - insetBottom)).coerceAtLeast(0)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openSharedLink(intent)
        showUpdateFromNotification(intent)
    }

    /** The update notification was tapped: open the update sheet. */
    private fun showUpdateFromNotification(intent: Intent?) {
        if (intent?.getBooleanExtra(UpdateNotifier.EXTRA_SHOW_UPDATE, false) != true) return
        intent.removeExtra(UpdateNotifier.EXTRA_SHOW_UPDATE)
        startupUpdateChecked = true // the sheet is opening anyway
        val manager = (application as StickerPortApplication).container.updateManager
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { manager.restoreCachedRelease() }
            if (manager.availableRelease.value != null && canShowUpdateSheet()) {
                UpdateBottomSheetDialogFragment.newInstance(manualCheck = false)
                    .show(supportFragmentManager, UpdateBottomSheetDialogFragment.TAG)
            }
        }
    }

    /**
     * Opens the import screen for a pack link shared to the app or opened from t.me, or the create
     * screen for a .wastickers file opened in or shared from a file manager.
     */
    private fun openSharedLink(intent: Intent?) {
        if (openReminder(intent) || openShortcut(intent)) return
        val media = sharedMediaOf(intent)
        val file = sharedFileOf(intent)
        val link = sharedLinkOf(intent)
        when {
            media.isNotEmpty() -> navController.navigate(
                R.id.action_global_manualUploadFragment,
                bundleOf(
                    ManualUploadFragment.ARG_SHARED_URIS to ArrayList(media.map { it.toString() }),
                    ManualUploadFragment.ARG_EDIT_FIRST to (media.size == 1)
                )
            )
            file != null -> navController.navigate(
                R.id.action_global_manualUploadFragment,
                bundleOf(ManualUploadFragment.ARG_WASTICKERS_URI to file.toString())
            )
            link != null && SignalLink.parse(link) != null -> navController.navigate(
                R.id.action_global_signalImportFragment,
                bundleOf(SignalImportFragment.ARG_LINK to link)
            )
            link != null -> navController.navigate(
                R.id.action_global_telegramImportFragment,
                bundleOf(TelegramImportFragment.ARG_LINK to link)
            )
        }
    }

    /** An occasion reminder was tapped: a new text sticker, the day's ready-made ones at the top. */
    private fun openReminder(intent: Intent?): Boolean {
        val reminder = intent?.getStringExtra(ReminderNotifier.EXTRA_REMINDER)
            ?.let { name -> Reminder.entries.firstOrNull { it.name == name } } ?: return false
        intent.removeExtra(ReminderNotifier.EXTRA_REMINDER)
        navController.navigate(
            R.id.action_global_manualUploadFragment,
            bundleOf(
                ManualUploadFragment.ARG_START_TEXT to true,
                ManualUploadFragment.ARG_OCCASION_DAYS to reminder.days.joinToString(",") { it.name }
            )
        )
        return true
    }

    /** The launcher's long-press shortcuts; true when [intent] was one. */
    private fun openShortcut(intent: Intent?): Boolean {
        val args = when (intent?.action) {
            ACTION_TEXT_STICKER -> bundleOf(ManualUploadFragment.ARG_START_TEXT to true)
            ACTION_EDIT_PHOTO -> bundleOf(ManualUploadFragment.ARG_PICK_PHOTO to true)
            ACTION_PASTE_LINK -> {
                navController.navigate(R.id.action_global_telegramImportFragment, bundleOf(TelegramImportFragment.ARG_PASTE to true))
                return true
            }
            else -> return false
        }
        navController.navigate(R.id.action_global_manualUploadFragment, args)
        return true
    }

    /** A t.me/addstickers or Signal sticker link shared to the app or opened from the web. */
    private fun sharedLinkOf(intent: Intent?): String? {
        val text = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
        return text?.takeIf { TelegramLink.packName(it) != null || SignalLink.parse(it) != null }
    }

    /** Photos, GIFs or videos shared from another app, to make stickers of. */
    private fun sharedMediaOf(intent: Intent?): List<Uri> {
        val type = intent?.type.orEmpty()
        if (!type.startsWith("image/") && !type.startsWith("video/")) return emptyList()
        val uris = when (intent?.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
        return uris.filter { it.scheme == ContentResolver.SCHEME_CONTENT || it.scheme == ContentResolver.SCHEME_FILE }
    }

    /** A file (not a web link) handed to the app; its contents are checked when it is opened. */
    private fun sharedFileOf(intent: Intent?): Uri? {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        } ?: return null
        return uri.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT || it.scheme == ContentResolver.SCHEME_FILE }
    }
}
