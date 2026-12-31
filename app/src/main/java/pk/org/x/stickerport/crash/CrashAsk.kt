package pk.org.x.stickerport.crash

import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import pk.org.x.stickerport.R
import pk.org.x.stickerport.di.AppContainer

/** After a crash, the next start asks whether to send the report; "See report" shows exactly what goes. */
object CrashAsk {

    /** Asks when a report is waiting; true when it did, so other start-up sheets wait their turn. */
    fun showIfPending(activity: AppCompatActivity, container: AppContainer): Boolean {
        val report = CrashReports.pending(activity) ?: return false
        ask(activity, container, report)
        return true
    }

    private fun ask(activity: AppCompatActivity, container: AppContainer, report: String) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.crash_title)
            .setMessage(R.string.crash_message)
            .setCancelable(false)
            .setPositiveButton(R.string.crash_send) { _, _ -> send(activity, container, report) }
            .setNegativeButton(R.string.crash_dont_send) { _, _ -> CrashReports.discard(activity) }
            .setNeutralButton(R.string.crash_see) { _, _ -> showReport(activity, container, report) }
            .show()
    }

    private fun showReport(activity: AppCompatActivity, container: AppContainer, report: String) {
        val pad = activity.resources.getDimensionPixelSize(R.dimen.dialog_field_padding)
        val text = TextView(activity).apply {
            this.text = report
            setTextIsSelectable(true)
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            typeface = android.graphics.Typeface.MONOSPACE // after the appearance, which sets its own
            setPadding(pad, pad / 2, pad, 0)
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.crash_report_title)
            .setView(ScrollView(activity).apply { addView(text) })
            .setCancelable(false)
            .setPositiveButton(R.string.crash_send) { _, _ -> send(activity, container, report) }
            .setNegativeButton(R.string.crash_dont_send) { _, _ -> CrashReports.discard(activity) }
            .show()
    }

    private fun send(activity: AppCompatActivity, container: AppContainer, report: String) {
        activity.lifecycleScope.launch {
            val sent = CrashReports.send(container.okHttpClient, container.proxyAuthManager, report)
            // A report that could not go is kept, so the next start asks again.
            if (sent) CrashReports.discard(activity)
            val root = activity.findViewById<android.view.View>(android.R.id.content)
            Snackbar.make(root, if (sent) R.string.crash_sent else R.string.crash_not_sent, Snackbar.LENGTH_LONG).show()
        }
    }
}
