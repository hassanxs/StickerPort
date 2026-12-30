package pk.org.x.stickerport.data.telegram

import pk.org.x.stickerport.data.local.AppPreferences
import pk.org.x.stickerport.data.local.entity.StickerEntity
import pk.org.x.stickerport.data.network.ProxyAuthManager
import pk.org.x.stickerport.data.network.await
import pk.org.x.stickerport.utils.EmojiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.SecureRandom

/** Why sending to Telegram stopped. */
enum class TelegramSendError { OFFLINE, BAD_CODE, REFUSED }

class TelegramSendException(val error: TelegramSendError, message: String) : IOException(message)

/**
 * Sends a pack's still stickers to Telegram as a new sticker pack of the user's own, through the proxy's
 * bot. The user links their Telegram account once with a code the bot gives them.
 */
class TelegramSender(
    private val http: OkHttpClient,
    private val auth: ProxyAuthManager,
    private val preferences: AppPreferences
) {
    /** The code from the bot, once linked. */
    val linkCode: String? get() = preferences.telegramLinkCode

    fun forgetLink() {
        preferences.telegramLinkCode = null
    }

    /** The bot's @username, for the link that opens it in Telegram. */
    suspend fun botUsername(): String = getJson("/v1/tg/bot").getString("username")

    /** Checks and keeps a code pasted from the bot. */
    suspend fun link(code: String) {
        val clean = code.trim()
        if (!CODE.matches(clean)) throw TelegramSendException(TelegramSendError.BAD_CODE, "Not a code")
        getJson("/v1/tg/check/$clean")
        preferences.telegramLinkCode = clean
    }

    /**
     * Uploads [stickers] (still ones only) and makes a pack called [title]; returns its
     * t.me/addstickers link. [progress] gets (done, total) after each upload.
     */
    suspend fun send(title: String, stickers: List<StickerEntity>, progress: (Int, Int) -> Unit): String {
        val code = linkCode ?: throw TelegramSendException(TelegramSendError.BAD_CODE, "Not linked")
        val items = JSONArray()
        stickers.forEachIndexed { i, sticker ->
            val bytes = withContext(Dispatchers.IO) { File(sticker.imageFile).readBytes() }
            val fileId = postJson("/v1/tg/upload/$code", bytes.toRequestBody(WEBP)).getString("file_id")
            items.put(JSONObject().put("file_id", fileId).put("emojis", JSONArray(EmojiText.parse(EmojiText.fromStored(sticker.emojis)))))
            progress(i + 1, stickers.size)
        }
        val body = JSONObject().put("name", newSetName()).put("title", title.take(MAX_TITLE)).put("stickers", items)
        val name = postJson("/v1/tg/create/$code", body.toString().toRequestBody(JSON)).getString("name")
        return "https://t.me/addstickers/$name"
    }

    private suspend fun getJson(path: String): JSONObject = call(auth.signedGet(path))

    private suspend fun postJson(path: String, body: okhttp3.RequestBody): JSONObject = call(auth.signedPost(path, body))

    private suspend fun call(request: Request): JSONObject {
        val text = try {
            http.newCall(request).await().use { res -> res.body?.string().orEmpty() }
        } catch (e: IOException) {
            throw TelegramSendException(TelegramSendError.OFFLINE, e.message ?: "offline")
        }
        return checked(runCatching { JSONObject(text) }.getOrNull())
    }

    /** The answer when the proxy says ok; otherwise the reason, as an exception. */
    private fun checked(json: JSONObject?): JSONObject {
        if (json != null && json.optBoolean("ok")) return json
        val error = when {
            json == null -> TelegramSendError.OFFLINE
            json.optString("error") == "invalid_code" -> TelegramSendError.BAD_CODE
            else -> TelegramSendError.REFUSED
        }
        throw TelegramSendException(error, json?.optString("detail")?.ifBlank { json.optString("error") } ?: "Bad answer")
    }

    /** A fresh pack name such as "sp_k3x9q2a7"; the proxy adds the bot's "_by_" ending. */
    private fun newSetName(): String {
        val random = SecureRandom()
        return "sp_" + (1..NAME_CHARS).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")
    }

    private companion object {
        val CODE = Regex("^SP-\\d{1,15}-[0-9a-f]{20}$")
        val WEBP = "image/webp".toMediaType()
        val JSON = "application/json".toMediaType()
        const val ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"
        const val NAME_CHARS = 10
        const val MAX_TITLE = 64
    }
}
