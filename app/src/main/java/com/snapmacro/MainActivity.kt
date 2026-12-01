package com.snapmacro

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.snapmacro.ui.navigation.SnapMacroNavHost
import com.snapmacro.ui.theme.SnapMacroTheme

class MainActivity : ComponentActivity() {

    private var startInQuickCapture by mutableStateOf(false)
    private var quickCaptureNonce by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null && intent?.action == ACTION_QUICK_CAPTURE) {
            startInQuickCapture = true
        }

        val app = application as SnapMacroApp
        setContent {
            SnapMacroTheme {
                SnapMacroNavHost(
                    app = app,
                    startInQuickCapture = startInQuickCapture,
                    quickCaptureNonce = quickCaptureNonce,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_QUICK_CAPTURE) {
            quickCaptureNonce++
        }
    }

    companion object {
        const val ACTION_QUICK_CAPTURE = "com.snapmacro.ACTION_QUICK_CAPTURE"
    }
}
