package pk.org.x.stickerport.ui.export

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import androidx.core.content.FileProvider
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.snackbar.Snackbar
import pk.org.x.stickerport.MainActivity
import pk.org.x.stickerport.R
import pk.org.x.stickerport.databinding.FragmentExportBinding
import pk.org.x.stickerport.provider.StickerContentProvider
import pk.org.x.stickerport.ui.common.collectWithLifecycle
import pk.org.x.stickerport.ui.common.navigateSafely
import pk.org.x.stickerport.ui.common.requireAppContainer
import pk.org.x.stickerport.ui.common.simpleViewModelFactory
import kotlinx.coroutines.launch

class ExportFragment : Fragment() {

    companion object {
        private const val KEY_PENDING_BATCH = "pending_export_batch_id"
        private const val KEY_PENDING_FILE = "pending_file_batch_id"
        /** A plain file type: chat and mail apps accept it, and sticker apps check the contents. */
        private const val WASTICKERS_TYPE = "application/octet-stream"
    }

    private var _binding: FragmentExportBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ExportViewModel
    private var adapter: ExportBatchAdapter? = null
    private var pendingExportBatchId: String? = null
    private var pendingFileBatchId: String? = null

    // System save dialog: the user picks where the .wastickers file goes, so no storage permission.
    private val saveFileLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val batchId = pendingFileBatchId
        pendingFileBatchId = null
        if (batchId != null && uri != null) viewModel.writeFile(batchId, uri)
    }

    private val whatsappLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val batchId = pendingExportBatchId
        pendingExportBatchId = null
        if (batchId != null) {
            if (result.resultCode == Activity.RESULT_OK) {
                viewModel.markExported(batchId)
                _binding?.let {
                    // WhatsApp shows its own "added" message, so Porty is all we add.
                    it.animAdded.visibility = View.VISIBLE // plays once over the list; taps go through
                    it.animAdded.playAnimation()
                }
            } else {
                viewModel.clearLaunching(batchId)
                // WhatsApp explains rejected packs in "validation_error"; a plain cancel has none.
                val error = result.data?.getStringExtra("validation_error")
                if (error != null && _binding != null) showError(getString(R.string.export_rejected, error))
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentExportBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val packId = arguments?.getString("packName")
        if (packId == null) {
            findNavController().navigateUp()
            return
        }
        pendingExportBatchId = savedInstanceState?.getString(KEY_PENDING_BATCH)
        pendingFileBatchId = savedInstanceState?.getString(KEY_PENDING_FILE)

        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory { ExportViewModel(appContainer.repository, appContainer.preferences, appContainer.appContext) }
        )[ExportViewModel::class.java]
        binding.errorBanner.btnErrorRetry.visibility = View.GONE

        adapter = ExportBatchAdapter(
            draftOf = { viewModel.draft(it) },
            onTrayClick = { openTrayPicker(it) },
            onNameChanged = { batchId, name -> viewModel.updateDraftName(batchId, name) },
            onAuthorChanged = { batchId, author -> viewModel.updateDraftAuthor(batchId, author) },
            onApplyAuthorAll = { viewModel.applyAuthorToAll(it) },
            onExportClick = { batchId, target ->
                when (target) {
                    ExportTarget.WHATSAPP -> exportBatch(batchId)
                    ExportTarget.FILE -> saveBatchAsFile(batchId)
                    ExportTarget.SHARE -> {
                        binding.errorBanner.cardErrorBanner.visibility = View.GONE
                        viewModel.shareFile(batchId)
                    }
                }
            }
        )
        binding.recyclerBatches.adapter = adapter
        binding.animAdded.addAnimatorListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                _binding?.animAdded?.visibility = View.GONE
            }
        })

        collectWithLifecycle(viewModel.state) { render(it) }
        collectWithLifecycle(viewModel.fileEvents) { event ->
            val message = when (event) {
                is FileExportEvent.Saved -> getString(R.string.export_file_saved, event.fileName)
                FileExportEvent.Failed -> getString(R.string.export_file_failed)
                is FileExportEvent.Share -> {
                    shareFile(event.file)
                    return@collectWithLifecycle
                }
            }
            Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).show()
        }
        viewModel.load(packId)

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnDone.setOnClickListener { navigateSafely(R.id.action_exportFragment_to_homeFragment) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_PENDING_BATCH, pendingExportBatchId)
        outState.putString(KEY_PENDING_FILE, pendingFileBatchId)
    }

    private fun render(state: ExportUiState) {
        if (state.isLoading) return
        adapter?.submitList(state.batches)
        val count = state.batches.size
        binding.txtHubSubtitle.text = resources.getQuantityString(R.plurals.export_hub_subtitle, count, count)
    }

    override fun onStop() {
        if (::viewModel.isInitialized) viewModel.saveDrafts() // every way out: Back, Done, the icon picker, WhatsApp or the app switcher
        super.onStop()
    }

    private fun openTrayPicker(batchId: String) {
        navigateSafely(
            R.id.action_exportFragment_to_trayIconSelectionFragment,
            Bundle().apply { putString("packName", batchId) }
        )
    }

    private fun exportBatch(batchId: String) {
        binding.errorBanner.cardErrorBanner.visibility = View.GONE
        viewLifecycleOwner.lifecycleScope.launch {
            val pack = viewModel.saveForExport(batchId) ?: return@launch
            launchWhatsApp(pack.identifier, pack.name)
        }
    }

    private fun saveBatchAsFile(batchId: String) {
        binding.errorBanner.cardErrorBanner.visibility = View.GONE
        viewLifecycleOwner.lifecycleScope.launch {
            val pack = viewModel.saveForFile(batchId) ?: return@launch
            pendingFileBatchId = batchId
            try {
                saveFileLauncher.launch(ExportViewModel.fileNameFor(pack.name))
            } catch (_: ActivityNotFoundException) {
                pendingFileBatchId = null
                showError(getString(R.string.export_file_failed))
            }
        }
    }

    /** Opens the share sheet with the .wastickers file, for WhatsApp, Telegram, email or any other app. */
    private fun shareFile(file: java.io.File) {
        val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(WASTICKERS_TYPE)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            val chooser = Intent.createChooser(send, getString(R.string.export_share_title))
                // StickerPort opens .wastickers files itself, but sending a pack to yourself is no use here.
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(requireContext(), MainActivity::class.java)))
            startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            showError(getString(R.string.export_file_failed))
        }
    }

    private fun launchWhatsApp(packId: String, packName: String) {
        val intent = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK")
            .putExtra("sticker_pack_id", packId)
            .putExtra("sticker_pack_authority", StickerContentProvider.AUTHORITY)
            .putExtra("sticker_pack_name", packName)
        pendingExportBatchId = packId
        try {
            whatsappLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            pendingExportBatchId = null
            viewModel.clearLaunching(packId)
            showError(getString(R.string.export_no_whatsapp))
        }
    }

    private fun showError(message: String) {
        binding.errorBanner.cardErrorBanner.visibility = View.VISIBLE
        binding.errorBanner.txtErrorMessage.text = message
    }

    override fun onDestroyView() {
        binding.recyclerBatches.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
