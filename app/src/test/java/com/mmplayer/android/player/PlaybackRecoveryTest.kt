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
    fun inPlaceRetryOncePerGeneration() {
        val r = PlaybackRecovery()
        assertTrue(r.canRetryInPlace(gen = 7, lastBackupTried = true, posMs = 5_000))
        assertFalse(r.canRetryInPlace(gen = 7, lastBackupTried = true, posMs = 5_000)) // used this gen
        assertTrue(r.canRetryInPlace(gen = 8, lastBackupTried = true, posMs = 5_000)) // new gen
        assertFalse(r.canRetryInPlace(gen = 9, lastBackupTried = false, posMs = 5_000)) // backups remain
        assertFalse(r.canRetryInPlace(gen = 10, lastBackupTried = true, posMs = 0)) // no position
    }
}