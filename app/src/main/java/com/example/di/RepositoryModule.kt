package com.example.di

import com.example.data.repository.DownloadHistoryRepositoryImpl
import com.example.data.repository.SettingsRepositoryImpl
import com.example.data.repository.SnapchatRepositoryImpl
import com.example.domain.repository.DownloadHistoryRepository
import com.example.domain.repository.SettingsRepository
import com.example.domain.repository.SnapchatRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindSnapchatRepository(
        impl: SnapchatRepositoryImpl
    ): SnapchatRepository

    @Binds
    @Singleton
    abstract fun bindDownloadHistoryRepository(
        impl: DownloadHistoryRepositoryImpl
    ): DownloadHistoryRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(
        impl: SettingsRepositoryImpl
    ): SettingsRepository
}
