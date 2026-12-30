package pk.org.x.stickerport.ui.selection

import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import pk.org.x.stickerport.R
import pk.org.x.stickerport.databinding.FragmentStickerSelectionBinding
import pk.org.x.stickerport.ui.common.collectWithLifecycle
import pk.org.x.stickerport.ui.common.navigateSafely
import pk.org.x.stickerport.ui.common.requireAppContainer
import pk.org.x.stickerport.ui.common.showMascot
import pk.org.x.stickerport.ui.common.simpleViewModelFactory
import pk.org.x.stickerport.ui.editor.StickerEditorFragment
import pk.org.x.stickerport.utils.EmojiText

class StickerSelectionFragment : Fragment() {

    private var _binding: FragmentStickerSelectionBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: SelectionViewModel
    private lateinit var tools: PackToolsViewModel
    private var packTools: PackToolsUi? = null
    private var telegramSend: TelegramSendUi? = null
    private var adapter: SelectableStickerAdapter? = null
    private var dialog: AlertDialog? = null

    // System photo picker: pictures, GIFs or videos (their first seconds) to add to the pack.
    private val pickStickers = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_ADD)) { uris ->
        if (uris.isNotEmpty()) viewModel.addStickers(uris)
    }

    // Drag to reorder, in edit mode only; the new order is saved when the sticker is let go.
    private val dragHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
        ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.START or ItemTouchHelper.END, 0
    ) {
        override fun isLongPressDragEnabled() = ::viewModel.isInitialized && viewModel.state.value.isEditing

        override fun onMove(rv: RecyclerView, from: RecyclerView.ViewHolder, to: RecyclerView.ViewHolder): Boolean {
            viewModel.moveSticker(from.bindingAdapterPosition, to.bindingAdapterPosition)
            return true
        }

        override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) = Unit

        override fun clearView(rv: RecyclerView, holder: RecyclerView.ViewHolder) {
            super.clearView(rv, holder)
            viewModel.saveOrder()
        }
    })

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentStickerSelectionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val packName = arguments?.getString("packName")
        if (packName == null) {
            findNavController().navigateUp()
            return
        }
        createViewModels(packName)
        packTools = PackToolsUi(
            fragment = this,
            tools = tools,
            root = { binding.root },
            onEmojis = { showEmojiDialog(it.id, EmojiText.fromStored(it.emojis)) },
            onRemove = { confirmRemove(it) },
            onReload = { viewModel.load(packName) }
        )
        packTools?.onSendToTelegram = {
            // The picked stickers, or all of them when none are picked.
            val all = viewModel.state.value.stickers
            val picked = all.filter { it.isSelected }.ifEmpty { all }.map { it.entity }
            telegramSend?.start(tools.state.value.name.ifBlank { packName }, picked)
        }
        telegramSend = TelegramSendUi(this, requireAppContainer().telegramSender) { binding.root }

        binding.rulesBanner.txtRulesText.setText(R.string.rule_pack_limits)
        binding.emptySelection.txtEmptyTitle.setText(R.string.empty_selection_title)
        binding.emptySelection.txtEmptySubtitle.setText(R.string.empty_selection_subtitle)
        binding.emptySelection.showMascot()

        adapter = SelectableStickerAdapter { id ->
            if (viewModel.state.value.isEditing) {
                viewModel.state.value.stickers.firstOrNull { it.entity.id == id }?.let { packTools?.showStickerOptions(it.entity) }
            } else {
                viewModel.toggle(id)
            }
        }
        binding.recyclerStickers.adapter = adapter
        dragHelper.attachToRecyclerView(binding.recyclerStickers)

        collectWithLifecycle(viewModel.state) { render(it) }
        collectWithLifecycle(viewModel.events) { handleEvent(it) }
        collectWithLifecycle(tools.events) { packTools?.handleEvent(it) }
        // The pack's name heads the screen, so a rename shows at once; the count is on the Continue button.
        collectWithLifecycle(tools.state) { binding.txtPackTitle.text = it.name }
        takeEditorResults()

        viewModel.load(packName)
        binding.chipSelectAll.setOnClickListener { viewModel.selectAll() }
        binding.chipUnexported.setOnClickListener { viewModel.selectUnexported() }
        binding.chipClear.setOnClickListener { viewModel.clearSelection() }
        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnContinue.setOnClickListener { viewModel.proceedToExport(requireContext().filesDir) }
        binding.btnEdit.setOnClickListener { viewModel.setEditing(!viewModel.state.value.isEditing) }
        binding.btnAddStickers.setOnClickListener {
            packTools?.showAddOptions {
                pickStickers.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            }
        }
        binding.btnMore.setOnClickListener { packTools?.showPackMenu(it) }
    }

    /** The sticker editor hands back (tag, original, edited): a sticker's new picture, or a new sticker. */
    private fun takeEditorResults() {
        val handle = findNavController().currentBackStackEntry?.savedStateHandle ?: return
        handle.getLiveData<Array<String>>(StickerEditorFragment.RESULT_KEY).observe(viewLifecycleOwner) { result ->
            if (result == null || result.size != EDITOR_RESULT_SIZE) return@observe
            handle.remove<Array<String>>(StickerEditorFragment.RESULT_KEY)
            val tag = result[0]
            val edited = Uri.parse(result[2])
            if (tag == PackToolsUi.TAG_ADD) {
                viewModel.addStickers(listOf(edited))
            } else if (tag.startsWith(PackToolsUi.TAG_REPLACE)) {
                val id = tag.removePrefix(PackToolsUi.TAG_REPLACE).toLongOrNull()
                viewModel.state.value.stickers.firstOrNull { it.entity.id == id }?.let { tools.replacePicture(it.entity, edited) }
            }
        }
    }

    private fun createViewModels(packName: String) {
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(
            this,
            simpleViewModelFactory {
                SelectionViewModel(appContainer.repository, appContainer.preferences, appContainer.packEditor, appContainer.stickerAdder)
            }
        )[SelectionViewModel::class.java]
        tools = ViewModelProvider(
            this,
            simpleViewModelFactory {
                PackToolsViewModel(
                    appContainer.repository, appContainer.packOrganizer, appContainer.packEditor, appContainer.conversionEngine,
                    appContainer.preferences, appContainer.conversionManager
                )
            }
        )[PackToolsViewModel::class.java]
        tools.load(packName)
    }

    private fun render(state: SelectionUiState) {
        binding.skeletonGrid.skeletonStickerGrid.visibility = if (state.isLoading) View.VISIBLE else View.GONE
        val empty = !state.isLoading && state.stickers.isEmpty()
        binding.emptySelection.stateEmptyContainer.visibility = if (empty) View.VISIBLE else View.GONE
        binding.recyclerStickers.visibility = if (state.stickers.isNotEmpty()) View.VISIBLE else View.GONE
        binding.scrollFilterActions.visibility = if (state.stickers.isNotEmpty() && !state.isEditing) View.VISIBLE else View.GONE
        adapter?.editing = state.isEditing
        adapter?.submitList(state.stickers)
        renderEditMode(state)

        val count = state.selectedCount
        binding.chipSelectAll.isEnabled = state.stickers.isNotEmpty()
        binding.chipClear.isEnabled = count > 0

        val showUnexported = state.exportedBatchCount > 0 && state.unexportedCount > 0
        binding.chipUnexported.visibility = if (showUnexported) View.VISIBLE else View.GONE
        if (showUnexported) binding.chipUnexported.text = getString(R.string.selection_unexported, state.unexportedCount)

        renderSummaryAndButton(state)
    }

    private fun renderSummaryAndButton(state: SelectionUiState) {
        val batchSizes = state.newBatchSizes
        when {
            state.isEditing -> binding.txtBatchSummary.visibility = View.GONE
            batchSizes.isNotEmpty() -> {
                binding.txtBatchSummary.visibility = View.VISIBLE
                binding.txtBatchSummary.text = resources.getQuantityString(
                    R.plurals.selection_batch_summary,
                    batchSizes.size,
                    state.newSelectedCount,
                    batchSizes.joinToString(", "),
                    batchSizes.size
                )
            }
            state.newSelectedCount in 1 until SelectionViewModel.MIN_STICKERS -> {
                binding.txtBatchSummary.visibility = View.VISIBLE
                binding.txtBatchSummary.setText(R.string.selection_min_new_hint)
            }
            else -> binding.txtBatchSummary.visibility = View.GONE
        }
        binding.btnContinue.isEnabled = state.canContinue
        binding.btnContinue.text = if (state.isPreparing) {
            getString(R.string.selection_preparing_batches)
        } else {
            getString(R.string.selection_continue, state.selectedCount)
        }
    }

    private fun renderEditMode(state: SelectionUiState) {
        binding.btnEdit.setText(if (state.isEditing) R.string.selection_edit_done else R.string.selection_edit)
        binding.btnEdit.isEnabled = !state.isLoading && !state.isPreparing
        binding.rulesBanner.txtRulesText.setText(if (state.isEditing) R.string.selection_edit_hint else R.string.rule_pack_limits)
        binding.btnAddStickers.visibility = if (state.isEditing) View.VISIBLE else View.GONE
        binding.btnAddStickers.isEnabled = !state.isAdding
        binding.btnAddStickers.setText(if (state.isAdding) R.string.selection_adding else R.string.selection_add_stickers)
        binding.btnContinue.visibility = if (state.isEditing) View.GONE else View.VISIBLE
    }

    private fun showEmojiDialog(stickerId: Long, current: String) {
        val context = requireContext()
        val input = TextInputEditText(context).apply {
            setText(current)
            setSelection(current.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val field = TextInputLayout(context).apply {
            hint = getString(R.string.emojis_hint)
            addView(input)
        }
        val pad = resources.getDimensionPixelSize(R.dimen.dialog_field_padding)
        val frame = FrameLayout(context).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(field)
        }
        dialog?.dismiss()
        dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.emojis_title)
            .setMessage(R.string.emojis_message)
            .setView(frame)
            .setPositiveButton(R.string.action_save) { _, _ -> viewModel.setEmojis(stickerId, input.text?.toString().orEmpty()) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
        input.requestFocus()
    }

    private fun confirmRemove(stickerId: Long) {
        dialog?.dismiss()
        dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.remove_sticker_title)
            .setMessage(R.string.remove_sticker_message)
            .setPositiveButton(R.string.action_remove) { _, _ -> viewModel.removeSticker(stickerId) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun handleEvent(event: SelectionEvent) {
        when (event) {
            SelectionEvent.EmojisNeeded ->
                Snackbar.make(binding.root, R.string.emojis_needed, Snackbar.LENGTH_LONG).show()
            is SelectionEvent.StickersAdded -> {
                val text = if (event.failed > 0) {
                    resources.getQuantityString(R.plurals.stickers_added_some_failed, event.added, event.added, event.failed)
                } else {
                    resources.getQuantityString(R.plurals.stickers_added, event.added, event.added)
                }
                Snackbar.make(binding.root, text, Snackbar.LENGTH_LONG).show()
            }
            is SelectionEvent.ShowMixedPackPrompt -> showSwitchKindDialog(event)
            SelectionEvent.NoUnexportedStickers ->
                Snackbar.make(binding.root, R.string.selection_unexported_none, Snackbar.LENGTH_SHORT).show()
            SelectionEvent.PrepareFailed ->
                Snackbar.make(binding.root, R.string.selection_prepare_failed, Snackbar.LENGTH_SHORT).show()
            is SelectionEvent.BatchesPrepared ->
                navigateSafely(
                    R.id.action_stickerSelectionFragment_to_exportFragment,
                    Bundle().apply { putString("packName", event.packId) }
                )
        }
    }

    private fun showSwitchKindDialog(event: SelectionEvent.ShowMixedPackPrompt) {
        dialog?.dismiss()
        dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.selection_kind_title)
            .setMessage(if (event.targetIsAnimated) R.string.selection_kind_to_animated else R.string.selection_kind_to_static)
            .setPositiveButton(R.string.selection_kind_switch) { _, _ -> viewModel.switchKindAndSelect(event.stickerId, event.targetIsAnimated) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    override fun onDestroyView() {
        packTools?.dismiss()
        packTools = null
        telegramSend?.dismiss()
        telegramSend = null
        dialog?.dismiss()
        dialog = null
        binding.recyclerStickers.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        const val MAX_ADD = 30
        const val EDITOR_RESULT_SIZE = 3
    }
}
