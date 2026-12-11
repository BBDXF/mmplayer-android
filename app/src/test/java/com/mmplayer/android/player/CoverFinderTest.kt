package com.mmplayer.android.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure filename matching for the folder-image fallback: FOLDER_COVERS stems × jpg/jpeg/png, case-insensitive. */
class CoverFinderTest {
    @Test
    fun `matches folder cover names case insensitively`() {
        assertTrue(CoverFinder.isFolderCover("cover.jpg"))
        assertTrue(CoverFinder.isFolderCover("folder.png"))
        assertTrue(CoverFinder.isFolderCover("front.JPEG"))
        assertTrue(CoverFinder.isFolderCover("Album.jpeg"))
        assertTrue(CoverFinder.isFolderCover("FOLDER.PNG"))
    }

    @Test
    fun `rejects other names extensions and malformed names`() {
        assertFalse(CoverFinder.isFolderCover("song.mp3"))
        assertFalse(CoverFinder.isFolderCover("cover.mp3"))
        assertFalse(CoverFinder.isFolderCover("cover.gif"))
        assertFalse(CoverFinder.isFolderCover("front cover.jpg"))
        assertFalse(CoverFinder.isFolderCover("folder.jpg.txt"))
        assertFalse(CoverFinder.isFolderCover("cover"))
        assertFalse(CoverFinder.isFolderCover(".jpg"))
        assertFalse(CoverFinder.isFolderCover("cover."))
    }
}