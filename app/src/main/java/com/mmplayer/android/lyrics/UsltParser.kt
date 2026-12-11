package com.mmplayer.android.lyrics

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Embedded lyric tags from the head bytes of an audio file — the Android twin of the desktop's native
 * `mod_tags.cpp` USLT/ULT frame + FLAC VORBIS_COMMENT handling. Pure functions; [LyricsRepository] does the
 * I/O (SAF head reads, FLAC metadata-block walk) and feeds it the bytes.
 */
object UsltParser {
    /** Desktop parity: an ID3v2 tag larger than this is treated as corrupt. */
    private const val MAX_TAG_BYTES = 64L shl 20
    private val GBK: Charset = Charset.forName("GBK")

    /** Synchsafe ID3v2 tag body size from a 10-byte header; −1 when not ID3 or oversized/corrupt. */
    fun id3TagSize(head: ByteArray): Int {
        if (head.size < 10 || !head.startsWithId3()) return -1
        val size = syncSafe(head, 6)
        return if (size.toLong() + 10 > MAX_TAG_BYTES) -1 else size
    }

    /** Full ID3v2 tag bytes (header + frames, exactly as read from the file start) → lyrics text, or null. */
    fun parseId3(bytes: ByteArray): String? {
        if (bytes.size < 10 || !bytes.startsWithId3()) return null
        val ver = bytes[3].toInt()
        if (ver < 2 || ver > 4) return null
        val flags = bytes[5].toInt() and 0xFF
        var tag = bytes.copyOfRange(10, minOf(bytes.size, 10 + syncSafe(bytes, 6)))
        if (flags and 0x80 != 0 && ver < 4) tag = deunsynchronise(tag) // v2.2/2.3 tag-level unsynchronisation
        var p = 0
        if (flags and 0x40 != 0 && tag.size >= 4) p = if (ver == 4) syncSafe(tag, 0) else 4 + be32(tag, 0) // extended header
        val idLen = if (ver == 2) 3 else 4
        val headLen = if (ver == 2) 6 else 10
        while (p + headLen <= tag.size) {
            if (tag[p] == 0.toByte()) break // frame padding
            val id = String(tag, p, idLen, Charsets.ISO_8859_1)
            val size = if (ver == 2) be24(tag, p + 3) else if (ver == 4) syncSafe(tag, p + 4) else be32(tag, p + 4)
            val frameFlags = if (ver == 2) 0 else be16(tag, p + 8)
            val start = p + headLen
            if (size < 0 || start + size.toLong() > tag.size) break
            var body = tag.copyOfRange(start, start + size)
            p = start + size
            if (ver == 4 && frameFlags and 0x0002 != 0) body = deunsynchronise(body)
            if (ver == 4 && frameFlags and 0x0001 != 0 && body.size >= 4) body = body.copyOfRange(4, body.size) // data-length indicator
            if (body.isEmpty()) continue
            if (id == "USLT" || id == "ULT") { // ULT is the v2.2 lyrics frame
                val text = usltText(body)
                if (!text.isNullOrEmpty()) return text
            }
        }
        return null
    }

    /** FLAC VORBIS_COMMENT block bytes → lyrics text, or null (keys LYRICS / UNSYNCEDLYRICS / "UNSYNCED LYRICS"). */
    fun parseVorbisComment(block: ByteArray): String? {
        if (block.size < 4) return null
        var p = 4 + le32(block, 0) // vendor string length + vendor
        if (p < 0 || p + 4 > block.size) return null
        val count = le32(block, p)
        p += 4
        var i = 0
        while (i < count && p + 4 <= block.size) {
            val len = le32(block, p)
            p += 4
            if (len < 0 || p + len.toLong() > block.size) break
            var eq = -1
            for (k in p until p + len) if (block[k] == '='.code.toByte()) { eq = k; break }
            if (eq >= 0) {
                val key = String(block, p, eq - p, Charsets.ISO_8859_1).uppercase()
                if (key == "LYRICS" || key == "UNSYNCEDLYRICS" || key == "UNSYNCED LYRICS") {
                    val text = legacyText(block.copyOfRange(eq + 1, p + len))
                    if (text.isNotEmpty()) return text // desktop: empty values don't win, later keys may
                }
            }
            p += len
            i++
        }
        return null
    }

    // ---- USLT frame ----

    /** USLT body: encoding byte + 3 language bytes + NUL-terminated description + the lyrics. */
    private fun usltText(body: ByteArray): String? {
        if (body.size < 5) return null
        val enc = body[0].toInt() and 0xFF
        val q = skipTerm(body, 4, enc)
        if (q >= body.size) return null
        return decodeId3(enc, body.copyOfRange(q, body.size))
    }

