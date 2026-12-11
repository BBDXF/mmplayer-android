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