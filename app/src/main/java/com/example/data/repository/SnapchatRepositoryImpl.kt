package com.example.data.repository

import com.example.data.remote.SnapchatApiService
import com.example.data.remote.SnapchatHtmlParser
import com.example.domain.model.AppError
import com.example.domain.model.SnapchatMedia
import com.example.domain.repository.SnapchatRepository
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class SnapchatRepositoryImpl @Inject constructor(
    private val apiService: SnapchatApiService,
    private val htmlParser: SnapchatHtmlParser
) : SnapchatRepository {

    override suspend fun resolvePublicMedia(rawUrl: String): Result<SnapchatMedia> =
        withContext(Dispatchers.IO) {
            try {
                val response = apiService.fetchPublicPage(rawUrl)
                val code = response.code()
                if (code == 401 || code == 403 || code == 404 || code == 410) {
                    return@withContext Result.failure(AppError.PrivateOrUnavailable)
                }
                if (!response.isSuccessful) {
                    return@withContext Result.failure(AppError.Generic)
                }

                val bodyString = response.body()?.string().orEmpty()
                if (bodyString.isBlank()) {
                    return@withContext Result.failure(AppError.PrivateOrUnavailable)
                }

                val finalUrl = response.raw().request.url.toString()
                htmlParser.parse(bodyString, finalUrl)
            } catch (_: UnknownHostException) {
                Result.failure(AppError.NoInternet)
            } catch (_: ConnectException) {
                Result.failure(AppError.NoInternet)
            } catch (_: SocketTimeoutException) {
                Result.failure(AppError.Generic)
            } catch (_: IOException) {
                Result.failure(AppError.NoInternet)
            } catch (_: Exception) {
                Result.failure(AppError.Generic)
            }
        }
}
