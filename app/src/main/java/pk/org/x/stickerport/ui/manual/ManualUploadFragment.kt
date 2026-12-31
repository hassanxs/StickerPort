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
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import androidx.navigation.fragment.findNavController
import com.google.android.material.snackbar.Snackbar
import pk.org.x.stickerport.R
import pk.org.x.stickerport.databinding.FragmentManualUploadBinding
import pk.org.x.stickerport.ui.common.collectWithLifecycle
import pk.org.x.stickerport.ui.common.navigateSafely
import pk.org.x.stickerport.ui.common.requireAppContainer
import pk.org.x.stickerport.ui.common.simpleViewModelFactory
import pk.org.x.stickerport.ui.common.stackForLargeText
import pk.org.x.stickerport.ui.editor.OccasionDay
import pk.org.x.stickerport.ui.editor.StickerEditorFragment
import pk.org.x.stickerport.ui.selection.PackToolsUi
import kotlinx.coroutines.flow.combine

class ManualUploadFragment : Fragment() {

    companion object {
        /** A .wastickers file (content or file URI) to open when the screen starts. */
        const val ARG_WASTICKERS_URI = "wastickersUri"

        /** Pictures or videos shared from another app or picked on Home, as URI strings. */
        const val ARG_SHARED_URIS = "sharedUris"

        /** With one shared photo: open it in the editor straight away. */
        const val ARG_EDIT_FIRST = "editFirst"

        /** Start with a new text sticker. */
        const val ARG_START_TEXT = "startText"

        /** With [ARG_START_TEXT]: open the occasion sheet first, these days (comma separated names) at the top. */
        const val ARG_OCCASION_DAYS = "occasionDays"

        /** Start by picking one photo, which then opens in the editor. */
        const val ARG_PICK_PHOTO = "pickPhoto"
        private const val MAX_PICK = 30
        private const val EDITOR_RESULT_SIZE = 3
    }

    private var _binding: FragmentManualUploadBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: ManualUploadViewModel
    private var adapter: ManualUploadAdapter? = null

