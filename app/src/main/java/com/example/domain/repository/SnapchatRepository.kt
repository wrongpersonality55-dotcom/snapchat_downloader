package com.example.domain.repository

import com.example.domain.model.SnapchatMedia

interface SnapchatRepository {
    suspend fun resolvePublicMedia(rawUrl: String): Result<SnapchatMedia>
}
