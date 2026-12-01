package com.snapmacro.domain.model

enum class MfpConnectionState {
    CONNECTED,
    EXPIRED,
    NOT_CONNECTED,
}

data class MfpSessionStatus(
    val state: MfpConnectionState,
    val savedAtEpochMs: Long? = null,
    val lastCheckedEpochMs: Long? = null,
    val detail: String? = null,
)
