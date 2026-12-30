package pk.org.x.stickerport.data.signal

import java.io.IOException
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** A Signal sticker pack link: the pack's id and the key that opens its files (both hex). */
data class SignalLink(val packId: String, val packKey: String) {
    companion object {
        private val ID = Regex("pack_id=([0-9a-fA-F]{32})")
        private val KEY = Regex("pack_key=([0-9a-fA-F]{64})")
        private val HOST = Regex("(signal\\.art/addstickers|sgnl://addstickers)", RegexOption.IGNORE_CASE)

        /** The pack in a signal.art/addstickers or sgnl://addstickers link, or in text that holds one. */
        fun parse(input: String): SignalLink? {
            if (!HOST.containsMatchIn(input)) return null
            val id = ID.find(input)?.groupValues?.get(1) ?: return null
            val key = KEY.find(input)?.groupValues?.get(1) ?: return null
            return SignalLink(id.lowercase(), key.lowercase())
        }
    }
}

/** One sticker listed in a pack's manifest. */
data class SignalSticker(val id: Int, val emoji: String)

/** A pack's manifest: its name, author, cover and stickers. */
data class SignalManifest(val title: String, val author: String, val cover: SignalSticker?, val stickers: List<SignalSticker>)

class SignalPackException(message: String) : IOException(message)

/**
 * Opens Signal's sticker files. Each is IV (16 bytes) + AES-256-CBC data + HMAC-SHA256 (32 bytes),
 * with both keys derived from the pack key by HKDF-SHA256 (info "Sticker Pack").
 */
object SignalCrypto {
    private const val IV_BYTES = 16
    private const val MAC_BYTES = 32
    private const val KEY_BYTES = 32
    private val INFO = "Sticker Pack".toByteArray()

    fun decrypt(packKeyHex: String, data: ByteArray): ByteArray {
        if (data.size <= IV_BYTES + MAC_BYTES) throw SignalPackException("File too short")
        val keys = hkdf(hex(packKeyHex), ByteArray(KEY_BYTES), INFO, 2 * KEY_BYTES)
        val aesKey = keys.copyOfRange(0, KEY_BYTES)
        val macKey = keys.copyOfRange(KEY_BYTES, 2 * KEY_BYTES)
        val body = data.copyOfRange(0, data.size - MAC_BYTES)
        val mac = data.copyOfRange(data.size - MAC_BYTES, data.size)
        val expected = hmac(macKey, body)
        if (!MessageDigest.isEqual(mac, expected)) throw SignalPackException("File does not match the pack key")
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(body.copyOfRange(0, IV_BYTES)))
        return cipher.doFinal(body, IV_BYTES, body.size - IV_BYTES)
    }

    /** HKDF-SHA256 (RFC 5869). */
    internal fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val prk = hmac(salt, ikm)
        val out = ByteArray(length)
        var previous = ByteArray(0)
        var written = 0
        var counter = 1
        while (written < length) {
            previous = hmac(prk, previous + info + byteArrayOf(counter.toByte()))
            val n = minOf(previous.size, length - written)
            System.arraycopy(previous, 0, out, written, n)
            written += n
            counter++
        }
        return out
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

    internal fun hex(text: String): ByteArray = ByteArray(text.length / 2) { i -> text.substring(2 * i, 2 * i + 2).toInt(16).toByte() }
}

/** Reads a pack's manifest, a small protobuf: Pack { title = 1; author = 2; cover = 3; stickers = 4 }. */
object SignalManifestParser {
    private const val WIRE_VARINT = 0
    private const val WIRE_FIXED64 = 1
    private const val WIRE_BYTES = 2
    private const val WIRE_FIXED32 = 5

    fun parse(bytes: ByteArray): SignalManifest {
        var title = ""
        var author = ""
        var cover: SignalSticker? = null
        val stickers = mutableListOf<SignalSticker>()
        Reader(bytes).fields { field, value ->
            when (field) {
                1 -> title = (value as ByteArray).decodeToString()
                2 -> author = (value as ByteArray).decodeToString()
                3 -> cover = sticker(value as ByteArray)
                4 -> stickers += sticker(value as ByteArray)
            }
        }
        return SignalManifest(title, author, cover, stickers)
    }

    /** Sticker { id = 1; emoji = 2 }. */
    private fun sticker(bytes: ByteArray): SignalSticker {
        var id = 0
        var emoji = ""
        Reader(bytes).fields { field, value ->
            when (field) {
                1 -> id = (value as Long).toInt()
                2 -> emoji = (value as ByteArray).decodeToString()
            }
        }
        return SignalSticker(id, emoji)
    }

    private class Reader(private val bytes: ByteArray) {
        private var pos = 0

        /** Calls [each] with every field: a Long for numbers, a ByteArray for strings and messages. */
        fun fields(each: (Int, Any) -> Unit) {
            while (pos < bytes.size) {
                val tag = varint()
                val field = (tag ushr 3).toInt()
                when ((tag and 7).toInt()) {
                    WIRE_VARINT -> each(field, varint())
                    WIRE_BYTES -> each(field, take(varint().toInt()))
                    WIRE_FIXED64 -> take(8)
                    WIRE_FIXED32 -> take(4)
                    else -> throw SignalPackException("Unreadable manifest")
                }
            }
        }

        private fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                if (pos >= bytes.size || shift > 63) throw SignalPackException("Unreadable manifest")
                val b = bytes[pos++].toInt()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
        }

        private fun take(n: Int): ByteArray {
            if (n < 0 || pos + n > bytes.size) throw SignalPackException("Unreadable manifest")
            return bytes.copyOfRange(pos, pos + n).also { pos += n }
        }
    }
}
