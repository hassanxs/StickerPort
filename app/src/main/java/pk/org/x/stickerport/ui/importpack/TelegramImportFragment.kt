package pk.org.x.stickerport.ui.importpack

import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import androidx.appcompat.app.AlertDialog
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.core.os.bundleOf
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import pk.org.x.stickerport.BuildConfig
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.signal.SignalLink
import pk.org.x.stickerport.databinding.FragmentTelegramImportBinding
import pk.org.x.stickerport.engine.BatchPartitioner
import pk.org.x.stickerport.ui.common.collectWithLifecycle
import pk.org.x.stickerport.ui.common.loadStickerFile
import pk.org.x.stickerport.ui.common.navigateSafely
import pk.org.x.stickerport.ui.common.requireAppContainer
import pk.org.x.stickerport.ui.common.showMascot
import pk.org.x.stickerport.ui.common.simpleViewModelFactory

class TelegramImportFragment : Fragment() {

    companion object {
        /** Optional argument: a link shared to the app or opened from a t.me URL. */
        const val ARG_LINK = "link"

        /** Read a copied link from the clipboard when the screen opens (the launcher shortcut). */
        const val ARG_PASTE = "paste"
        private const val BATCH = 30
    }

    private var _binding: FragmentTelegramImportBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: TelegramImportViewModel
    private var settingTextFromCode = false
    private var dialog: AlertDialog? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentTelegramImportBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory { TelegramImportViewModel(appContainer.repository, appContainer.appContext) }
        )[TelegramImportViewModel::class.java]

        binding.rulesBanner.txtRulesText.setText(R.string.rule_telegram_batch)
        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.layoutStickerLink.setEndIconOnClickListener { pasteFromClipboard() }
        binding.etStickerLink.doAfterTextChanged {
            val text = it?.toString().orEmpty()
            if (!settingTextFromCode && !openSignal(text)) viewModel.onInputChanged(text)
        }
        binding.etStickerLink.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) {
                fetchFromInput()
                true
            } else {
                false
            }
        }
        binding.errorBanner.btnErrorRetry.setOnClickListener { fetchFromInput() }
        binding.txtTerms.isVisible = BuildConfig.SITE_URL.isNotBlank()
        binding.txtTerms.setOnClickListener {
            val termsUrl = "${BuildConfig.SITE_URL}/terms-of-service.html"
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, termsUrl.toUri())) }
        }

        collectWithLifecycle(viewModel.state) { render(it) }

        // The paste shortcut: the clipboard can be read once the window has focus.
        if (savedInstanceState == null && arguments?.getBoolean(ARG_PASTE) == true) pasteWhenFocused(view)

        // A shared or opened link fetches immediately, once.
        val sharedLink = arguments?.getString(ARG_LINK)
        if (savedInstanceState == null && !sharedLink.isNullOrBlank()) {
            setInput(sharedLink)
            viewModel.fetch(sharedLink)
        }
    }

    private fun render(state: ImportState) {
        val loading = state is ImportState.Loading
        binding.progressLoading.visibility = if (loading) View.VISIBLE else View.GONE
        binding.cardPreviewSkeleton.visibility = if (loading) View.VISIBLE else View.GONE
        binding.cardPreview.visibility = if (state is ImportState.Ready || state is ImportState.Existing) View.VISIBLE else View.GONE
        binding.errorBanner.cardErrorBanner.visibility = if (state is ImportState.Error) View.VISIBLE else View.GONE
        renderOfflineMascot(state)
        binding.btnAction.isEnabled = !loading
        binding.btnSecondaryAction.isEnabled = !loading

        when (state) {
            ImportState.Idle, ImportState.Loading -> {
                binding.btnAction.text = if (loading) "" else getString(R.string.import_fetch)
                binding.btnAction.setOnClickListener { fetchFromInput() }
                binding.btnSecondaryAction.visibility = View.GONE
            }
            is ImportState.Error -> {
                binding.errorBanner.txtErrorMessage.setText(state.messageRes)
                binding.btnAction.setText(R.string.import_fetch)
                binding.btnAction.setOnClickListener { fetchFromInput() }
                binding.btnSecondaryAction.visibility = View.GONE
            }
            is ImportState.Ready -> renderReady(state)
            is ImportState.Existing -> renderExisting(state)
        }
    }

    private fun renderOfflineMascot(state: ImportState) {
        val message = (state as? ImportState.Error)?.messageRes
        val noConnection = message == R.string.error_offline || message == R.string.error_network
        binding.animOffline.visibility = if (noConnection) View.VISIBLE else View.GONE
        if (noConnection) binding.animOffline.showMascot(R.raw.mascot_offline)
    }

    private fun renderReady(state: ImportState.Ready) {
        val total = state.stickerSet.stickers.size
        binding.txtPackTitle.text = state.stickerSet.title
        binding.txtPackStickerCount.text = resources.getQuantityString(R.plurals.import_sticker_count, total, total)
        if (state.previewPath != null) {
            binding.imgPreviewThumb.loadStickerFile(state.previewPath)
        } else {
            binding.imgPreviewThumb.setImageResource(R.drawable.ic_empty_packs)
        }
        if (total > BATCH) {
            val first30Default = requireAppContainer().preferences.defaultConvertFirst30
            binding.btnSecondaryAction.visibility = View.VISIBLE
            if (first30Default) {
                binding.btnAction.text = getString(R.string.import_convert_first, BATCH)
                binding.btnAction.setOnClickListener { openConversion(state.stickerSet.name, state.stickerSet.title, convertAll = false) }
                binding.btnSecondaryAction.text = getString(R.string.import_convert_all, total)
                binding.btnSecondaryAction.setOnClickListener { openConversion(state.stickerSet.name, state.stickerSet.title, convertAll = true) }
            } else {
                binding.btnAction.text = getString(R.string.import_convert_all, total)
                binding.btnAction.setOnClickListener { openConversion(state.stickerSet.name, state.stickerSet.title, convertAll = true) }
                binding.btnSecondaryAction.text = getString(R.string.import_convert_first, BATCH)
                binding.btnSecondaryAction.setOnClickListener { openConversion(state.stickerSet.name, state.stickerSet.title, convertAll = false) }
            }
        } else {
            binding.btnAction.text = getString(R.string.import_convert_all, total)
            binding.btnAction.setOnClickListener { openConversion(state.stickerSet.name, state.stickerSet.title, convertAll = true) }
            binding.btnSecondaryAction.visibility = View.GONE
        }
    }

    private fun renderExisting(state: ImportState.Existing) {
        binding.txtPackTitle.text = state.title
        binding.txtPackStickerCount.text = if (state.total != null) {
            resources.getQuantityString(R.plurals.import_existing_progress, state.total, state.readyCount, state.total)
        } else {
            resources.getQuantityString(R.plurals.import_sticker_count, state.readyCount, state.readyCount)
        }
        if (state.trayImageFile.isNotEmpty()) binding.imgPreviewThumb.loadStickerFile(state.trayImageFile)
        else binding.imgPreviewThumb.setImageResource(R.drawable.ic_empty_packs)
        if (state.isComplete) {
            binding.btnAction.setText(R.string.import_open_pack)
            binding.btnAction.setOnClickListener { openSelection(state.packId) }
            binding.btnSecondaryAction.visibility = View.GONE
        } else {
            binding.btnAction.setText(R.string.import_resume)
            binding.btnAction.setOnClickListener { openConversion(state.packId, state.title, convertAll = true) }
            if (state.readyCount >= BatchPartitioner.MIN_STICKERS) {
                binding.btnSecondaryAction.visibility = View.VISIBLE
                binding.btnSecondaryAction.text =
                    resources.getQuantityString(R.plurals.import_open_count, state.readyCount, state.readyCount)
                binding.btnSecondaryAction.setOnClickListener { openSelection(state.packId) }
            } else {
                binding.btnSecondaryAction.visibility = View.GONE
            }
        }
    }

    private fun openConversion(packName: String, packTitle: String, convertAll: Boolean) {
        val running = requireAppContainer().conversionManager.progressData.value
        if (!running.isRunning || running.packName == packName) {
            startConversion(packName, packTitle, convertAll)
            return
        }
        dialog?.dismiss()
        dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.import_replace_title, running.packTitle))
            .setMessage(R.string.import_replace_message)
            .setPositiveButton(R.string.import_replace_confirm) { _, _ -> startConversion(packName, packTitle, convertAll) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun startConversion(packName: String, packTitle: String, convertAll: Boolean) {
        navigateSafely(
            R.id.action_telegramImportFragment_to_downloadConversionFragment,
            Bundle().apply {
                putString("packName", packName)
                putString("packTitle", packTitle)
                putBoolean("convertAll", convertAll)
            }
        )
    }

    private fun openSelection(packId: String) {
        navigateSafely(
            R.id.action_telegramImportFragment_to_stickerSelectionFragment,
            Bundle().apply { putString("packName", packId) }
        )
    }

    /** A Signal pack link goes to the Signal screen; true when [text] was one. */
    private fun openSignal(text: String): Boolean {
        if (SignalLink.parse(text) == null) return false
        navigateSafely(R.id.action_telegramImportFragment_to_signalImportFragment, bundleOf(SignalImportFragment.ARG_LINK to text))
        return true
    }

    private fun fetchFromInput() {
        val text = binding.etStickerLink.text?.toString().orEmpty()
        if (openSignal(text)) return
        if (text.isBlank()) {
            binding.layoutStickerLink.error = getString(R.string.import_enter_link)
            return
        }
        binding.layoutStickerLink.error = null
        viewModel.fetch(text)
    }

    private fun pasteWhenFocused(view: View) {
        if (view.hasWindowFocus()) {
            pasteFromClipboard()
            return
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(object : ViewTreeObserver.OnWindowFocusChangeListener {
            override fun onWindowFocusChanged(hasFocus: Boolean) {
                if (!hasFocus) return
                view.viewTreeObserver.removeOnWindowFocusChangeListener(this)
                if (_binding != null) pasteFromClipboard()
            }
        })
    }

    private fun pasteFromClipboard() {
        val clip = requireContext().getSystemService<ClipboardManager>()?.primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(requireContext())?.toString()
        if (text.isNullOrBlank()) {
            Snackbar.make(binding.root, R.string.import_clipboard_empty, Snackbar.LENGTH_SHORT).show()
            return
        }
        if (openSignal(text)) return
        setInput(text.trim())
        viewModel.fetch(text)
    }

    private fun setInput(text: String) {
        settingTextFromCode = true
        binding.etStickerLink.setText(text)
        binding.etStickerLink.setSelection(text.length)
        settingTextFromCode = false
    }

    override fun onDestroyView() {
        dialog?.dismiss()
        dialog = null
        Glide.with(this).clear(binding.imgPreviewThumb)
        _binding = null
        super.onDestroyView()
    }
}
