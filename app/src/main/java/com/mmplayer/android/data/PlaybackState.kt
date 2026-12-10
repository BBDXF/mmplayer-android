package com.mmplayer.android.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "playback_state")
data class PlaybackState(@PrimaryKey val id: Int = 1, val json: String)

@Dao
interface PlaybackStateDao {
    @Query("SELECT * FROM playback_state WHERE id = 1") fun load(): PlaybackState?
    @Upsert fun save(state: PlaybackState)
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS playback_state (id INTEGER NOT NULL, json TEXT NOT NULL, PRIMARY KEY(id))")
    }
}
