package pk.org.x.stickerport.ui.settings

import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.snackbar.Snackbar
import pk.org.x.stickerport.BuildConfig
import pk.org.x.stickerport.R
import pk.org.x.stickerport.data.backup.BackupArchive
import pk.org.x.stickerport.data.backup.BackupResult
import pk.org.x.stickerport.data.backup.PackBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/**
 * The Backup rows in Settings: one file with every pack, saved and opened through the system's own
 * file dialogs, so no storage permission is needed. Create it while the fragment is created.
 */
class BackupSection(private val fragment: Fragment) {

    private var backup: PackBackup? = null
    private var rows: List<View> = emptyList()
    private var busy = false

    // A generic type, so the save dialog keeps the .stickerport name instead of adding .zip.
    private val saveLauncher = fragment.registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) run { backUp(uri) }
    }

    private val openLauncher = fragment.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run { restore(uri) }
    }

    fun bind(backupRow: View, restoreRow: View, packBackup: PackBackup) {
        backup = packBackup
        rows = listOf(backupRow, restoreRow)
        backupRow.setOnClickListener { saveLauncher.launch("StickerPort-backup-${LocalDate.now()}${BackupArchive.EXTENSION}") }
        restoreRow.setOnClickListener { openLauncher.launch(arrayOf("*/*")) }
        rows.forEach { it.isEnabled = !busy }
    }

    private fun run(work: suspend () -> String) {
        if (busy) return
        busy = true
        rows.forEach { it.isEnabled = false }
        show(fragment.getString(R.string.backup_working))
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val message = try {
                work()
            } finally {
                busy = false
                rows.forEach { it.isEnabled = true }
            }
            show(message)
        }
    }

    private suspend fun backUp(uri: Uri): String {
        val packBackup = backup ?: return fragment.getString(R.string.backup_failed)
        val resolver = fragment.requireContext().contentResolver
        val result: BackupResult? = withContext(Dispatchers.IO) {
            runCatching {
                resolver.openOutputStream(uri, "wt")?.use { packBackup.backUp(it, BuildConfig.VERSION_NAME) }
            }.onFailure { Log.e(TAG, "Backup failed", it) }.getOrNull()
        }
        return when {
            result == null -> fragment.getString(R.string.backup_failed)
            result.packs == 0 -> fragment.getString(R.string.backup_empty)
            else -> fragment.resources.getQuantityString(R.plurals.backup_saved, result.packs, result.packs, nameOf(uri))
        }
    }

    private suspend fun restore(uri: Uri): String {
        val packBackup = backup ?: return fragment.getString(R.string.restore_failed)
        val context = fragment.requireContext()
        val work = File(context.cacheDir, "restore_${System.currentTimeMillis()}")
        val result: BackupResult? = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { packBackup.restore(it, work) }
            }.onFailure { Log.w(TAG, "Restore failed", it) }.getOrNull()
        }
        val res = fragment.resources
        return when {
            result == null -> fragment.getString(R.string.restore_failed)
            result.packs == 0 && result.skipped > 0 -> fragment.getString(R.string.backup_nothing_new)
            result.skipped > 0 -> res.getQuantityString(R.plurals.backup_restored_skipped, result.packs, result.packs, result.skipped)
            else -> res.getQuantityString(R.plurals.backup_restored, result.packs, result.packs)
        }
    }

    private suspend fun nameOf(uri: Uri): String = withContext(Dispatchers.IO) {
        runCatching {
            fragment.requireContext().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment.orEmpty()
    }

    private fun show(message: String) {
        fragment.view?.let { Snackbar.make(it, message, Snackbar.LENGTH_LONG).show() }
    }

    private companion object {
        const val TAG = "StickerPort:Backup"
    }
}
