package com.mmplayer.android.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsltParserTest {
    @Test fun usltFrameInHandBuiltId3v23Decodes() {
        val lyrics = "[00:01.00]黄昏\n[00:05.50]总是走到黄昏"
        // v2.3 frames: 4-byte id + BE32 size + 2 flag bytes. TIT2 (skipped) then USLT:
        // encoding 0x01 (UTF-16 with BOM) + "eng" + empty description (00 00) + BOM-prefixed text.
        val tit2 = frame("TIT2", byteArrayOf(0x03) + "Song".toByteArray(Charsets.UTF_8))
        val text = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + lyrics.toByteArray(Charsets.UTF_16LE)
        val uslt = frame("USLT", byteArrayOf(0x01) + "eng".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0x00, 0x00) + text)
        val tag = "ID3".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(3, 0, 0x00) + synchsafe(tit2.size + uslt.size) + tit2 + uslt
        assertEquals(lyrics, UsltParser.parseId3(tag))
        // Truncated/garbage input must not throw.
        assertNull(UsltParser.parseId3("ID3".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(3, 0, 0, 0, 0, 0, 0)))
        assertNull(UsltParser.parseId3(byteArrayOf(1, 2, 3)))
    }

    @Test fun vorbisCommentLyricsKeyWins() {
        // Empty UNSYNCEDLYRICS must not win over the later LYRICS value (desktop: empty values don't stick).
        val block = le32(3) + "ref".toByteArray(Charsets.ISO_8859_1) + le32(3) +
            entry("ARTIST", "someone") + entry("UNSYNCEDLYRICS", "") + entry("LYRICS", "[00:01.00]第一行")
        assertEquals("[00:01.00]第一行", UsltParser.parseVorbisComment(block))
        assertNull(UsltParser.parseVorbisComment(ByteArray(4)))
    }

    private fun frame(id: String, body: ByteArray) =
        id.toByteArray(Charsets.ISO_8859_1) + be32(body.size) + byteArrayOf(0x00, 0x00) + body

    private fun entry(key: String, value: String): ByteArray {
        val kv = "$key=$value".toByteArray(Charsets.UTF_8)
        return le32(kv.size) + kv
    }

    private fun synchsafe(n: Int) = byteArrayOf(
        ((n shr 21) and 0x7F).toByte(), ((n shr 14) and 0x7F).toByte(), ((n shr 7) and 0x7F).toByte(), (n and 0x7F).toByte(),
    )

    private fun be32(n: Int) = byteArrayOf(
        ((n shr 24) and 0xFF).toByte(), ((n shr 16) and 0xFF).toByte(), ((n shr 8) and 0xFF).toByte(), (n and 0xFF).toByte(),
    )

    private fun le32(n: Int) = byteArrayOf((n and 0xFF).toByte(), ((n shr 8) and 0xFF).toByte(), ((n shr 16) and 0xFF).toByte(), ((n shr 24) and 0xFF).toByte())
}