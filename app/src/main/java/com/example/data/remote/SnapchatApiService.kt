package com.example.data.remote

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Url

interface SnapchatApiService {
    @GET
    suspend fun fetchPublicPage(
        @Url url: String,
        @Header("Accept") accept: String = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        @Header("Accept-Language") acceptLanguage: String = "en-US,en;q=0.9"
    ): Response<ResponseBody>
}
