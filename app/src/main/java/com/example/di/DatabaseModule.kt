package com.example.di

import android.content.Context
import androidx.room.Room
import com.example.data.local.db.DownloadDao
import com.example.data.local.db.SnapSaveDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideSnapSaveDatabase(
        @ApplicationContext context: Context
    ): SnapSaveDatabase {
        return Room.databaseBuilder(
            context,
            SnapSaveDatabase::class.java,
            "snapsave_database.db"
        ).build()
    }

    @Provides
    fun provideDownloadDao(database: SnapSaveDatabase): DownloadDao {
        return database.downloadDao()
    }
}
