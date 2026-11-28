package com.glueck.app.core.ui

/**
 * Standard UI state model supporting Loading / Empty / Error / Success across all 25 flows.
 */
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data object Empty : UiState<Nothing>
    data class Error(val messageResId: Int? = null, val fallbackMessage: String? = null) : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
}
