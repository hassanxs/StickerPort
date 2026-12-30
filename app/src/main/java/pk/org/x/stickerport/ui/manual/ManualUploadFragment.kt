package pk.org.x.stickerport.ui.manual

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.google.android.material.snackbar.Snackbar
import pk.org.x.stickerport.R
import pk.org.x.stickerport.databinding.FragmentManualUploadBinding
import pk.org.x.stickerport.ui.common.collectWithLifecycle
import pk.org.x.stickerport.ui.common.navigateSafely
import pk.org.x.stickerport.ui.common.requireAppContainer
import pk.org.x.stickerport.ui.common.simpleViewModelFactory
import pk.org.x.stickerport.ui.editor.StickerEditorFragment
import kotlinx.coroutines.flow.combine

class ManualUploadFragment : Fragment() {

    companion object {
        /** A .wastickers file (content or file URI) to open when the screen starts. */
        const val ARG_WASTICKERS_URI = "wastickersUri"
        private const val MAX_PICK = 30
    }

    private var _binding: FragmentManualUploadBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ManualUploadViewModel
    private var adapter: ManualUploadAdapter? = null

    // System photo picker: no storage permission; GIFs come with pictures, videos are offered too.
    private val pickImages = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PICK)) { uris ->
        if (uris.isNotEmpty()) viewModel.addFiles(uris)
    }

    // Any type: file managers label .wastickers files differently, and the contents are checked anyway.
    private val pickWastickers = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.openWastickers(uri)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentManualUploadBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory {
                ManualUploadViewModel(appContainer.repository, appContainer.conversionEngine, appContainer.preferences, appContainer.appContext)
            }
        )[ManualUploadViewModel::class.java]

        binding.emptyManual.txtEmptyTitle.setText(R.string.empty_manual_title)
        binding.emptyManual.txtEmptySubtitle.setText(R.string.empty_manual_subtitle)

        setUpList()

        collectWithLifecycle(combine(viewModel.items, viewModel.isProcessing) { items, busy -> items to busy }) { (items, busy) ->
            adapter?.submitList(items, busy)
            val count = items.size
            binding.txtSelectedCount.text = getString(R.string.manual_count, count, viewModel.maxItems)
            binding.emptyManual.stateEmptyContainer.visibility = if (count == 0) View.VISIBLE else View.GONE
            binding.recyclerManualUploads.visibility = if (count == 0) View.GONE else View.VISIBLE
            binding.cardAddFiles.isEnabled = !busy && count < viewModel.maxItems
            binding.btnOpenWastickers.isEnabled = !busy
            binding.btnClear.isEnabled = !busy && count > 0
            binding.btnProcess.isEnabled = !busy && count in viewModel.minItems..viewModel.maxItems
            binding.btnProcess.setText(if (busy) R.string.manual_processing else R.string.manual_create_pack)
            val missing = viewModel.minItems - count
            if (count in 1 until viewModel.minItems) {
                binding.rulesBanner.txtRulesText.text = resources.getQuantityString(R.plurals.manual_add_more, missing, missing)
            } else {
                binding.rulesBanner.txtRulesText.setText(R.string.rule_manual_limits)
            }
        }

        collectWithLifecycle(viewModel.events) { showEvent(it) }

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnClear.setOnClickListener { viewModel.clearFiles() }
        binding.cardAddFiles.setOnClickListener {
            pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        }
        binding.btnProcess.setOnClickListener { viewModel.processFiles() }
        binding.btnOpenWastickers.setOnClickListener { pickWastickers.launch(arrayOf("*/*")) }

        takeEditorResults()

        // Once: the opened file's stickers survive rotation in the ViewModel.
        if (savedInstanceState == null) {
            arguments?.getString(ARG_WASTICKERS_URI)?.let { viewModel.openWastickers(Uri.parse(it)) }
        }
    }

    private fun setUpList() {
        adapter = ManualUploadAdapter(
            onRemoveClick = { viewModel.removeFile(it) },
            onItemClick = { item ->
                if (item.isVideo) {
                    VideoTrimDialog.show(this, item, viewModel.maxClipMs) { viewModel.setClip(item.uri, it) }
                } else {
                    navigateSafely(
                        R.id.action_manualUploadFragment_to_stickerEditorFragment,
                        Bundle().apply { putString(StickerEditorFragment.ARG_URI, item.uri.toString()) }
                    )
                }
            }
        )
        binding.recyclerManualUploads.adapter = adapter
    }

    private fun takeEditorResults() {
        // The sticker editor hands back (original, edited); the edited picture takes the original's place.
        findNavController().currentBackStackEntry?.savedStateHandle?.let { handle ->
            handle.getLiveData<Array<String>>(StickerEditorFragment.RESULT_KEY).observe(viewLifecycleOwner) { result ->
                if (result == null || result.size != 2) return@observe
                handle.remove<Array<String>>(StickerEditorFragment.RESULT_KEY)
                viewModel.replaceWithEdited(Uri.parse(result[0]), Uri.parse(result[1]))
            }
        }
    }

    private fun showEvent(event: ManualUploadEvent) {
        when (event) {
            is ManualUploadEvent.NavigateToSelection -> {
                if (event.skipped > 0) {
                    val message = resources.getQuantityString(R.plurals.manual_skipped, event.skipped, event.skipped)
                    Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show() // outlives this screen
                }
                navigateSafely(
                    R.id.action_manualUploadFragment_to_stickerSelectionFragment,
                    Bundle().apply { putString("packName", event.packId) }
                )
            }
            is ManualUploadEvent.ShowMessage ->
                Snackbar.make(binding.root, getString(event.messageRes, event.arg), Snackbar.LENGTH_LONG).show()
            is ManualUploadEvent.FileOpened -> Snackbar.make(
                binding.root,
                resources.getQuantityString(
                    R.plurals.wastickers_opened, event.count, event.title.ifBlank { getString(R.string.wastickers_untitled) }, event.count
                ),
                Snackbar.LENGTH_LONG
            ).show()
            is ManualUploadEvent.NotEnoughConverted -> Snackbar.make(
                binding.root,
                resources.getQuantityString(R.plurals.manual_not_enough, event.converted, event.converted),
                Snackbar.LENGTH_LONG
            ).show()
        }
    }

    override fun onDestroyView() {
        binding.recyclerManualUploads.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
