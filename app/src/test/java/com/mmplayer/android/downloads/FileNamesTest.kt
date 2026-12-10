package com.mmplayer.android.downloads

import org.junit.Assert.*
import org.junit.Test

class FileNamesTest {
    @Test fun sanitizesSeparatorsControlsAndReservedNames() {
        assertEquals("a_b_c_d_e_f_g_h_i_", FileNames.sanitize("a/b\\c:d*e?f\"g<h>i|"))
        assertEquals("歌 手", FileNames.sanitize("  歌  手...  "))
        assertEquals("_CON", FileNames.sanitize("CON"))
        assertEquals("_LPT1", FileNames.sanitize("LPT1"))
        assertEquals("未知", FileNames.sanitize(" . "))
        assertFalse(FileNames.sanitize("a\nb").contains('\n'))
    }
    @Test fun boundsUtf8AndKeepsUnicodeIntact() {
        val title = FileNames.sanitize("音".repeat(200))
        assertTrue(title.toByteArray(Charsets.UTF_8).size <= 100)
        val name = FileNames.name("歌".repeat(200), "🎵".repeat(100), "flac")
        assertTrue(name.toByteArray(Charsets.UTF_8).size < 255)
        assertFalse(name.contains('\uFFFD'))
    }
    @Test fun extensionPrefersMimeThenUrl() {
        assertEquals("m4a", FileNames.extension("audio/mp4", "https://example.com/stream"))
        assertEquals("eac3", FileNames.extension("audio/ec-3", "https://example.com/stream"))
        assertEquals("flac", FileNames.extension("audio/flac; charset=utf-8", "https://example.com/song.mp3"))
        assertEquals("m4a", FileNames.extension("application/octet-stream", "https://example.com/song.M4A?token=x"))
        assertEquals("mp3", FileNames.extension(null, "https://example.com/stream"))
        assertEquals("歌手 - 标题.mp3", FileNames.name("歌手", "标题", "mp3"))
    }
}
