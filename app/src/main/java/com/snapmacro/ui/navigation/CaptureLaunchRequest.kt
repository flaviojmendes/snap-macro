package com.snapmacro.ui.navigation

import android.net.Uri

enum class CaptureStartMode {
    CAMERA,
    IMPORTED_PHOTO,
    BARCODE,
    VOICE_TEXT,
}

data class CaptureLaunchRequest(
    val nonce: Int,
    val mode: CaptureStartMode = CaptureStartMode.CAMERA,
    val sharedImageUri: Uri? = null,
    val sharedImageSourceLabel: String = "Gallery Photo",
    val initialTranscript: String? = null,
    val targetDateIso: String? = null,
)
