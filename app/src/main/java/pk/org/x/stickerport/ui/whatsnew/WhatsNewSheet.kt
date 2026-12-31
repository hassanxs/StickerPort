package pk.org.x.stickerport.ui.whatsnew

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.FragmentManager
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import pk.org.x.stickerport.BuildConfig
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.databinding.DialogWhatsNewBinding

/**
 * After an update, a short look at what is new, so features are found without hunting. Shown once
 * per version; a fresh install gets the introduction instead (it marks the version as seen).
 */
class WhatsNewSheet : BottomSheetDialogFragment() {

    private var _binding: DialogWhatsNewBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = DialogWhatsNewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.txtTitle.text = getString(R.string.whats_new_title, BuildConfig.VERSION_NAME)
        resources.getStringArray(R.array.whats_new_items).forEach { item ->
            val parts = item.split('|', limit = 2)
            binding.listItems.addView(itemView(parts[0], parts.getOrElse(1) { "" }))
        }
        binding.btnGotIt.setOnClickListener { dismiss() }
    }

    private fun itemView(title: String, body: String): View {
        val context = requireContext()
        val gap = resources.getDimensionPixelSize(R.dimen.whats_new_item_gap)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, gap, 0, gap)
            addView(TextView(context).apply {
                text = title
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium)
            })
            addView(TextView(context).apply {
                text = body
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            })
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val TAG = "whats_new"

        /**
         * The versionCode whose features whats_new_items lists. Raise it with the list; a fix-only
         * release keeps it, so people who already saw the list don't get it again.
         */
        private const val FEATURES_VERSION_CODE = 10

        /**
         * Shows the sheet once after an update; true when shown. A version older than this feature
         * left no mark (0), so that counts as an update too.
         */
        fun showIfUpdated(preferences: AppPreferences, fragments: FragmentManager): Boolean {
            // never above this build's own code, or a build older than the list would show it every start
            if (preferences.lastSeenVersionCode >= minOf(FEATURES_VERSION_CODE, BuildConfig.VERSION_CODE)) return false
            if (fragments.isStateSaved || fragments.findFragmentByTag(TAG) != null) return false
            preferences.lastSeenVersionCode = BuildConfig.VERSION_CODE
            WhatsNewSheet().show(fragments, TAG)
            return true
        }

        /** A fresh install has nothing "new" to show; its introduction marks this version as seen. */
        fun markSeen(preferences: AppPreferences) {
            preferences.lastSeenVersionCode = BuildConfig.VERSION_CODE
        }
    }
}
