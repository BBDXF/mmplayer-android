package com.mmplayer.android.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * NETWORK_TUNING must reach nativeCreate as create-time options: mpv treats these names
 * as options, not properties, so set-property after mpv_initialize fails silently.
 * Values are pinned to desktop mmplayer app/player.ts:43-54.
 */
class NetworkTuningTest {

    @Test
    fun networkTuningIsAppliedAsCreateOptions() {
        val options = MpvPlayer.createOptionList(MpvPlayer.NETWORK_TUNING, emptyArray())
        assertEquals("vid=no", options.first())
        listOf(
            "cache=yes",
            "demuxer-max-bytes=32MiB",
            "demuxer-readahead-secs=30",
            "cache-secs=60",
            "network-timeout=20",
            "stream-lavf-o=reconnect=1,reconnect_streamed=1,reconnect_on_network_error=1,reconnect_delay_max=10",
        ).forEach { expected ->
            assertTrue("missing create-time option: $expected", options.contains(expected))
        }
    }

    @Test
    fun callerOptionsComeAfterTuningAndWin() {
        val options = MpvPlayer.createOptionList(MpvPlayer.NETWORK_TUNING, arrayOf("cache=no"))
        assertEquals("vid=no", options.first())
        // mpv applies options last-wins: the caller's "cache=no" must land after tuning's "cache=yes".
        assertEquals("cache=no", options.last())
        val extraIdx = options.lastIndex
        assertTrue(MpvPlayer.NETWORK_TUNING.all { tuning ->
            val i = options.indexOf(tuning)
            i >= 0 && i < extraIdx
        })
    }
}