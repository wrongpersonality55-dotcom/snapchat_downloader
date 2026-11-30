package com.example.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [DownloadEntity::class],
    version = 1,
    exportSchema = false
)
abstract class SnapSaveDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
}
