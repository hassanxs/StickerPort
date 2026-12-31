package pk.org.x.stickerport.ui.editor

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.emoji.StickerWords
import pk.org.x.stickerport.databinding.FragmentStickerEditorBinding
import pk.org.x.stickerport.engine.decoder.VideoClip
import pk.org.x.stickerport.ui.common.collectWithLifecycle
import pk.org.x.stickerport.ui.common.requireAppContainer
import pk.org.x.stickerport.ui.common.simpleViewModelFactory

/**
 * Makes one sticker: edits a picture ([ARG_URI]) or makes one of words ([ARG_TEXT]). The finished
 * sticker goes back to the screen that opened the editor through [RESULT_KEY] as
 * (tag, original uri or "", edited uri, ...): a text sticker for several names gives one edited uri
 * each. The tag is [ARG_TAG], so that screen knows what it asked for.
 */
class StickerEditorFragment : Fragment() {

    companion object {
        const val ARG_URI = "uri"
        const val ARG_TEXT = "textOnly"
        const val ARG_TAG = "tag"
        const val ARG_MOVING = "moving"
        const val ARG_CLIP_START = "clipStart"
        const val ARG_CLIP_LENGTH = "clipLength"

        /** Text stickers: open the occasion sheet first, these days' stickers at the top (day names, comma separated). */
        const val ARG_OCCASION_DAYS = "occasionDays"
        const val RESULT_KEY = "edited_sticker"
        private const val FIXED_TABS = 4

        /** Edits a picture; [moving] for a GIF, animated sticker or video, whose part to use is [clip]. */
        fun editPicture(uri: Uri, tag: String = "", moving: Boolean = false, clip: VideoClip? = null) = bundleOf(
            ARG_URI to uri.toString(),
            ARG_TAG to tag,
            ARG_MOVING to moving,
            ARG_CLIP_START to (clip?.startMs ?: -1L),
            ARG_CLIP_LENGTH to (clip?.durationMs ?: -1L)
        )

        fun makeText(tag: String = "", occasionDays: List<OccasionDay> = emptyList()) =
            bundleOf(ARG_TEXT to true, ARG_TAG to tag, ARG_OCCASION_DAYS to occasionDays.joinToString(",") { it.name })
    }

    private var _binding: FragmentStickerEditorBinding? = null
    private val binding get() = _binding!!
    private lateinit var viewModel: StickerEditorViewModel
    private var panels: EditorPanels? = null
    private var tools: List<EditorTool> = emptyList()
    private var shownSource: Any? = null
    private var shownMaskVersion = -1
    private var loadErrorShown = false
    private var player: FramePlayer? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentStickerEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val args = requireArguments()
        val uri = args.getString(ARG_URI)?.let(Uri::parse)
        val textOnly = args.getBoolean(ARG_TEXT)
        if (uri == null && !textOnly) {
            findNavController().navigateUp()
            return
        }
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(this, simpleViewModelFactory { StickerEditorViewModel(appContainer.appContext) })[
            StickerEditorViewModel::class.java
        ]
        val clip = args.getLong(ARG_CLIP_START, -1L).takeIf { it >= 0 }?.let { VideoClip(it, args.getLong(ARG_CLIP_LENGTH)) }
        if (uri != null) viewModel.load(uri, clip) else viewModel.startText()

