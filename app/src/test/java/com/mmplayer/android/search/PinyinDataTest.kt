package com.mmplayer.android.search

import org.junit.Assert.*
import org.junit.Test

class PinyinDataTest {
    /** mirror of SearchRanker's syllable lookup */
    private fun syl(ch: Char): String {
        val cp = ch.code
        if (cp < PinyinData.PY_LO || cp >= PinyinData.PY_LO + PinyinData.PY_DATA.length) return ""
        val idx = PinyinData.PY_DATA[cp - PinyinData.PY_LO].code - 0x101
        return if (idx in PinyinData.PY_SYL.indices) PinyinData.PY_SYL[idx] else ""
    }

    @Test fun coversFullRangeAndSentinel() {
        assertEquals(0x9FFF - 0x3400 + 1, PinyinData.PY_DATA.length)
        // 0x100 = no reading
        assertTrue(PinyinData.PY_DATA.contains('\u0100'))
        for (c in PinyinData.PY_DATA) assertTrue(c.code in 0x100..(0x100 + PinyinData.PY_SYL.size))
    }

    @Test fun syllablesSortedAndUnique() {
        assertEquals(PinyinData.PY_SYL.size, PinyinData.PY_SYL.distinct().size)
        assertEquals(PinyinData.PY_SYL, PinyinData.PY_SYL.sorted())
    }

    @Test fun sampleReadings() {
        assertEquals("zhong", syl('中'))
        assertEquals("guo", syl('国'))
        assertEquals("tian", syl('天'))
        assertEquals("qing", syl('晴'))
        assertEquals("jie", syl('杰'))
        assertEquals("lun", syl('伦'))
        assertEquals("le", syl('乐')) // primary; the alt table adds "yue"
        assertEquals("", syl('A')) // below PY_LO
    }
}