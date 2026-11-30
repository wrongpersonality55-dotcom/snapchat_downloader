package com.example.domain.usecase

import com.example.domain.model.AppError
import com.example.domain.model.SnapchatMedia
import com.example.domain.repository.SnapchatRepository
import com.example.util.NetworkMonitor
import com.example.util.SnapchatUrlParser
import javax.inject.Inject

class ResolveSnapchatLinkUseCase @Inject constructor(
    private val snapchatRepository: SnapchatRepository,
    private val networkMonitor: NetworkMonitor
) {
    suspend operator fun invoke(rawInput: String): Result<SnapchatMedia> {
        val normalizedUrl = SnapchatUrlParser.extractFirstSnapchatUrl(rawInput)
            ?: return Result.failure(AppError.InvalidLink)

        if (!networkMonitor.isConnected()) {
            return Result.failure(AppError.NoInternet)
        }

        return snapchatRepository.resolvePublicMedia(normalizedUrl)
    }
}
