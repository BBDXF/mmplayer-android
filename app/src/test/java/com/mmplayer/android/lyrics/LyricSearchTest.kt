package com.mmplayer.android.lyrics

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LyricSearchTest {
    private val target = LyricTarget.of("周传雄 《黄昏》 完整版", "某UP主", 344_000)
    private fun c(plugin: String, id: String, title: String = "黄昏", artist: String = "周传雄", durationMs: Long = 344_000) =
        LyricCandidate(plugin, id, title, artist, durationMs = durationMs)

    @Test fun picksBestCandidateAcrossAllPlugins() = runBlocking {
        val searched = mutableListOf<String>()
        val outcome = LyricSearch.find(target, listOf("netease", "qq"), { id, keyword ->
            synchronized(searched) { searched += "$id|$keyword" }
            if (id == "netease") listOf(c(id, "n1", title = "黄昏 (Live)")) else listOf(c(id, "q1"))
        }, { "[00:01]${it.pluginId}:${it.id}" })
        assertEquals("qq:q1", outcome.lines.single().text)
        assertEquals(setOf("netease|黄昏 周传雄", "qq|黄昏 周传雄"), searched.toSet()) // first keyword was enough
        assertFalse(outcome.failed)
    }

    @Test fun fallsBackToNextCandidateWhenOneHasNoLyrics() = runBlocking {
        val outcome = LyricSearch.find(target, listOf("a"), { id, _ -> listOf(c(id, "empty"), c(id, "good", durationMs = 343_000)) },
            { if (it.id == "empty") null else "[00:01]ok" })
        assertEquals("good", outcome.chosen?.candidate?.id)
    }

    @Test fun triesLaterKeywordsAndReportsFailures() = runBlocking {
        val outcome = LyricSearch.find(target, listOf("broken", "ok"), { id, keyword ->
            if (id == "broken") error("offline")
            if (keyword == "黄昏") listOf(c(id, "x")) else emptyList()
        }, { "[00:01]found" })
        assertEquals("found", outcome.lines.single().text)
        assertTrue(outcome.failed) // a source errored: caller must not cache "no lyrics"
    }

    @Test fun noAcceptableCandidateReturnsEmptyCleanly() = runBlocking {
        val outcome = LyricSearch.find(target, listOf("a"), { id, _ -> listOf(c(id, "z", title = "别的歌", artist = "别人")) }, { fail("must not fetch"); null })
        assertNull(outcome.text); assertFalse(outcome.failed)
    }
}