    // System photo picker: no storage permission; GIFs come with pictures, videos are offered too.
    private val pickImages = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PICK)) { uris ->
        if (uris.isNotEmpty()) viewModel.addFiles(uris)
    }

    // One photo to edit (the launcher shortcut): it is added like a shared photo and opens in the editor.
    private val pickOnePhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.addSharedOnce(listOf(uri), editFirst = true, again = true)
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
                ManualUploadViewModel(
                    appContainer.repository, appContainer.conversionEngine, appContainer.preferences,
                    appContainer.stickerAdder, appContainer.packOrganizer, appContainer.appContext
                )
            }
        )[ManualUploadViewModel::class.java]

        binding.emptyManual.txtEmptyTitle.setText(R.string.empty_manual_title)
        binding.emptyManual.txtEmptySubtitle.setText(R.string.empty_manual_subtitle)

        setUpList()
        binding.bottomActionLayout.stackForLargeText()

        collectWithLifecycle(combine(viewModel.items, viewModel.isProcessing) { items, busy -> items to busy }) { (items, busy) ->
            adapter?.submitList(items, busy)
            val count = items.size
            binding.txtSelectedCount.text = getString(R.string.manual_count, count, viewModel.maxItems)
            binding.emptyManual.stateEmptyContainer.visibility = if (count == 0) View.VISIBLE else View.GONE
            binding.recyclerManualUploads.visibility = if (count == 0) View.GONE else View.VISIBLE
            binding.cardAddFiles.isEnabled = !busy && count < viewModel.maxItems
            binding.cardAddText.isEnabled = !busy && count < viewModel.maxItems
            binding.cardOpenWastickers.isEnabled = !busy
            binding.btnClear.isEnabled = !busy && count > 0
            binding.btnProcess.isEnabled = !busy && count in viewModel.minItems..viewModel.maxItems
            binding.btnAddToPack.isEnabled = !busy && count > 0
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
        binding.cardAddText.setOnClickListener { openTextEditor() }
        binding.btnProcess.setOnClickListener { viewModel.processFiles() }
        binding.btnAddToPack.setOnClickListener { chooseTargetPack() }
        binding.cardOpenWastickers.setOnClickListener { pickWastickers.launch(arrayOf("*/*")) }

        takeEditorResults()
        handleStartArguments()
    }

    /** Once per screen: coming back from the editor or rotating must not repeat any of these. */
    private fun handleStartArguments() {
        val args = arguments ?: return
        args.getString(ARG_WASTICKERS_URI)?.let { viewModel.openWastickersOnce(Uri.parse(it)) }
        args.getStringArrayList(ARG_SHARED_URIS)?.let { uris ->
            viewModel.addSharedOnce(uris.map(Uri::parse), args.getBoolean(ARG_EDIT_FIRST))
        }
        if (args.getBoolean(ARG_START_TEXT) && viewModel.claimStart()) {
            val days = args.getString(ARG_OCCASION_DAYS).orEmpty().split(',')
                .mapNotNull { name -> OccasionDay.entries.firstOrNull { it.name == name } }
            openTextEditor(days)
        }
        if (args.getBoolean(ARG_PICK_PHOTO) && viewModel.claimStart()) {
            pickOnePhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    private fun openTextEditor(occasionDays: List<OccasionDay> = emptyList()) {
        navigateSafely(
            R.id.action_manualUploadFragment_to_stickerEditorFragment,
            StickerEditorFragment.makeText(occasionDays = occasionDays)
        )
    }

    private fun openPictureEditor(uri: Uri) {
        navigateSafely(R.id.action_manualUploadFragment_to_stickerEditorFragment, StickerEditorFragment.editPicture(uri))
    }

    /** Adds the stickers to a saved pack instead of making a new one. */
    private fun chooseTargetPack() {
        viewLifecycleOwner.lifecycleScope.launch {
            val packs = viewModel.packChoices()
            if (packs.isEmpty()) {
                Snackbar.make(binding.root, R.string.manual_no_packs_yet, Snackbar.LENGTH_LONG).show()
                return@launch
            }
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.manual_add_to_pack_title)
                .setItems(packs.map { PackToolsUi.choiceLabel(requireContext(), it) }.toTypedArray()) { _, which ->
                    viewModel.addToPack(packs[which].pack.identifier)
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }
    }

    private fun setUpList() {
        adapter = ManualUploadAdapter(
            onRemoveClick = { viewModel.removeFile(it) },
            onItemClick = { item ->
                when {
                    item.isVideo -> VideoTrimDialog.show(
                        this, item, viewModel.maxClipMs,
                        onSave = { viewModel.setClip(item.uri, it) },
                        onEdit = { clip ->
                            navigateSafely(
                                R.id.action_manualUploadFragment_to_stickerEditorFragment,
                                StickerEditorFragment.editPicture(item.uri, moving = true, clip = clip)
                            )
                        }
                    )
                    item.isMoving -> navigateSafely(
                        R.id.action_manualUploadFragment_to_stickerEditorFragment,
                        StickerEditorFragment.editPicture(item.uri, moving = true)
                    )
                    else -> openPictureEditor(item.uri)
                }
            }
        )
        binding.recyclerManualUploads.adapter = adapter
    }

    private fun takeEditorResults() {
        // The sticker editor hands back (tag, original, edited, ...); the edited picture takes the original's
        // place, and a text sticker made for several names comes back as one sticker each.
        findNavController().currentBackStackEntry?.savedStateHandle?.let { handle ->
            handle.getLiveData<Array<String>>(StickerEditorFragment.RESULT_KEY).observe(viewLifecycleOwner) { result ->
                if (result == null || result.size < EDITOR_RESULT_SIZE) return@observe
                handle.remove<Array<String>>(StickerEditorFragment.RESULT_KEY)
                val edited = result.drop(2).map(Uri::parse)
                viewModel.takeEdited(result[1].takeIf { it.isNotEmpty() }?.let(Uri::parse), edited)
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
            is ManualUploadEvent.EditNow -> openPictureEditor(event.uri)
            is ManualUploadEvent.AddedToPack -> showAddedToPack(event)
            is ManualUploadEvent.NotEnoughConverted -> Snackbar.make(
                binding.root,
                resources.getQuantityString(R.plurals.manual_not_enough, event.converted, event.converted),
                Snackbar.LENGTH_LONG
            ).show()
        }
    }

    private fun showAddedToPack(event: ManualUploadEvent.AddedToPack) {
        if (event.added == 0) {
            Snackbar.make(binding.root, R.string.manual_failed, Snackbar.LENGTH_LONG).show()
            return
        }
        val message = if (event.failed > 0) {
            resources.getQuantityString(R.plurals.stickers_added_some_failed, event.added, event.added, event.failed)
        } else {
            resources.getQuantityString(R.plurals.stickers_added, event.added, event.added)
        }
        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show() // outlives this screen
        navigateSafely(R.id.action_manualUploadFragment_to_stickerSelectionFragment, Bundle().apply { putString("packName", event.packId) })
    }

    override fun onDestroyView() {
        binding.recyclerManualUploads.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
