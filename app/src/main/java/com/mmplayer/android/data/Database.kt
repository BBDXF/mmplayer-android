package com.mmplayer.android.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "folders")
data class MusicFolder(@PrimaryKey val uri: String, val name: String)

@Entity(tableName = "songs", indices = [Index(value = ["uri"], unique = true), Index("folderUri")])
data class Song(
    @PrimaryKey val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0,
    val folderUri: String = "",
    val relativeDir: String = "",
    val fileName: String = "",
    val lastModified: Long = 0,
    val isOnline: Boolean = false,
    val pluginId: String? = null,
    val sourceJson: String? = null,
)

@Entity(tableName = "playlists")
data class Playlist(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val createdAt: Long = System.currentTimeMillis())

@Entity(
    tableName = "playlist_songs", primaryKeys = ["playlistId", "songId"],
    foreignKeys = [
        ForeignKey(entity = Playlist::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Song::class, parentColumns = ["id"], childColumns = ["songId"], onDelete = ForeignKey.CASCADE),
    ], indices = [Index("songId")],
)
data class PlaylistSongCrossRef(val playlistId: Long, val songId: String, val position: Int)

@Dao
interface MusicDao {
    @Query("SELECT * FROM folders ORDER BY name") fun folders(): Flow<List<MusicFolder>>
    @Query("SELECT * FROM folders") suspend fun folderSnapshot(): List<MusicFolder>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addFolder(folder: MusicFolder)
    @Query("DELETE FROM folders WHERE uri = :uri") suspend fun deleteFolder(uri: String)
    @Query("SELECT * FROM songs ORDER BY title COLLATE NOCASE") fun songs(): Flow<List<Song>>
    @Query("SELECT * FROM songs WHERE folderUri = :root") suspend fun songsInRoot(root: String): List<Song>
    @Query("SELECT * FROM songs WHERE id = :id") suspend fun song(id: String): Song?
    @Upsert suspend fun upsert(songs: List<Song>)
    @Query("DELETE FROM songs WHERE id = :id") suspend fun deleteSong(id: String)
    @Query("DELETE FROM songs WHERE folderUri = :root") suspend fun deleteRootSongs(root: String)
    @Transaction suspend fun reconcile(changed: List<Song>, deletedIds: List<String>) {
        upsert(changed)
        deletedIds.forEach { deleteSong(it) }
    }
    @Transaction suspend fun removeFolder(root: String) { deleteRootSongs(root); deleteFolder(root) }
    @Query("SELECT * FROM playlists ORDER BY createdAt") fun playlists(): Flow<List<Playlist>>
    @Insert suspend fun createPlaylist(playlist: Playlist): Long
    @Query("UPDATE playlists SET name = :name WHERE id = :id") suspend fun renamePlaylist(id: Long, name: String)
    @Query("DELETE FROM playlists WHERE id = :id") suspend fun deletePlaylist(id: Long)
    @Query("SELECT s.* FROM songs s INNER JOIN playlist_songs p ON s.id = p.songId WHERE p.playlistId = :id ORDER BY p.position")
    fun playlistSongs(id: Long): Flow<List<Song>>
    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_songs WHERE playlistId = :id") suspend fun nextPosition(id: Long): Int
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertCrossRef(ref: PlaylistSongCrossRef)
    @Transaction suspend fun addToPlaylist(id: Long, songId: String) { insertCrossRef(PlaylistSongCrossRef(id, songId, nextPosition(id))) }
    @Transaction suspend fun appendSongs(id: Long, songIds: List<String>) {
        var position = nextPosition(id)
        songIds.distinct().forEach { insertCrossRef(PlaylistSongCrossRef(id, it, position++)) }
    }
    @Query("DELETE FROM playlist_songs WHERE playlistId = :id AND songId = :songId") suspend fun removeFromPlaylist(id: Long, songId: String)
}

@Database(entities = [MusicFolder::class, Song::class, Playlist::class, PlaylistSongCrossRef::class, PlaybackState::class], version = 2, exportSchema = true)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun musicDao(): MusicDao
    abstract fun playbackStateDao(): PlaybackStateDao
}
