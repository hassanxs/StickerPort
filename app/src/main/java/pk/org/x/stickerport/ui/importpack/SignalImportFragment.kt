package pk.org.x.stickerport.ui.importpack

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.signal.SignalImportState
import pk.org.x.stickerport.data.signal.SignalImporter
import pk.org.x.stickerport.data.signal.SignalLink
import pk.org.x.stickerport.databinding.FragmentSignalImportBinding
import pk.org.x.stickerport.ui.common.collectWithLifecycle
import pk.org.x.stickerport.ui.common.navigateSafely
import pk.org.x.stickerport.ui.common.requireAppContainer

/** Brings a Signal sticker pack over from a signal.art/addstickers link ([ARG_LINK]). */
class SignalImportFragment : Fragment() {

    companion object {
        const val ARG_LINK = "link"
    }

    private var _binding: FragmentSignalImportBinding? = null
    private val binding get() = _binding!!
    private lateinit var importer: SignalImporter
    private var link: SignalLink? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSignalImportBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        importer = requireAppContainer().signalImporter
        link = arguments?.getString(ARG_LINK)?.let(SignalLink::parse)
        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.errorBanner.btnErrorRetry.setOnClickListener { link?.let { importer.open(it) } }
        binding.btnConvert.setOnClickListener { onConvert() }
        val opened = link
        if (opened == null) {
            showError(R.string.signal_bad_link, retry = false)
            binding.progressLoad.isVisible = false
            return
        }
        importer.open(opened)
        collectWithLifecycle(importer.state) { render(it) }
    }

    private fun onConvert() {
        val ready = importer.state.value as? SignalImportState.Ready ?: return
        val existing = ready.existingPackId
        if (existing != null) openPack(existing) else importer.convert()
    }

    private fun render(state: SignalImportState) {
        binding.errorBanner.cardErrorBanner.isVisible = state is SignalImportState.Failed
        binding.progressLoad.isVisible = state is SignalImportState.Loading || state is SignalImportState.Idle
        binding.groupProgress.isVisible = state is SignalImportState.Converting
        binding.btnConvert.isEnabled = state is SignalImportState.Ready
        when (state) {
            is SignalImportState.Ready -> renderReady(state)
            is SignalImportState.Converting -> {
                binding.txtProgress.text = getString(R.string.signal_converting, state.done, state.total)
                binding.progressConvert.max = state.total
                binding.progressConvert.setProgressCompat(state.done, true)
                binding.btnConvert.setText(R.string.signal_converting_button)
            }
            is SignalImportState.Done -> finish(state)
            is SignalImportState.Failed -> showError(if (state.offline) R.string.signal_offline else R.string.signal_failed, retry = true)
            else -> Unit
        }
    }

    private fun renderReady(state: SignalImportState.Ready) {
        val manifest = state.manifest
        binding.cardPack.isVisible = true
        binding.txtPackTitle.text = manifest.title.ifBlank { getString(R.string.signal_untitled) }
        binding.txtPackAuthor.isVisible = manifest.author.isNotBlank()
        binding.txtPackAuthor.text = getString(R.string.signal_by, manifest.author)
        binding.txtPackCount.text = resources.getQuantityString(R.plurals.signal_count, manifest.stickers.size, manifest.stickers.size)
        state.cover?.let { Glide.with(this).load(it).into(binding.imgCover) }
        binding.btnConvert.text = if (state.existingPackId != null) {
            getString(R.string.signal_open_existing)
        } else {
            resources.getQuantityString(R.plurals.signal_convert_all, manifest.stickers.size, manifest.stickers.size)
        }
    }

    private fun finish(state: SignalImportState.Done) {
        val message = if (state.failed > 0) {
            resources.getQuantityString(R.plurals.signal_done_some_failed, state.converted, state.converted, state.failed)
        } else {
            resources.getQuantityString(R.plurals.signal_done, state.converted, state.converted)
        }
        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show() // outlives this screen
        importer.reset()
        openPack(state.packId)
    }

    private fun openPack(packId: String) {
        navigateSafely(R.id.action_signalImportFragment_to_stickerSelectionFragment, bundleOf("packName" to packId))
    }

    private fun showError(message: Int, retry: Boolean) {
        binding.errorBanner.cardErrorBanner.isVisible = true
        binding.errorBanner.txtErrorMessage.setText(message)
        binding.errorBanner.btnErrorRetry.isVisible = retry
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
