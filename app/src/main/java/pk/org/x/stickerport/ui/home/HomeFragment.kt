package pk.org.x.stickerport.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomnavigation.BottomNavigationView
import pk.org.x.stickerport.R
import pk.org.x.stickerport.databinding.FragmentHomeBinding
import pk.org.x.stickerport.ui.common.collectWithLifecycle
import pk.org.x.stickerport.ui.common.navigateSafely
import pk.org.x.stickerport.ui.common.requireAppContainer
import pk.org.x.stickerport.ui.common.showMascot
import pk.org.x.stickerport.ui.common.stackForLargeText
import pk.org.x.stickerport.ui.common.simpleViewModelFactory
import pk.org.x.stickerport.ui.conversion.ConversionProgress
import pk.org.x.stickerport.ui.manual.ManualUploadFragment
import pk.org.x.stickerport.update.AppUpdateManager
import pk.org.x.stickerport.update.UpdateBottomSheetDialogFragment

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private lateinit var viewModel: HomeViewModel
    private var adapter: RecentPacksAdapter? = null

    // A .wastickers file opens in the create-from-images screen, which turns it into a pack.
    private val pickWastickers = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            navigateSafely(
                R.id.action_homeFragment_to_manualUploadFragment,
                bundleOf(ManualUploadFragment.ARG_WASTICKERS_URI to uri.toString())
            )
        }
    }

    // One photo to edit: it opens the make-stickers screen, which opens the editor on it.
    private val pickPhotoToEdit = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            navigateSafely(
                R.id.action_homeFragment_to_manualUploadFragment,
                bundleOf(
                    ManualUploadFragment.ARG_SHARED_URIS to arrayListOf(uri.toString()),
                    ManualUploadFragment.ARG_EDIT_FIRST to true
                )
            )
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val appContainer = requireAppContainer()
        viewModel = ViewModelProvider(this, simpleViewModelFactory { HomeViewModel(appContainer.repository) })[HomeViewModel::class.java]

        binding.rulesBanner.txtRulesText.setText(R.string.rule_pack_limits)
        binding.emptyRecentPacks.txtEmptyTitle.setText(R.string.empty_recent_packs_title)
        binding.emptyRecentPacks.txtEmptySubtitle.setText(R.string.empty_recent_packs_subtitle)
        binding.errorBanner.txtErrorMessage.setText(R.string.error_load_packs)
        binding.errorBanner.btnErrorRetry.setOnClickListener { viewModel.retry() }

        adapter = RecentPacksAdapter { pack ->
            navigateSafely(R.id.action_homeFragment_to_stickerSelectionFragment, Bundle().apply { putString("packName", pack.identifier) })
        }
        binding.recyclerRecentPacks.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.recyclerRecentPacks.adapter = adapter

        collectWithLifecycle(viewModel.uiState) { state ->
            binding.errorBanner.cardErrorBanner.visibility = if (state is HomeUiState.Error) View.VISIBLE else View.GONE
            binding.skeletonRecentPacks.visibility = if (state is HomeUiState.Loading) View.VISIBLE else View.GONE
            val packs = (state as? HomeUiState.Success)?.packs.orEmpty()
            binding.emptyRecentPacks.stateEmptyContainer.visibility =
                if (state is HomeUiState.Success && packs.isEmpty()) View.VISIBLE else View.GONE
            binding.recyclerRecentPacks.visibility = if (packs.isNotEmpty()) View.VISIBLE else View.GONE
            binding.btnSeeAll.visibility = if (packs.isNotEmpty()) View.VISIBLE else View.GONE
            adapter?.submitList(packs)
            if (state is HomeUiState.Success) {
                binding.animMascot.showMascot(if (packs.isEmpty()) R.raw.mascot_hello else R.raw.mascot_lean)
            }
        }

        val manager = appContainer.conversionManager
        val conversion = manager.progressData
        collectWithLifecycle(conversion) { renderActiveConversion(it) }
        binding.cardActiveConversion.setOnClickListener {
            val running = conversion.value
            navigateSafely(
                R.id.action_homeFragment_to_downloadConversionFragment,
                Bundle().apply {
                    putString("packName", running.packName)
                    putString("packTitle", running.packTitle)
                    putBoolean("convertAll", manager.autoContinueAll)
                }
            )
        }

        binding.cardImportTelegram.setOnClickListener { navigateSafely(R.id.action_homeFragment_to_telegramImportFragment) }
        binding.studioButtons.stackForLargeText()
        showUpdateNotice(appContainer.updateManager)
        binding.cardManualUpload.setOnClickListener { navigateSafely(R.id.action_homeFragment_to_manualUploadFragment) }
        binding.btnStudioPhoto.setOnClickListener {
            pickPhotoToEdit.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        binding.btnStudioText.setOnClickListener {
            navigateSafely(R.id.action_homeFragment_to_manualUploadFragment, bundleOf(ManualUploadFragment.ARG_START_TEXT to true))
        }
        binding.cardOpenWastickers.setOnClickListener { pickWastickers.launch(arrayOf("*/*")) }
        binding.btnSeeAll.setOnClickListener {
            // "See all" is the My Packs tab; switching tabs keeps one back stack per tab.
            requireActivity().findViewById<BottomNavigationView>(R.id.bottomNavigation).selectedItemId = R.id.storageManagementFragment
        }
    }

    /** A card at the top while a newer version is waiting; it opens the update sheet. */
    private fun showUpdateNotice(updates: AppUpdateManager) {
        collectWithLifecycle(updates.availableRelease) { release ->
            binding.cardUpdate.isVisible = release != null
            if (release != null) binding.txtUpdateTitle.text = getString(R.string.update_notice_title, release.versionName)
        }
        binding.cardUpdate.setOnClickListener {
            if (!parentFragmentManager.isStateSaved && parentFragmentManager.findFragmentByTag(UpdateBottomSheetDialogFragment.TAG) == null) {
                UpdateBottomSheetDialogFragment.newInstance().show(parentFragmentManager, UpdateBottomSheetDialogFragment.TAG)
            }
        }
    }

    /** The way back to a conversion that keeps running after its screen was left. */
    private fun renderActiveConversion(progress: ConversionProgress) {
        val running = progress.isRunning
        if (binding.cardActiveConversion.isVisible != running) {
            binding.cardActiveConversion.isVisible = running
            // One Porty at a time: while he runs with the stickers, nobody leans on the import card.
            binding.animMascot.isVisible = !running
            binding.cardImportTelegram.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = if (running) 0 else resources.getDimensionPixelSize(R.dimen.mascot_headroom)
            }
        }
        if (!running) return
        binding.txtActiveTitle.text = getString(R.string.notification_converting_title, progress.packTitle)
        binding.txtActiveProgress.text = if (progress.overallTotal > 0) {
            resources.getQuantityString(R.plurals.conversion_overall, progress.runTotal, progress.readyCount, progress.runTotal)
        } else {
            getString(R.string.conversion_status_starting)
        }
        val total = progress.runTotal.coerceAtLeast(1)
        binding.progressActive.max = total
        binding.progressActive.progress = progress.overallCompleted
        binding.txtActivePercent.text = getString(R.string.percent, progress.overallCompleted * 100 / total)
        moveRunner(progress.overallCompleted.toFloat() / total)
    }

    private fun moveRunner(fraction: Float) {
        val runner = binding.animRunner
        binding.runnerTrack.doOnLayout { track ->
            val x = (track.width * fraction - runner.width / 2f).coerceIn(0f, (track.width - runner.width).coerceAtLeast(0).toFloat())
            runner.animate().translationX(x).setDuration(400L)
        }
    }

    override fun onDestroyView() {
        binding.recyclerRecentPacks.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }
}
