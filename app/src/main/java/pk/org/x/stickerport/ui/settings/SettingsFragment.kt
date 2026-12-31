package pk.org.x.stickerport.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Switch
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import pk.org.x.stickerport.BuildConfig
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.engine.StickerQuality
import pk.org.x.stickerport.databinding.FragmentSettingsBinding
import pk.org.x.stickerport.ui.common.collectWithLifecycle
import pk.org.x.stickerport.ui.common.requireAppContainer
import pk.org.x.stickerport.reminder.ReminderScheduler
import pk.org.x.stickerport.update.AppRelease
import pk.org.x.stickerport.update.UpdateBottomSheetDialogFragment
import pk.org.x.stickerport.update.UpdateCheckResult
import pk.org.x.stickerport.update.UpdateScheduler
import pk.org.x.stickerport.update.isUpdateSourceConfigured
import kotlinx.coroutines.launch

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private var checkingUpdates = false
    private val backupSection = BackupSection(this)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val appContainer = requireAppContainer()

        setupPreferences(appContainer.preferences)
        binding.txtVersion.text = getString(R.string.settings_version, BuildConfig.VERSION_NAME)
        setupLinks(appContainer.updateManager.isEnabled)
        collectWithLifecycle(appContainer.updateManager.availableRelease) { showAvailableUpdate(it) }
        backupSection.bind(binding.rowBackup, binding.rowRestore, appContainer.packBackup)
    }

    /** Update check, source and legal rows appear only once the build names their addresses. */
    private fun setupLinks(updatesEnabled: Boolean) {
        binding.dividerCheckUpdates.isVisible = updatesEnabled
        binding.rowCheckUpdates.isVisible = updatesEnabled
        binding.rowCheckUpdates.setOnClickListener { checkForUpdatesManually() }

        val repo = BuildConfig.GITHUB_REPO
        val hasRepo = repo.isNotBlank()
        binding.headerDeveloper.isVisible = hasRepo
        binding.cardGithub.isVisible = hasRepo
        binding.txtSourceUrl.text = "github.com/$repo"
        binding.cardGithub.setOnClickListener { openUrl("https://github.com/$repo") }

        val site = BuildConfig.SITE_URL
        val hasSite = site.isNotBlank()
        binding.headerLegal.isVisible = hasSite
        binding.cardLegal.isVisible = hasSite
        binding.cardPrivacyPolicy.setOnClickListener { openUrl("$site/privacy-policy.html") }
        binding.cardTerms.setOnClickListener { openUrl("$site/terms-of-service.html") }
        binding.cardLicenses.setOnClickListener { openUrl("$site/open-source-licenses.html") }
    }

    // Android 13+ asks before an app may notify; without it the in-app notice still shows.
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private fun askNotificationPermission() {
        val needed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needed) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** The update row names the new version when one is waiting, and opens it straight away. */
    private fun showAvailableUpdate(release: AppRelease?) {
        if (checkingUpdates) return
        binding.txtCheckUpdates.text = release?.let { getString(R.string.settings_update_available, it.versionName) }
            ?: getString(R.string.settings_check_updates)
    }

    private fun checkForUpdatesManually() {
        if (checkingUpdates) return
        checkingUpdates = true
        setCheckingUi(true)
        val manager = requireAppContainer().updateManager
        viewLifecycleOwner.lifecycleScope.launch {
            val result = manager.checkForUpdate(force = true)
            if (_binding == null) return@launch
            checkingUpdates = false
            setCheckingUi(false)
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    if (!parentFragmentManager.isStateSaved &&
                        parentFragmentManager.findFragmentByTag(UpdateBottomSheetDialogFragment.TAG) == null
                    ) {
                        UpdateBottomSheetDialogFragment.newInstance(manualCheck = true)
                            .show(parentFragmentManager, UpdateBottomSheetDialogFragment.TAG)
                    }
                }
                UpdateCheckResult.UpToDate ->
                    Snackbar.make(binding.root, R.string.update_up_to_date, Snackbar.LENGTH_SHORT).show()
                UpdateCheckResult.RateLimited, UpdateCheckResult.NetworkError ->
                    Snackbar.make(binding.root, R.string.update_check_failed, Snackbar.LENGTH_SHORT).show()
            }
        }
    }

    private fun setCheckingUi(busy: Boolean) {
        binding.rowCheckUpdates.isEnabled = !busy
        binding.progressCheckUpdates.isVisible = busy
        binding.imgCheckUpdatesChevron.isVisible = !busy
        if (busy) {
            binding.txtCheckUpdates.setText(R.string.settings_checking_updates)
        } else {
            checkingUpdates = false
            showAvailableUpdate(requireAppContainer().updateManager.availableRelease.value)
        }
    }

    private fun setupPreferences(prefs: AppPreferences) {
        binding.etDefaultAuthor.setText(prefs.defaultAuthor)
        binding.etDefaultAuthor.doAfterTextChanged { text ->
            prefs.defaultAuthor = text?.toString().orEmpty()
        }

        renderThemeLabel(prefs.themeMode)
        binding.rowTheme.setOnClickListener { showThemeDialog(prefs) }

        binding.txtQualityValue.setText(qualityLabel(prefs.stickerQuality))
        binding.rowQuality.setOnClickListener { showQualityDialog(prefs) }

        bindSwitchRow(binding.rowPreferUnexported, binding.switchPreferUnexported, prefs.preferUnexportedSelection) {
            prefs.preferUnexportedSelection = it
        }
        bindSwitchRow(binding.rowDefaultFirst30, binding.switchDefaultFirst30, prefs.defaultConvertFirst30) {
            prefs.defaultConvertFirst30 = it
        }
        bindSwitchRow(binding.rowUpdateNotifications, binding.switchUpdateNotifications, prefs.updateNotifications) { on ->
            prefs.updateNotifications = on
            UpdateScheduler.apply(requireContext(), on)
            if (on) askNotificationPermission()
        }
        binding.rowUpdateNotifications.isVisible = isUpdateSourceConfigured()
        bindSwitchRow(binding.rowOccasionReminders, binding.switchOccasionReminders, prefs.occasionReminders) { on ->
            prefs.occasionReminders = on
            ReminderScheduler.apply(requireContext(), on)
            if (on) askNotificationPermission()
        }
    }

    /** The whole row acts as the switch, for touch and for TalkBack. */
    private fun bindSwitchRow(row: View, switch: MaterialSwitch, checked: Boolean, onChange: (Boolean) -> Unit) {
        switch.isChecked = checked
        switch.setOnCheckedChangeListener { _, value -> onChange(value) }
        row.setOnClickListener { switch.toggle() }
        ViewCompat.setAccessibilityDelegate(row, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Switch::class.java.name
                info.isCheckable = true
                info.isChecked = switch.isChecked
            }
        })
    }

    private fun renderThemeLabel(mode: Int) {
        val labelRes = when (mode) {
            AppPreferences.THEME_LIGHT -> R.string.settings_theme_light
            AppPreferences.THEME_DARK -> R.string.settings_theme_dark
            else -> R.string.settings_theme_system
        }
        binding.txtThemeValue.setText(labelRes)
    }

    private fun showThemeDialog(prefs: AppPreferences) {
        val modes = intArrayOf(AppPreferences.THEME_SYSTEM, AppPreferences.THEME_LIGHT, AppPreferences.THEME_DARK)
        val labels = arrayOf(
            getString(R.string.settings_theme_system),
            getString(R.string.settings_theme_light),
            getString(R.string.settings_theme_dark)
        )
        val currentIdx = modes.indexOf(prefs.themeMode).coerceAtLeast(0)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.settings_theme)
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                val selected = modes[which]
                prefs.themeMode = selected
                renderThemeLabel(selected)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun qualityLabel(quality: StickerQuality) = when (quality) {
        StickerQuality.BEST -> R.string.settings_quality_best
        StickerQuality.BALANCED -> R.string.settings_quality_balanced
        StickerQuality.SMALL -> R.string.settings_quality_small
    }

    /** Smaller files or sharper stickers; it applies to stickers made from now on. */
    private fun showQualityDialog(prefs: AppPreferences) {
        val options = StickerQuality.entries
        val details = mapOf(
            StickerQuality.BEST to R.string.settings_quality_best_desc,
            StickerQuality.BALANCED to R.string.settings_quality_balanced_desc,
            StickerQuality.SMALL to R.string.settings_quality_small_desc
        )
        val labels = options.map { "${getString(qualityLabel(it))}\n${getString(details.getValue(it))}" }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.settings_quality)
            .setSingleChoiceItems(labels, options.indexOf(prefs.stickerQuality)) { dialog, which ->
                prefs.stickerQuality = options[which]
                binding.txtQualityValue.setText(qualityLabel(options[which]))
                dialog.dismiss()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(requireContext(), R.string.settings_no_browser, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
