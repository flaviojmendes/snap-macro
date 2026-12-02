package com.snapmacro.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.snapmacro.data.local.SettingsStore
import com.snapmacro.data.remote.MfpProtocol
import com.snapmacro.data.repository.MealRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MfpAuthUiState(
    val currentUrl: String = MfpLoginUrl,
    val isLoading: Boolean = true,
    val sessionCaptured: Boolean = false,
    val feedbackMessage: String? = null,
    val isError: Boolean = false,
) {
    companion object {
        const val MfpLoginUrl = "https://www.myfitnesspal.com/account/login"
    }
}

class MfpAuthViewModel(
    private val settingsStore: SettingsStore,
    private val mealRepository: MealRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MfpAuthUiState())
    val uiState: StateFlow<MfpAuthUiState> = _uiState.asStateFlow()

    fun onPageStarted(url: String?) {
        _uiState.update {
            it.copy(
                currentUrl = url ?: it.currentUrl,
                isLoading = true,
            )
        }
    }

    fun onPageFinished(url: String?, cookies: String?, userAgent: String?) {
        _uiState.update {
            it.copy(
                currentUrl = url ?: it.currentUrl,
                isLoading = false,
            )
        }
        if (url.isNullOrBlank() || cookies.isNullOrBlank()) return
        if (_uiState.value.sessionCaptured) return

        if (isPostLoginMfpUrl(url) && MfpProtocol.hasRealMfpSessionCookie(cookies)) {
            persistSession(cookies, userAgent, automatic = true)
        }
    }

    fun saveSessionManually(cookies: String?, userAgent: String?) {
        if (cookies.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    feedbackMessage = "No cookies found yet. Please complete login in the page above first.",
                    isError = true,
                )
            }
            return
        }
        persistSession(cookies, userAgent, automatic = false)
    }

    private fun persistSession(cookies: String, userAgent: String?, automatic: Boolean) {
        settingsStore.saveMfpSession(cookies = cookies, userAgent = userAgent)
        val hasToken = MfpProtocol.hasRealMfpSessionCookie(cookies)
        _uiState.update {
            it.copy(
                sessionCaptured = true,
                isError = false,
                feedbackMessage = when {
                    automatic -> "MyFitnessPal session captured automatically!"
                    hasToken -> "MyFitnessPal session saved!"
                    else -> "Cookies saved (sign-in token not detected yet — test connection in Settings)."
                },
            )
        }
        viewModelScope.launch {
            mealRepository.retryAllPending()
            mealRepository.syncTodayFromMfp()
        }
    }

    private fun isPostLoginMfpUrl(url: String): Boolean {
        val lower = url.lowercase()
        val isMfpHost = lower.startsWith("https://www.myfitnesspal.com") ||
            lower.startsWith("https://myfitnesspal.com")
        if (!isMfpHost) return false
        return !lower.contains("/account/login") &&
            !lower.contains("/account/create") &&
            !lower.contains("/api/auth/")
    }

    class Factory(
        private val settingsStore: SettingsStore,
        private val mealRepository: MealRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MfpAuthViewModel(settingsStore, mealRepository) as T
        }
    }
}
