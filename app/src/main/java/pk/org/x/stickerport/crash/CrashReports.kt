package pk.org.x.stickerport.crash

import android.content.Context
import android.os.Build
import pk.org.x.stickerport.BuildConfig
import pk.org.x.stickerport.data.network.ProxyAuthManager
import pk.org.x.stickerport.data.network.TelegramException
import pk.org.x.stickerport.data.network.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Opt-in crash reports. A crash leaves a short report on the phone (versions, phone model, time and
 * the error); the next start asks whether to send it, and shows it on request. Nothing goes anywhere
 * without that yes, and no pictures or stickers are ever in it.
 */
object CrashReports {
    private const val DIR = "crash"
    private const val FILE = "last.txt"
    private const val MAX_CHARS = 12_000

    /** Keeps a report of any crash, then lets Android handle the crash as usual. */
    fun install(context: Context) {
        val dir = File(context.applicationContext.filesDir, DIR)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                dir.mkdirs()
                File(dir, FILE).writeText(describe(thread.name, error))
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The report left by the last crash, if it has not been sent or dismissed. */
    fun pending(context: Context): String? =
        File(context.filesDir, "$DIR/$FILE").takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }?.ifBlank { null }

    fun discard(context: Context) {
        File(context.filesDir, "$DIR/$FILE").delete()
    }

    /** Sends [report] through the proxy, which forwards it to the developer's Telegram. True when it arrived. */
    suspend fun send(http: OkHttpClient, auth: ProxyAuthManager, report: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val request = auth.signedPost("/v1/crash", report.toRequestBody("text/plain; charset=utf-8".toMediaType()))
            http.newCall(request).await().use { it.isSuccessful }
        } catch (_: IOException) {
            false
        } catch (_: TelegramException) {
            false // no proxy in this build, or it refused the device
        }
    }

    /** The report's text: what the app and phone are, when, and the error with its causes. */
    fun describe(threadName: String, error: Throwable): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm Z", Locale.US).format(Date())
        return buildString {
            appendLine("StickerPort ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.BUILD_TYPE}")
            appendLine("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine(time)
            appendLine("Thread: $threadName")
            appendLine()
            append(trace)
        }.take(MAX_CHARS)
    }
}