    /** Position after the NUL-terminated string at [from]; UTF-16 terminators are two zero bytes. */
    private fun skipTerm(bytes: ByteArray, from: Int, enc: Int): Int {
        if (enc == 1 || enc == 2) {
            var q = from
            while (q + 1 < bytes.size && !(bytes[q] == 0.toByte() && bytes[q + 1] == 0.toByte())) q += 2
            return q + 2
        }
        var z = from
        while (z < bytes.size && bytes[z] != 0.toByte()) z++
        return if (z < bytes.size) z + 1 else bytes.size
    }

    /** Desktop decode_id3: 0 = Latin-1 (maybe really UTF-8/GBK), 1 = UTF-16 with BOM, 2 = UTF-16BE, else UTF-8. */
    private fun decodeId3(enc: Int, bytes: ByteArray): String = when (enc) {
        0 -> trim(legacyText(cutAtNul(bytes)))
        1 -> trim(cutNulChar(utf16(bytes, false)))
        2 -> trim(cutNulChar(utf16(bytes, true)))
        else -> trim(String(cutAtNul(bytes), Charsets.UTF_8))
    }

    private fun cutAtNul(bytes: ByteArray): ByteArray {
        val z = bytes.indexOfFirst { it == 0.toByte() }
        return if (z < 0) bytes else bytes.copyOfRange(0, z)
    }

    private fun cutNulChar(s: String): String {
        val z = s.indexOf('\u0000')
        return if (z < 0) s else s.substring(0, z)
    }

    /** BOM decides the endianness (desktop utf16_to_utf8); stops at the first NUL code unit via [cutNulChar]. */
    private fun utf16(bytes: ByteArray, be: Boolean): String {
        var i = 0
        var big = be
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) { big = false; i = 2 }
            else if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) { big = true; i = 2 }
        }
        return String(bytes, i, bytes.size - i, if (big) Charsets.UTF_16BE else Charsets.UTF_16LE)
    }

    /** Desktop trim: trailing NUL/space/CR/LF, leading space/NUL. */
    private fun trim(s: String): String {
        var end = s.length
        while (end > 0 && (s[end - 1] == '\u0000' || s[end - 1] == ' ' || s[end - 1] == '\r' || s[end - 1] == '\n')) end--
        var start = 0
        while (start < end && (s[start] == ' ' || s[start] == '\u0000')) start++
        return s.substring(start, end)
    }

    /** Desktop legacy_text: plain ASCII or valid UTF-8 wins, then GBK, else Latin-1. */
    private fun legacyText(bytes: ByteArray): String {
        if (bytes.all { it.toInt() and 0x80 == 0 }) return String(bytes, Charsets.UTF_8)
        decodeStrict(Charsets.UTF_8, bytes)?.let { return it }
        return decodeStrict(GBK, bytes) ?: String(bytes, Charsets.ISO_8859_1)
    }

    private fun decodeStrict(charset: Charset, bytes: ByteArray): String? = try {
        charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: Exception) { null }

    // ---- ID3v2 plumbing ----

    /** Drop FF 00 → FF (unsynchronisation). */
    private fun deunsynchronise(bytes: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(bytes.size)
        var i = 0
        while (i < bytes.size) {
            out.write(bytes[i].toInt())
            if (bytes[i] == 0xFF.toByte() && i + 1 < bytes.size && bytes[i + 1] == 0.toByte()) i++
            i++
        }
        return out.toByteArray()
    }

    private fun ByteArray.startsWithId3() = size >= 3 && this[0] == 'I'.code.toByte() && this[1] == 'D'.code.toByte() && this[2] == '3'.code.toByte()

    private fun syncSafe(b: ByteArray, o: Int): Int {
        if (o < 0 || o + 4 > b.size) return 0
        return ((b[o].toInt() and 0x7F) shl 21) or ((b[o + 1].toInt() and 0x7F) shl 14) or ((b[o + 2].toInt() and 0x7F) shl 7) or (b[o + 3].toInt() and 0x7F)
    }

    private fun be32(b: ByteArray, o: Int): Int {
        if (o < 0 || o + 4 > b.size) return 0
        return (b[o].toInt() and 0xFF) shl 24 or ((b[o + 1].toInt() and 0xFF) shl 16) or ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)
    }

    private fun be24(b: ByteArray, o: Int): Int {
        if (o < 0 || o + 3 > b.size) return 0
        return (b[o].toInt() and 0xFF) shl 16 or ((b[o + 1].toInt() and 0xFF) shl 8) or (b[o + 2].toInt() and 0xFF)
    }

    private fun be16(b: ByteArray, o: Int): Int {
        if (o < 0 || o + 2 > b.size) return 0
        return (b[o].toInt() and 0xFF) shl 8 or (b[o + 1].toInt() and 0xFF)
    }

    private fun le32(b: ByteArray, o: Int): Int {
        if (o < 0 || o + 4 > b.size) return 0
        return (b[o + 3].toInt() and 0xFF) shl 24 or ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 1].toInt() and 0xFF) shl 8) or (b[o].toInt() and 0xFF)
    }
}