        binding.txtTitle.setText(if (textOnly) R.string.editor_title_text else R.string.editor_title)
        binding.btnBack.setOnClickListener { leave() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = leave()
        })
        binding.btnSave.setOnClickListener { viewModel.save() }
        binding.cropView.onCropChanged = { viewModel.setCrop(it) }
        binding.brushView.onStrokeStart = { viewModel.masks.keepUndo() }
        binding.brushView.onStrokeEnd = { viewModel.strokeEnded() }
        panels = EditorPanels(binding, viewModel)
        binding.panelText.chipOccasions.setOnClickListener { showOccasions() }
        val days = args.getString(ARG_OCCASION_DAYS).orEmpty().split(',')
            .mapNotNull { name -> OccasionDay.entries.firstOrNull { it.name == name } }
        if (textOnly && days.isNotEmpty() && savedInstanceState == null) showOccasions(days) // once, not after rotating
        player = FramePlayer(listOf(binding.imgStage, binding.imgPreview))
        setUpTabs(textOnly, args.getBoolean(ARG_MOVING))

        collectWithLifecycle(viewModel.state) { render(it) }
        collectWithLifecycle(viewModel.events) { event ->
            when (event) {
                EditorEvent.CutoutDownloading -> snack(R.string.editor_cutout_downloading)
                EditorEvent.CutoutUnavailable -> snack(R.string.editor_cutout_unavailable)
                EditorEvent.NoSubject -> snack(R.string.editor_cutout_none)
                is EditorEvent.SavingMany -> snack(resources.getQuantityString(R.plurals.names_saving, event.count, event.count))
                is EditorEvent.Saved -> sendResult(args.getString(ARG_TAG).orEmpty(), uri, event)
            }
        }
    }

    private fun showOccasions(first: List<OccasionDay> = emptyList()) {
        OccasionSheet.show(this, first) { occasion, names -> panels?.useOccasion(occasion, names) }
    }

    private fun setUpTabs(textOnly: Boolean, moving: Boolean) {
        tools = when {
            textOnly -> listOf(EditorTool.TEXT, EditorTool.DRAW, EditorTool.OUTLINE)
            moving -> EditorTool.entries - EditorTool.BACKGROUND // background removal works on single pictures
            else -> EditorTool.entries
        }
        tools.forEach { tool -> binding.tabs.addTab(binding.tabs.newTab().setText(labelOf(tool)), false) }
        // Up to four tabs share the width; five keep their words on one line and scroll when they need to.
        binding.tabs.tabMode = if (tools.size > FIXED_TABS) TabLayout.MODE_SCROLLABLE else TabLayout.MODE_FIXED
        binding.tabs.tabGravity = if (tools.size > FIXED_TABS) TabLayout.GRAVITY_CENTER else TabLayout.GRAVITY_FILL
        binding.tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) = viewModel.setTool(tools[tab.position])
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })
    }

    private fun labelOf(tool: EditorTool) = when (tool) {
        EditorTool.CROP -> R.string.editor_tab_crop
        EditorTool.BACKGROUND -> R.string.editor_tab_background
        EditorTool.DRAW -> R.string.editor_tab_draw
        EditorTool.TEXT -> R.string.editor_tab_text
        EditorTool.OUTLINE -> R.string.editor_tab_outline
    }

    private fun render(state: EditorState) {
        val tab = tools.indexOf(state.tool)
        if (tab >= 0 && binding.tabs.selectedTabPosition != tab) binding.tabs.getTabAt(tab)?.select()
        binding.progressLoad.isVisible = !state.textOnly && state.source == null && !state.loadFailed
        if (state.loadFailed && !loadErrorShown) {
            loadErrorShown = true
            snack(R.string.editor_load_failed)
        }
        showPictures(state)
        renderStage(state)
        panels?.render(state)
        binding.btnSave.isEnabled = state.preview != null && !state.cutting && !state.saving
    }

    /** Hands the picture, and the mask after changes made outside the brush, to the crop and brush views. */
    private fun showPictures(state: EditorState) {
        val source = state.source ?: return
        if (source !== shownSource) {
            shownSource = source
            binding.cropView.setPicture(source)
            state.crop?.let { binding.cropView.setCrop(it) }
        }
        val mask = viewModel.masks.mask
        if (mask != null && (state.maskVersion != shownMaskVersion || binding.brushView.tag !== mask)) {
            shownMaskVersion = state.maskVersion
            binding.brushView.tag = mask
            binding.brushView.setImages(source, mask)
        }
    }

    /** The stage shows the picture while cropping or touching up, and the finished sticker otherwise. */
    private fun renderStage(state: EditorState) {
        val onPicture = !state.textOnly && (state.tool == EditorTool.CROP || state.tool == EditorTool.BACKGROUND)
        binding.cropView.isVisible = !state.textOnly && state.tool == EditorTool.CROP
        binding.brushView.isVisible = !state.textOnly && state.tool == EditorTool.BACKGROUND
        val drawing = state.tool == EditorTool.DRAW
        binding.decorateView.isVisible = drawing && state.base != null
        binding.cardPreview.isVisible = onPicture && state.preview != null
        binding.imgStage.isVisible = !onPicture && !drawing && state.preview != null
        player?.show(state.frames, state.preview, state.frameTimes)
        val hint = stageHint(state)
        binding.txtStageHint.isVisible = hint != null && !onPicture && !drawing
        hint?.let { binding.txtStageHint.setText(it) }
    }

    private fun stageHint(state: EditorState): Int? = when {
        state.textOnly && state.look.caption.isBlank() -> R.string.editor_text_empty
        !state.textOnly && state.source != null && state.preview == null && state.removedSome -> R.string.editor_nothing_left
        else -> null
    }

    /** Back without Done: changes would be lost, so ask first. */
    private fun leave() {
        if (panels?.closeUrduKeys() == true) return
        if (!viewModel.edited) {
            findNavController().navigateUp()
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.editor_discard_title)
            .setMessage(R.string.editor_discard_message)
            .setPositiveButton(R.string.editor_discard) { _, _ -> findNavController().navigateUp() }
            .setNegativeButton(R.string.editor_keep_editing, null)
            .show()
    }

    private fun sendResult(tag: String, original: Uri?, event: EditorEvent.Saved) {
        val edited = event.files.map { Uri.fromFile(it).toString() }
        edited.zip(event.words).forEach { (file, words) -> StickerWords.remember(file, words) }
        findNavController().previousBackStackEntry?.savedStateHandle?.set(
            RESULT_KEY, (listOf(tag, original?.toString().orEmpty()) + edited).toTypedArray()
        )
        findNavController().navigateUp()
    }

    private fun snack(message: Int) = snack(getString(message))

    private fun snack(message: String) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).setAnchorView(binding.panel).show()
    }

    override fun onDestroyView() {
        player?.stop()
        player = null
        panels?.dismiss()
        panels = null
        _binding = null
        shownSource = null
        shownMaskVersion = -1
        super.onDestroyView()
    }
}
