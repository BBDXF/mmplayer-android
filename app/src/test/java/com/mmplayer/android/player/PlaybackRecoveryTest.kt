package com.mmplayer.android.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRecoveryTest {

    @Test
    fun backoffSequenceThenGiveUp() {
        val r = PlaybackRecovery()
        r.onNewPlay(1_000_000)
        val outcomes = mutableListOf<Long>()
        repeat(6) {
            when (val d = r.liveRecover(1_000_000)) {
                is LiveDecision.Retry -> outcomes += d.delayMs
                LiveDecision.GiveUp -> outcomes += -1
            }
        }
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L, 16000L, -1L), outcomes)
    }

    @Test
    fun counterResetsAfter30sIdle() {
        val r = PlaybackRecovery()
        r.onNewPlay(0)
        assertTrue(r.liveRecover(0) is LiveDecision.Retry) // recTries 1
        assertTrue(r.liveRecover(10_000) is LiveDecision.Retry) // within 30 s: recTries 2
        // 40 s since the play request → counter reset → back to 1 s
        assertEquals(LiveDecision.Retry(1000L), r.liveRecover(40_000))
    }

    @Test
    fun retryExecutionStampsRecPlayAt() {
        val r = PlaybackRecovery()
        r.onNewPlay(0)
        r.liveRecover(0) // recTries 1
        r.markRetryExecuted(2_000)
        // 2.5 s after the retry execution (not the play request): no reset, recTries 2
        assertEquals(LiveDecision.Retry(2000L), r.liveRecover(2_500))
    }

    @Test
    fun newPlayResetsLiveCounter() {
        val r = PlaybackRecovery()
        r.liveRecover(0)
        r.liveRecover(1)
        assertEquals(2, r.recTries)
        r.onNewPlay(5_000)
        assertEquals(0, r.recTries)
        assertEquals(5_000L, r.recPlayAt)
    }

    @Test
    fun inPlaceRetryOncePerGeneration() {
        val r = PlaybackRecovery()
        assertTrue(r.canRetryInPlace(gen = 7, lastBackupTried = true, posMs = 5_000))
        assertFalse(r.canRetryInPlace(gen = 7, lastBackupTried = true, posMs = 5_000)) // used this gen
        assertTrue(r.canRetryInPlace(gen = 8, lastBackupTried = true, posMs = 5_000)) // new gen
        assertFalse(r.canRetryInPlace(gen = 9, lastBackupTried = false, posMs = 5_000)) // backups remain
        assertFalse(r.canRetryInPlace(gen = 10, lastBackupTried = true, posMs = 0)) // no position
    }

    @Test
    fun errorSkipCounter() {
        val r = PlaybackRecovery()
        r.noteError()
        r.noteError()
        assertTrue(r.shouldSkip(cur = 0, queueSize = 5))
        r.noteError() // errors = 3: no more skipping
        assertFalse(r.shouldSkip(cur = 0, queueSize = 5))
        r.noteEnded()
        assertTrue(r.shouldSkip(cur = 0, queueSize = 5))
        assertFalse(r.shouldSkip(cur = 4, queueSize = 5)) // last slot
        assertFalse(r.shouldSkip(cur = 0, queueSize = 1)) // single track
    }
}