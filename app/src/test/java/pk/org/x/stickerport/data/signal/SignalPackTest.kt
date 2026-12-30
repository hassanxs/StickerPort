package pk.org.x.stickerport.data.signal

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class SignalPackTest {

    private val key = "a".repeat(64)

    @Test
    fun `hkdf matches RFC 5869 test case 1`() {
        val okm = SignalCrypto.hkdf(
            ikm = ByteArray(22) { 0x0b },
            salt = SignalCrypto.hex("000102030405060708090a0b0c"),
            info = SignalCrypto.hex("f0f1f2f3f4f5f6f7f8f9"),
            length = 42
        )
        assertArrayEquals(SignalCrypto.hex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"), okm)
    }

    @Test
    fun `a file encrypted the way Signal does opens with the pack key`() {
        val plain = "sticker bytes".toByteArray()
        assertArrayEquals(plain, SignalCrypto.decrypt(key, encrypt(plain)))
    }

    @Test
    fun `a file that does not match the key is refused`() {
        val file = encrypt("sticker".toByteArray()).also { it[20] = (it[20] + 1).toByte() }
        assertThrows(SignalPackException::class.java) { SignalCrypto.decrypt(key, file) }
    }

    @Test
    fun `manifest gives title, author, cover and stickers`() {
        val sticker1 = message { field(1, 7L); field(2, "😀") }
        val sticker2 = message { field(1, 9L); field(2, "🔥") }
        val manifest = message {
            field(1, "Cats")
            field(2, "Ann")
            field(3, sticker1)
            field(4, sticker1)
            field(4, sticker2)
        }
        val parsed = SignalManifestParser.parse(manifest)
        assertEquals("Cats", parsed.title)
        assertEquals("Ann", parsed.author)
        assertEquals(SignalSticker(7, "😀"), parsed.cover)
        assertEquals(listOf(SignalSticker(7, "😀"), SignalSticker(9, "🔥")), parsed.stickers)
    }

    @Test
    fun `links are read from signal art and sgnl addresses`() {
        val id = "0123456789abcdef0123456789abcdef"
        val link = "https://signal.art/addstickers/#pack_id=$id&pack_key=$key"
        assertEquals(SignalLink(id, key), SignalLink.parse("Look: $link"))
        assertEquals(SignalLink(id, key), SignalLink.parse("sgnl://addstickers/?pack_id=$id&pack_key=$key"))
        assertNull(SignalLink.parse("https://t.me/addstickers/HotCherry"))
        assertNull(SignalLink.parse("https://signal.art/addstickers/#pack_id=$id"))
    }

    /** IV + AES-256-CBC + HMAC-SHA256, with keys from HKDF, as Signal stores sticker files. */
    private fun encrypt(plain: ByteArray): ByteArray {
        val keys = SignalCrypto.hkdf(SignalCrypto.hex(key), ByteArray(32), "Sticker Pack".toByteArray(), 64)
        val iv = ByteArray(16) { it.toByte() }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keys.copyOfRange(0, 32), "AES"), IvParameterSpec(iv))
        val body = iv + cipher.doFinal(plain)
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(keys.copyOfRange(32, 64), "HmacSHA256")) }.doFinal(body)
        return body + mac
    }

    private class ProtoWriter {
        val out = ByteArrayOutputStream()
        fun varint(v: Long) {
            var x = v
            while (x >= 0x80) {
                out.write(((x and 0x7F) or 0x80).toInt())
                x = x ushr 7
            }
            out.write(x.toInt())
        }
        fun field(n: Int, v: Long) {
            varint((n shl 3).toLong())
            varint(v)
        }
        fun field(n: Int, v: String) = field(n, v.toByteArray())
        fun field(n: Int, v: ByteArray) {
            varint(((n shl 3) or 2).toLong())
            varint(v.size.toLong())
            out.write(v)
        }
    }

    private fun message(build: ProtoWriter.() -> Unit) = ProtoWriter().apply(build).out.toByteArray()
}
