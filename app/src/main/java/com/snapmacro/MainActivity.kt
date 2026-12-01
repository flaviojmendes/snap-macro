package com.snapmacro

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import com.snapmacro.ui.navigation.CaptureLaunchRequest
import com.snapmacro.ui.navigation.CaptureStartMode
import com.snapmacro.ui.navigation.SnapMacroNavHost
import com.snapmacro.ui.theme.SnapMacroTheme

class MainActivity : ComponentActivity() {

    private var launchCounter by mutableIntStateOf(0)
    private var pendingCaptureLaunch by mutableStateOf<CaptureLaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            extractLaunchRequest(intent)?.let { pendingCaptureLaunch = it }
        }

        val app = application as SnapMacroApp
        setContent {
            SnapMacroTheme {
                SnapMacroNavHost(
                    app = app,
                    pendingCaptureLaunch = pendingCaptureLaunch,
                    onConsumeCaptureLaunch = { consumedNonce ->
                        if (pendingCaptureLaunch?.nonce == consumedNonce) {
                            pendingCaptureLaunch = null
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractLaunchRequest(intent)?.let { pendingCaptureLaunch = it }
    }

    private fun extractLaunchRequest(intent: Intent?): CaptureLaunchRequest? {
        if (intent == null) return null
        return when (intent.action) {
            ACTION_QUICK_CAPTURE -> {
                launchCounter++
                CaptureLaunchRequest(
                    nonce = launchCounter,
                    mode = CaptureStartMode.CAMERA,
                )
            }
            Intent.ACTION_SEND -> {
                val type = intent.type.orEmpty()
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotEmpty() }
                val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri

                when {
                    streamUri != null && (type.startsWith("image/") || type.isBlank()) -> {
                        launchCounter++
                        CaptureLaunchRequest(
                            nonce = launchCounter,
                            mode = CaptureStartMode.IMPORTED_PHOTO,
                            sharedImageUri = streamUri,
                            sharedImageSourceLabel = "Shared Photo",
                            initialTranscript = sharedText,
                        )
                    }
                    sharedText != null -> {
                        launchCounter++
                        CaptureLaunchRequest(
                            nonce = launchCounter,
                            mode = CaptureStartMode.VOICE_TEXT,
                            initialTranscript = sharedText,
                        )
                    }
                    else -> null
                }
            }
            else -> null
        }
    }

    companion object {
        const val ACTION_QUICK_CAPTURE = "com.snapmacro.ACTION_QUICK_CAPTURE"
    }
}
