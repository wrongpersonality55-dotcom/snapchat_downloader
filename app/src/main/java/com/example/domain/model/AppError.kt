package com.example.domain.model

sealed class AppError : Exception() {
    data object InvalidLink : AppError()
    data object PrivateOrUnavailable : AppError()
    data object NoInternet : AppError()
    data object WifiOnlyRequired : AppError()
    data object StorageFull : AppError()
    data object Generic : AppError()
}
