package com.snapmacro.ui.capture

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.util.ImageCompressor
import com.snapmacro.util.VoiceRecognizerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

@Composable
fun CaptureScreen(
    viewModel: CaptureViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToMfpAuth: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasCameraPermission = result[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        hasAudioPermission = result[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        val missing = buildList {
            if (!hasCameraPermission) add(Manifest.permission.CAMERA)
            if (!hasAudioPermission) add(Manifest.permission.RECORD_AUDIO)
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    val voiceController = remember(context) {
        VoiceRecognizerController(
            context = context,
            initialLocaleTag = uiState.preferredSpeechLocale,
        )
    }
    val voiceState by voiceController.state.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.preferredSpeechLocale) {
        voiceController.setLocaleTag(uiState.preferredSpeechLocale)
    }

    DisposableEffect(voiceController) {
        onDispose {
            voiceController.destroy()
        }
    }

    var showEditNoteDialog by remember { mutableStateOf(false) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var isTakingPicture by remember { mutableStateOf(false) }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose {
            cameraExecutor.shutdown()
        }
    }

    LaunchedEffect(uiState.phase) {
        if (uiState.phase is CapturePhase.LoggedSuccess) {
            onNavigateBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (hasCameraPermission) {
            CameraPreviewView(
                modifier = Modifier.fillMaxSize(),
                onImageCaptureReady = { imageCapture = it },
                onError = { viewModel.reportCameraError(it) },
                lifecycleOwner = lifecycleOwner,
            )
        } else {
            PermissionPlaceholder(
                onRequestPermissions = {
                    permissionLauncher.launch(
                        arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                    )
                },
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // Top gradient + back button + model pill
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)
                    )
                )
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        voiceController.stopListening()
                        onNavigateBack()
                    },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f)),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                ) {
                    val statusParts = buildList {
                        add("${uiState.activeProvider.shortName} • ${uiState.activeModel}")
                        uiState.selectedMealSlot?.let { add(it.displayName) }
                        if (uiState.autoLogEnabled) add("Auto-Log")
                    }
                    Text(
                        text = statusParts.joinToString(" • "),
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Bottom gradient with meal selector, live partial transcription & shutter + mic controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                    )
                )
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MealSlotSelectorBar(
                selectedSlot = uiState.selectedMealSlot,
                enabled = uiState.phase is CapturePhase.Ready,
                onSelect = viewModel::selectMealSlot,
            )

            LiveTranscriptOverlay(
                transcript = voiceState.combinedTranscript,
                isListening = voiceState.isListening,
                localeTag = voiceState.activeLocaleTag,
                speechError = voiceState.errorMessage,
                onSwitchLocale = {
                    val next = if (voiceState.activeLocaleTag.startsWith("pt", ignoreCase = true)) {
                        VoiceRecognizerController.FALLBACK_LOCALE
                    } else {
                        VoiceRecognizerController.PT_BR_LOCALE
                    }
                    voiceController.setLocaleTag(next)
                },
                onEditClick = { showEditNoteDialog = true },
                onClearClick = { voiceController.clearTranscript() },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Mic button: tap to toggle OR press-and-hold to dictate
                MicControlButton(
                    isListening = voiceState.isListening,
                    enabled = hasAudioPermission && uiState.phase is CapturePhase.Ready,
                    onStart = {
                        if (hasAudioPermission) {
                            voiceController.startListening()
                        } else {
                            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                        }
                    },
                    onStop = { voiceController.stopListening() },
                    onPermissionNeeded = {
                        permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                    },
                )

                // Primary Shutter Button
                CaptureShutterButton(
                    enabled = hasCameraPermission &&
                        !isTakingPicture &&
                        uiState.phase is CapturePhase.Ready &&
                        imageCapture != null,
                    onCapture = {
                        val capture = imageCapture ?: return@CaptureShutterButton
                        val finalTranscript = voiceController.stopListening()
                        isTakingPicture = true
                        capture.takePicture(
                            cameraExecutor,
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onCaptureSuccess(image: ImageProxy) {
                                    coroutineScope.launch {
                                        val compressedResult = runCatching {
                                            withContext(Dispatchers.Default) {
                                                ImageCompressor.compressImageProxy(image)
                                            }
                                        }
                                        isTakingPicture = false
                                        compressedResult
                                            .onSuccess { jpegBytes ->
                                                viewModel.analyzeCapturedMeal(jpegBytes, finalTranscript)
                                            }
                                            .onFailure { ex ->
                                                viewModel.reportCameraError(
                                                    ex.message ?: "Failed to process captured image."
                                                )
                                            }
                                    }
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    isTakingPicture = false
                                    viewModel.reportCameraError(
                                        exception.message ?: "Camera capture failed."
                                    )
                                }
                            },
                        )
                    },
                )

                // Edit text note manually shortcut
                IconButton(
                    onClick = { showEditNoteDialog = true },
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Type or edit meal description",
                        tint = Color.White,
                    )
                }
            }
        }

        // Analyzing / Auto-logging overlay
        when (val phase = uiState.phase) {
            is CapturePhase.Analyzing -> {
                BusyOverlay(
                    title = "Analyzing meal...",
                    subtitle = "Sending photo & description to ${phase.providerName} (${phase.modelName})",
                )
            }
            is CapturePhase.LoggingAuto -> {
                BusyOverlay(
                    title = "Logging to MyFitnessPal...",
                    subtitle = phase.mealName,
                )
            }
            is CapturePhase.Review -> {
                MacroReviewSheet(
                    review = phase,
                    onUpdateField = viewModel::updateReviewField,
                    onSubmit = viewModel::confirmAndLogReview,
                    onDismiss = viewModel::dismissToReady,
                )
            }
            is CapturePhase.SessionExpiredPrompt -> {
                AlertDialog(
                    onDismissRequest = onNavigateBack,
                    title = { Text("MyFitnessPal Session Expired") },
                    text = {
                        Text(
                            "'${phase.mealName}' was saved to your local retry queue. " +
                                "Sign in to MyFitnessPal to sync it now.\n\n(${phase.reason})"
                        )
                    },
                    confirmButton = {
                        Button(onClick = onNavigateToMfpAuth) {
                            Text("Refresh MFP Login")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = onNavigateBack) {
                            Text("Later")
                        }
                    },
                )
            }
            is CapturePhase.QueuedNotice -> {
                AlertDialog(
                    onDismissRequest = onNavigateBack,
                    title = { Text("Saved to Retry Queue") },
                    text = {
                        Text(
                            "'${phase.mealName}' was saved locally and can be retried from Home.\n\n${phase.reason}"
                        )
                    },
                    confirmButton = {
                        Button(onClick = onNavigateBack) {
                            Text("Back to Home")
                        }
                    },
                )
            }
            is CapturePhase.Error -> {
                AlertDialog(
                    onDismissRequest = viewModel::dismissToReady,
                    title = { Text("Could Not Analyze Meal") },
                    text = { Text(phase.message) },
                    confirmButton = {
                        if (phase.missingApiKey) {
                            Button(onClick = onNavigateToSettings) {
                                Text("Open Settings")
                            }
                        } else {
                            Button(onClick = viewModel::dismissToReady) {
                                Text("Try Again")
                            }
                        }
                    },
                    dismissButton = {
                        if (phase.missingApiKey) {
                            TextButton(onClick = viewModel::dismissToReady) {
                                Text("Cancel")
                            }
                        }
                    },
                )
            }
            CapturePhase.Ready,
            is CapturePhase.LoggedSuccess -> Unit
        }
    }

    if (showEditNoteDialog) {
        var draft by remember(voiceState.combinedTranscript) {
            mutableStateOf(voiceState.combinedTranscript)
        }
        AlertDialog(
            onDismissRequest = { showEditNoteDialog = false },
            title = { Text("Meal Description") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("e.g. dois ovos cozidos, 1 colher de Nutella") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        voiceController.updateTranscriptManually(draft)
                        showEditNoteDialog = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditNoteDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun CameraPreviewView(
    modifier: Modifier = Modifier,
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    onImageCaptureReady: (ImageCapture) -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        var provider: ProcessCameraProvider? = null

        val listener = Runnable {
            runCatching {
                val cameraProvider = cameraProviderFuture.get()
                provider = cameraProvider
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    capture,
                )
                onImageCaptureReady(capture)
            }.onFailure { ex ->
                onError(ex.message ?: "Unable to start camera preview.")
            }
        }

        cameraProviderFuture.addListener(listener, mainExecutor)

        onDispose {
            runCatching { provider?.unbindAll() }
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier,
    )
}

@Composable
private fun MealSlotSelectorBar(
    selectedSlot: MealSlot?,
    enabled: Boolean,
    onSelect: (MealSlot?) -> Unit,
) {
    val options: List<MealSlot?> = listOf(null) + MealSlot.entries
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { slot ->
            val isSelected = selectedSlot == slot
            val label = slot?.displayName ?: "Auto Meal"
            Surface(
                shape = CircleShape,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    Color.Black.copy(alpha = 0.55f)
                },
                modifier = Modifier
                    .clip(CircleShape)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.White.copy(alpha = 0.28f)
                        },
                        shape = CircleShape,
                    )
                    .clickable(enabled = enabled) { onSelect(slot) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveTranscriptOverlay(
    transcript: String,
    isListening: Boolean,
    localeTag: String,
    speechError: String?,
    onSwitchLocale: () -> Unit,
    onEditClick: () -> Unit,
    onClearClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.Black.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when {
                        isListening -> "Listening..."
                        transcript.isNotBlank() -> "Voice Note"
                        else -> "Tap or hold mic to describe meal"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isListening) Color(0xFF34D399) else Color.White.copy(alpha = 0.78f),
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onSwitchLocale),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = "Switch language",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = localeTag,
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }

                    if (transcript.isNotBlank()) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = "Clear note",
                            tint = Color.White.copy(alpha = 0.75f),
                            modifier = Modifier
                                .size(18.dp)
                                .clickable(onClick = onClearClick),
                        )
                    }
                }
            }

            if (transcript.isNotBlank()) {
                Text(
                    text = transcript,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onEditClick),
                )
            }

            if (!speechError.isNullOrBlank()) {
                Text(
                    text = speechError,
                    color = Color(0xFFFCA5A5),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun MicControlButton(
    isListening: Boolean,
    enabled: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPermissionNeeded: () -> Unit,
) {
    val pulseTransition = rememberInfiniteTransition(label = "micPulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isListening) 1.14f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(650),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "micScale",
    )

    Box(
        modifier = Modifier
            .size(58.dp)
            .scale(pulseScale)
            .clip(CircleShape)
            .background(
                if (isListening) Color(0xFF10B981) else Color.White.copy(alpha = 0.2f)
            )
            .pointerInput(isListening, enabled) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    if (!enabled) {
                        waitForUpOrCancellation()
                        onPermissionNeeded()
                        return@awaitEachGesture
                    }
                    val pressedAt = System.currentTimeMillis()
                    val wasListening = isListening
                    if (!wasListening) {
                        onStart()
                    }
                    val up = waitForUpOrCancellation()
                    val heldMs = System.currentTimeMillis() - pressedAt
                    if (up != null) {
                        if (wasListening) {
                            onStop()
                        } else if (heldMs > 350L) {
                            // Press-and-hold released: stop dictation automatically
                            onStop()
                        }
                    } else if (!wasListening) {
                        onStop()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isListening) Icons.Rounded.Mic else Icons.Rounded.MicOff,
            contentDescription = if (isListening) "Stop voice input" else "Start voice input",
            tint = Color.White,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
private fun CaptureShutterButton(
    enabled: Boolean,
    onCapture: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(78.dp)
            .clip(CircleShape)
            .border(4.dp, Color.White, CircleShape)
            .padding(6.dp)
            .clip(CircleShape)
            .background(if (enabled) Color.White else Color.Gray)
            .clickable(enabled = enabled, onClick = onCapture),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.CameraAlt,
            contentDescription = "Snap meal photo",
            tint = Color(0xFF0F172A),
            modifier = Modifier.size(30.dp),
        )
    }
}

@Composable
private fun PermissionPlaceholder(
    onRequestPermissions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Camera & Microphone Access",
            style = MaterialTheme.typography.titleLarge,
            color = Color.White,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "BiteLog needs camera permission to photograph your meal and microphone permission for voice descriptions.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.8f),
        )
        Button(onClick = onRequestPermissions) {
            Text("Grant Permissions")
        }
    }
}

@Composable
private fun BusyOverlay(
    title: String,
    subtitle: String,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.padding(horizontal = 32.dp),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator()
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
