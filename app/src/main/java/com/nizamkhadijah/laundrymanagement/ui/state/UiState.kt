package com.nizamkhadijah.laundrymanagement.ui.state

sealed interface UiState<out T> {
    data class Loading(
        val message: String? = null
    ) : UiState<Nothing>

    data class Empty(
        val title: String,
        val description: String,
        val actionLabel: String? = null
    ) : UiState<Nothing>

    data class Error(
        val title: String,
        val description: String,
        val retryLabel: String? = null
    ) : UiState<Nothing>

    data class Offline(
        val title: String,
        val description: String
    ) : UiState<Nothing>

    data class Success<T>(
        val data: T,
        val bannerMessage: String? = null
    ) : UiState<T>
}

enum class PreviewStateType {
    LOADING,
    EMPTY,
    ERROR,
    OFFLINE,
    SUCCESS
}
