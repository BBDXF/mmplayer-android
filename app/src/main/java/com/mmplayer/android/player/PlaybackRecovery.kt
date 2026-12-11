package com.mmplayer.android.player

/**
 * Recovery state machine ported from desktop mmplayer app/player.ts:87-121:
 * live streams restart with 1/2/4/8/16 s backoff (max 5 tries; the counter resets after
 * 30 s without a retry), non-live online songs retry once in place after the last backup
 * URL also failed, and consecutive errors skip at most 3 queue entries in a row.
 * Pure logic — [PlayerConnection] supplies the coroutines, delays and generation guards.
 */
class PlaybackRecovery {

    /** Live retry counter (desktop recTries). */
    var recTries: Int = 0
        private set

    /** Wall-clock of the last play request / retry execution (desktop recPlayAt). */
    var recPlayAt: Long = 0L
        private set

    /** Generation of the single allowed in-place retry (desktop recOnceGen). */
    private var recOnceGen: Int = -1

    /** Consecutive errors (desktop pl.errors). */
    var errors: Int = 0
        private set

    /** New play request (desktop playIndex0: player.ts:220-221). */
    fun onNewPlay(now: Long) {
        recTries = 0
        recPlayAt = now
    }

    /**
     * Live end-file decision (desktop tryRecover live branch, player.ts:97-107): reset the
     * counter when the last retry is older than [RESET_AFTER_MS], give up after [MAX_TRIES],
     * else retry with 1000·2^recTries ms backoff.
     */
    fun liveRecover(now: Long): LiveDecision {
        if (now - recPlayAt > RESET_AFTER_MS) recTries = 0
        if (recTries >= MAX_TRIES) return LiveDecision.GiveUp
        val delayMs = 1000L shl recTries
        recTries++
        return LiveDecision.Retry(delayMs)
    }

    /** A delayed live retry actually fired (desktop stamps recPlayAt inside the timeout). */
    fun markRetryExecuted(now: Long) {
        recPlayAt = now
    }

    /**
     * In-place retry once per generation (desktop tryRecover non-live branch, player.ts:109-114):
     * error reason only, last backup URL already tried, playback past zero. Consumes the retry.
     */
    fun canRetryInPlace(gen: Int, lastBackupTried: Boolean, posMs: Long): Boolean {
        if (recOnceGen == gen || !lastBackupTried || posMs <= 0) return false
        recOnceGen = gen
        return true
    }

    /** End-file error or resolve failure (desktop errors++). */
    fun noteError() { errors++ }

    /** A track finished successfully (desktop onEnded, player.ts:202: errors = 0). */
    fun noteEnded() { errors = 0 }

    /** Skip broken files, but not forever (desktop skipAfterError: errors < 3, not the last slot). */
    fun shouldSkip(cur: Int, queueSize: Int): Boolean = errors < MAX_SKIPS && cur + 1 < queueSize

    companion object {
        const val MAX_TRIES = 5
        const val MAX_SKIPS = 3
        const val RESET_AFTER_MS = 30_000L
    }
}

/** Outcome of [PlaybackRecovery.liveRecover]. */
sealed interface LiveDecision {
    data class Retry(val delayMs: Long) : LiveDecision
    data object GiveUp : LiveDecision
}