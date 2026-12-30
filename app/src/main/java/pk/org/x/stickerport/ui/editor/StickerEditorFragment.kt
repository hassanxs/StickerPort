package pk.org.x.stickerport.ui.editor

import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import pk.org.x.stickerport.R
import pk.org.x.stickerport.databinding.FragmentStickerEditorBinding
import pk.org.x.stickerport.ui.common.collectWithLifecycle
import pk.org.x.stickerport.ui.common.requireAppContainer
import pk.org.x.stickerport.ui.common.simpleViewModelFactory

/**
 * Edits one picture before it becomes a sticker. The edited PNG goes back to the screen that opened
 * the editor through [RESULT_KEY] as (original uri, edited uri).
 */
class StickerEditorFragment : Fragment() {

    companion object {
        const val ARG_URI = "uri"
        const val RESULT_KEY = "edited_sticker"
        private const val MAX_CAPTION = 40
    }

    private var _binding: FragmentStickerEditorBinding? = null
    private val binding get() = _binding!!
    private lateinit var viewModel: StickerEditorViewModel
    private var shownSource: Any? = null
    private var loadErrorShown = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentStickerEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val uri = arguments?.getString(ARG_URI)?.let(Uri::parse)
        if (uri == null) {
            findNavController().navigateUp()
            return
        }
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(this, simpleViewModelFactory { StickerEditorViewModel(appContainer.appContext) })[
            StickerEditorViewModel::class.java
        ]
        viewModel.load(uri)

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnSave.setOnClickListener { viewModel.save() }
        binding.cropView.onCropChanged = { viewModel.setCrop(it) }
        binding.chipCutout.setOnClickListener { viewModel.setRemoveBackground(binding.chipCutout.isChecked) }
        binding.chipOutline.setOnClickListener { viewModel.setOutline(binding.chipOutline.isChecked) }
        binding.chipCaption.setOnClickListener { showCaptionDialog(viewModel.state.value.look.caption) }
        binding.chipCaptionPlace.setOnClickListener { viewModel.toggleCaptionPlace() }

        collectWithLifecycle(viewModel.state) { render(it) }
        collectWithLifecycle(viewModel.events) { event ->
            when (event) {
                EditorEvent.CutoutDownloading -> snack(R.string.editor_cutout_downloading)
                EditorEvent.CutoutUnavailable -> snack(R.string.editor_cutout_unavailable)
                EditorEvent.NoSubject -> snack(R.string.editor_cutout_none)
                is EditorEvent.Saved -> {
                    findNavController().previousBackStackEntry?.savedStateHandle?.set(
                        RESULT_KEY, arrayOf(uri.toString(), Uri.fromFile(event.file).toString())
                    )
                    findNavController().navigateUp()
                }
            }
        }
    }

    private fun render(state: EditorState) {
        binding.progressLoad.isVisible = state.source == null && !state.loadFailed
        val source = state.source
        if (source != null && source !== shownSource) {
            shownSource = source
            binding.cropView.setPicture(source)
            state.crop?.let { binding.cropView.setCrop(it) }
        }
        if (state.loadFailed && !loadErrorShown) {
            loadErrorShown = true
            snack(R.string.editor_load_failed)
        }
        state.preview?.let { binding.imgPreview.setImageBitmap(it) }
        binding.btnSave.isEnabled = state.preview != null && !state.cutting
        binding.progressCutout.isVisible = state.cutting
        binding.chipCutout.isChecked = state.removeBackground
        binding.chipCutout.isEnabled = !state.cutting
        binding.chipOutline.isChecked = state.look.outline
        val hasCaption = state.look.caption.isNotBlank()
        binding.chipCaption.setText(if (hasCaption) R.string.editor_edit_text else R.string.editor_add_text)
        binding.chipCaptionPlace.isVisible = hasCaption
        binding.chipCaptionPlace.setText(if (state.look.captionOnTop) R.string.editor_text_to_bottom else R.string.editor_text_to_top)
    }

    private fun showCaptionDialog(current: String) {
        val context = requireContext()
        val input = TextInputEditText(context).apply {
            setText(current)
            setSelection(current.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            filters = arrayOf(android.text.InputFilter.LengthFilter(MAX_CAPTION))
        }
        val field = TextInputLayout(context).apply {
            hint = getString(R.string.editor_text_hint)
            addView(input)
        }
        val pad = resources.getDimensionPixelSize(R.dimen.dialog_field_padding)
        val frame = FrameLayout(context).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(field)
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.editor_text_title)
            .setView(frame)
            .setPositiveButton(R.string.action_save) { _, _ -> viewModel.setCaption(input.text?.toString().orEmpty()) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
        input.requestFocus()
    }

    private fun snack(message: Int) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).show()
    }

    override fun onDestroyView() {
        _binding = null
        shownSource = null
        super.onDestroyView()
    }
}
