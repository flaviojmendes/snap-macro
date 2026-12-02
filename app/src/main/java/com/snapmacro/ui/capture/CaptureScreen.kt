package com.snapmacro.ui.capture

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.ui.navigation.CaptureLaunchRequest
import com.snapmacro.ui.navigation.CaptureStartMode
import com.snapmacro.util.ImageCompressor
import com.snapmacro.util.VoiceRecognizerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

@Composable
fun CaptureScreen(
    viewModel: CaptureViewModel,
    launchRequest: CaptureLaunchRequest? = null,
    onConsumeLaunchRequest: (Int) -> Unit = {},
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

    val voiceController = remember(context) {
        VoiceRecognizerController(
            context = context,
            initialLocaleTag = uiState.preferredSpeechLocale,
        )
    }
    val voiceState by voiceController.state.collectAsStateWithLifecycle()

    fun importPhotoUri(uri: Uri, sourceLabel: String) {
        viewModel.beginLoadingPhoto()
        coroutineScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    ImageCompressor.compressUri(context, uri)
                }
            }
            result
                .onSuccess { bytes -> viewModel.setImportedPhoto(bytes, sourceLabel) }
                .onFailure { ex ->
                    viewModel.reportPhotoImportError(
                        ex.message ?: "Unable to load selected photo."
                    )
                }
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { selectedUri ->
        if (selectedUri != null) {
            importPhotoUri(selectedUri, "Gallery Photo")
        }
    }

    fun openGalleryPicker() {
        galleryPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    // Apply incoming launch request (shared photo/text, gallery import, barcode, or voice/text shortcut)
    LaunchedEffect(launchRequest?.nonce) {
        val req = launchRequest ?: return@LaunchedEffect
        onConsumeLaunchRequest(req.nonce)
        viewModel.setTargetDateIso(req.targetDateIso)
        req.initialTranscript?.let { initialText ->
            voiceController.updateTranscriptManually(initialText)
        }
        when {
            req.sharedImageUri != null -> {
                importPhotoUri(req.sharedImageUri, req.sharedImageSourceLabel)
            }
            req.mode == CaptureStartMode.BARCODE -> {
                viewModel.setInputMode(CaptureInputMode.BARCODE)
            }
            req.mode == CaptureStartMode.VOICE_TEXT -> {
                viewModel.setInputMode(CaptureInputMode.VOICE_TEXT)
            }
            else -> {
                viewModel.clearImportedPhoto(CaptureInputMode.CAMERA)
            }
        }
    }

    // Only auto-request camera permission when actually entering Camera or Barcode mode
    LaunchedEffect(uiState.inputMode, launchRequest?.nonce) {
        val pendingNonCamera = launchRequest != null &&
            launchRequest.mode != CaptureStartMode.CAMERA &&
            launchRequest.mode != CaptureStartMode.BARCODE
        if (!pendingNonCamera && uiState.inputMode == CaptureInputMode.CAMERA) {
            val missing = buildList {
                if (!hasCameraPermission) add(Manifest.permission.CAMERA)
                if (!hasAudioPermission) add(Manifest.permission.RECORD_AUDIO)
            }
            if (missing.isNotEmpty()) {
                permissionLauncher.launch(missing.toTypedArray())
            }
        } else if (!pendingNonCamera && uiState.inputMode == CaptureInputMode.BARCODE) {
            if (!hasCameraPermission) {
                permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
            }
        }
    }

    LaunchedEffect(uiState.preferredSpeechLocale) {
        voiceController.setLocaleTag(uiState.preferredSpeechLocale)
    }

    DisposableEffect(voiceController) {
        onDispose {
            voiceController.destroy()
        }
    }

    var showEditNoteDialog by remember { mutableStateOf(false) }
    var showManualBarcodeDialog by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var isTakingPicture by remember { mutableStateOf(false) }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    LaunchedEffect(uiState.inputMode) {
        if (uiState.inputMode != CaptureInputMode.BARCODE) {
            torchEnabled = false
        }
    }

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

    val switchLocale = {
        val next = if (voiceState.activeLocaleTag.startsWith("pt", ignoreCase = true)) {
            VoiceRecognizerController.FALLBACK_LOCALE
        } else {
            VoiceRecognizerController.PT_BR_LOCALE
        }
        voiceController.setLocaleTag(next)
    }

    val bgColor = if (uiState.inputMode == CaptureInputMode.VOICE_TEXT) {
        Color(0xFF17191A)
    } else {
        Color.Black
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        when (uiState.inputMode) {
            CaptureInputMode.CAMERA -> {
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
                        onPickFromGallery = ::openGalleryPicker,
                        onUseVoiceText = { viewModel.setInputMode(CaptureInputMode.VOICE_TEXT) },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }

            CaptureInputMode.IMPORTED_PHOTO -> {
                val photo = uiState.importedPhoto
                if (photo != null) {
                    ImportedPhotoBackdrop(
                        photo = photo,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            CaptureInputMode.BARCODE -> {
                if (hasCameraPermission) {
                    BarcodeScannerView(
                        lifecycleOwner = lifecycleOwner,
                        scanningEnabled = uiState.phase is CapturePhase.Ready && !showManualBarcodeDialog,
                        torchEnabled = torchEnabled,
                        onBarcodeDetected = { code -> viewModel.lookupBarcode(code) },
                        onError = { viewModel.reportCameraError(it) },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    PermissionPlaceholder(
                        onRequestPermissions = {
                            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                        },
                        onPickFromGallery = ::openGalleryPicker,
                        onUseVoiceText = { viewModel.setInputMode(CaptureInputMode.VOICE_TEXT) },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }

            CaptureInputMode.VOICE_TEXT -> {
                VoiceTextCaptureBody(
                    selectedMealSlot = uiState.selectedMealSlot,
                    enabled = uiState.phase is CapturePhase.Ready,
                    voiceState = voiceState,
                    hasAudioPermission = hasAudioPermission,
                    onSelectMealSlot = viewModel::selectMealSlot,
                    onTextChanged = { newText ->
                        if (voiceState.isListening) {
                            voiceController.stopListening()
                        }
                        voiceController.updateTranscriptManually(newText)
                    },
                    onSwitchLocale = switchLocale,
                    onClearText = { voiceController.clearTranscript() },
                    onStartMic = {
                        if (hasAudioPermission) {
                            voiceController.startListening()
                        } else {
                            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                        }
                    },
                    onStopMic = { voiceController.stopListening() },
                    onAudioPermissionNeeded = {
                        permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                    },
                    onAttachGalleryPhoto = ::openGalleryPicker,
                    onAnalyzeTextOnly = {
                        val finalText = voiceController.stopListening()
                        viewModel.analyzeMeal(jpegBytes = null, voiceTranscript = finalText)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        val targetDateTag = remember(uiState.targetDateIso) {
            val today = java.time.LocalDate.now()
            val target = runCatching { java.time.LocalDate.parse(uiState.targetDateIso) }.getOrNull()
            when {
                target == null || target == today -> null
                target == today.minusDays(1) -> "Yesterday"
                else -> target.format(
                    java.time.format.DateTimeFormatter.ofPattern("EEE d", java.util.Locale.getDefault())
                )
            }
        }

        // Top bar with Back button, Photo / Barcode / Voice-Text mode switcher, and active AI badge
        CaptureTopBar(
            inputMode = uiState.inputMode,
            hasImportedPhoto = uiState.importedPhoto != null,
            providerLabel = if (uiState.inputMode == CaptureInputMode.BARCODE) {
                buildList {
                    targetDateTag?.let { add("Logging to $it") }
                    add("Barcode • Open Food Facts (Free)")
                    uiState.selectedMealSlot?.let { add(it.displayName) }
                }.joinToString(" • ")
            } else {
                buildList {
                    targetDateTag?.let { add("Logging to $it") }
                    add("${uiState.activeProvider.shortName} • ${uiState.activeModel}")
                    uiState.selectedMealSlot?.let { add(it.displayName) }
                    if (uiState.autoLogEnabled) add("Auto-Log")
                }.joinToString(" • ")
            },
            onBack = {
                voiceController.stopListening()
                onNavigateBack()
            },
            onSelectPhotoMode = { viewModel.setInputMode(CaptureInputMode.CAMERA) },
            onSelectBarcodeMode = {
                voiceController.stopListening()
                viewModel.setInputMode(CaptureInputMode.BARCODE)
            },
            onSelectVoiceTextMode = { viewModel.setInputMode(CaptureInputMode.VOICE_TEXT) },
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // Bottom controls for Barcode mode
        if (uiState.inputMode == CaptureInputMode.BARCODE) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MealSlotSelectorBar(
                    selectedSlot = uiState.selectedMealSlot,
                    enabled = uiState.phase is CapturePhase.Ready,
                    onSelect = viewModel::selectMealSlot,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = { torchEnabled = !torchEnabled },
                        enabled = hasCameraPermission && uiState.phase is CapturePhase.Ready,
                        shape = CircleShape,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (torchEnabled) Color(0xFFE93A3C) else Color.White,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (torchEnabled) "Flash On" else "Flash")
                    }

                    Button(
                        onClick = { showManualBarcodeDialog = true },
                        enabled = uiState.phase is CapturePhase.Ready,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White.copy(alpha = 0.2f),
                            contentColor = Color.White,
                        ),
                        modifier = Modifier.weight(1.3f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Keyboard,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Type Barcode")
                    }
                }
            }
        }

        // Bottom controls for Camera & Imported Photo modes
        if (uiState.inputMode == CaptureInputMode.CAMERA || uiState.inputMode == CaptureInputMode.IMPORTED_PHOTO) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (uiState.inputMode == CaptureInputMode.IMPORTED_PHOTO && uiState.importedPhoto != null) {
                    ImportedPhotoActionBar(
                        sourceLabel = uiState.importedPhoto!!.sourceLabel,
                        onChangePhoto = ::openGalleryPicker,
                        onUseCamera = { viewModel.clearImportedPhoto(CaptureInputMode.CAMERA) },
                    )
                }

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
                    showTextOnlySubmit = uiState.inputMode == CaptureInputMode.CAMERA &&
                        voiceState.combinedTranscript.isNotBlank() &&
                        uiState.phase is CapturePhase.Ready,
                    placeholderHint = if (uiState.inputMode == CaptureInputMode.IMPORTED_PHOTO) {
                        "Optional: speak or tap to add portions/ingredients"
                    } else {
                        "Tap or hold mic to describe meal"
                    },
                    onSwitchLocale = switchLocale,
                    onEditClick = { showEditNoteDialog = true },
                    onClearClick = { voiceController.clearTranscript() },
                    onAnalyzeTextOnly = {
                        val finalTranscript = voiceController.stopListening()
                        viewModel.analyzeMeal(jpegBytes = null, voiceTranscript = finalTranscript)
                    },
                )

                if (uiState.inputMode == CaptureInputMode.IMPORTED_PHOTO) {
                    val imported = uiState.importedPhoto
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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

                        Button(
                            onClick = {
                                val bytes = imported?.jpegBytes ?: return@Button
                                val finalTranscript = voiceController.stopListening()
                                viewModel.analyzeMeal(jpegBytes = bytes, voiceTranscript = finalTranscript)
                            },
                            enabled = imported != null && uiState.phase is CapturePhase.Ready,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFE93A3C),
                                contentColor = Color.White,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(58.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Analyze Photo",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        IconButton(
                            onClick = { showEditNoteDialog = true },
                            modifier = Modifier
                                .size(54.dp)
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
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
                                                        viewModel.analyzeMeal(jpegBytes, finalTranscript)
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

                        // Pick existing meal photo from Gallery
                        IconButton(
                            onClick = ::openGalleryPicker,
                            enabled = uiState.phase is CapturePhase.Ready,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.18f)),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = "Pick meal photo from gallery",
                                tint = Color.White,
                            )
                        }
                    }
                }
            }
        }

        if (uiState.isLoadingPhoto) {
            BusyOverlay(
                title = "Loading photo...",
                subtitle = "Preparing image for nutrition analysis",
            )
        }

        // Analyzing / Auto-logging / Review / Error overlays
        when (val phase = uiState.phase) {
            is CapturePhase.Analyzing -> {
                val subtitle = when {
                    phase.hasImage && phase.hasDescription ->
                        "Sending photo & description to ${phase.providerName} (${phase.modelName})"
                    phase.hasImage ->
                        "Sending photo to ${phase.providerName} (${phase.modelName})"
                    else ->
                        "Estimating macros from description with ${phase.providerName} (${phase.modelName})"
                }
                BusyOverlay(
                    title = "Analyzing meal...",
                    subtitle = subtitle,
                )
            }
            is CapturePhase.LookingUpBarcode -> {
                BusyOverlay(
                    title = "Looking up product...",
                    subtitle = "Checking Open Food Facts for barcode ${phase.barcode}",
                )
            }
            is CapturePhase.BarcodeNotFound -> {
                AlertDialog(
                    onDismissRequest = viewModel::dismissToReady,
                    title = { Text("Product Not Found") },
                    text = {
                        Text(
                            "Barcode ${phase.barcode} wasn't found in Open Food Facts. " +
                                "You can snap a photo of the Nutrition Facts label instead!"
                        )
                    },
                    confirmButton = {
                        Button(onClick = viewModel::switchToCameraFromNotFound) {
                            Text("Snap Label Photo")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = viewModel::dismissToReady) {
                            Text("Scan Again")
                        }
                    },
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
                    onUpdateBarcodeServing = viewModel::updateBarcodeServing,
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

    if (showManualBarcodeDialog) {
        var barcodeDraft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showManualBarcodeDialog = false },
            title = { Text("Enter Barcode") },
            text = {
                OutlinedTextField(
                    value = barcodeDraft,
                    onValueChange = { barcodeDraft = it },
                    label = { Text("EAN / UPC digits") },
                    placeholder = { Text("e.g. 3017624010701") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = barcodeDraft.trim().length >= 4,
                    onClick = {
                        showManualBarcodeDialog = false
                        viewModel.lookupBarcode(barcodeDraft)
                    },
                ) {
                    Text("Look Up")
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualBarcodeDialog = false }) {
                    Text("Cancel")
                }
            },
        )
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
private fun CaptureTopBar(
    inputMode: CaptureInputMode,
    hasImportedPhoto: Boolean,
    providerLabel: String,
    onBack: () -> Unit,
    onSelectPhotoMode: () -> Unit,
    onSelectBarcodeMode: () -> Unit,
    onSelectVoiceTextMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPhotoMode = inputMode == CaptureInputMode.CAMERA || inputMode == CaptureInputMode.IMPORTED_PHOTO
    val isBarcodeMode = inputMode == CaptureInputMode.BARCODE
    val isVoiceText = inputMode == CaptureInputMode.VOICE_TEXT
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                )
            )
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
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

            // Segmented 3-way mode toggle: Photo | Barcode | Voice
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.58f),
                modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape),
            ) {
                Row(
                    modifier = Modifier.padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ModeSegmentTab(
                        label = if (hasImportedPhoto && isPhotoMode) "Photo" else "Camera",
                        selected = isPhotoMode,
                        onClick = onSelectPhotoMode,
                    )
                    ModeSegmentTab(
                        label = "Barcode",
                        selected = isBarcodeMode,
                        onClick = onSelectBarcodeMode,
                    )
                    ModeSegmentTab(
                        label = "Voice",
                        selected = isVoiceText,
                        onClick = onSelectVoiceTextMode,
                    )
                }
            }

            Spacer(modifier = Modifier.size(40.dp))
        }

        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.52f),
        ) {
            Text(
                text = providerLabel,
                color = Color.White.copy(alpha = 0.92f),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun ModeSegmentTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White.copy(alpha = 0.85f),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun ImportedPhotoBackdrop(
    photo: ImportedPhoto,
    modifier: Modifier = Modifier,
) {
    val bitmap = remember(photo.id) {
        ImageCompressor.decodePreviewBitmap(photo.jpegBytes)
    }
    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = photo.sourceLabel,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = "Photo ready for analysis",
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun ImportedPhotoActionBar(
    sourceLabel: String,
    onChangePhoto: () -> Unit,
    onUseCamera: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = Color(0xFFE93A3C).copy(alpha = 0.24f),
            modifier = Modifier.border(1.5.dp, Color(0xFFE93A3C), CircleShape),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = Color(0xFFE93A3C),
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = sourceLabel,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.6f),
                modifier = Modifier
                    .clip(CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                    .clickable(onClick = onChangePhoto),
            ) {
                Text(
                    text = "Change",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.6f),
                modifier = Modifier
                    .clip(CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                    .clickable(onClick = onUseCamera),
            ) {
                Text(
                    text = "Camera",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun VoiceTextCaptureBody(
    selectedMealSlot: MealSlot?,
    enabled: Boolean,
    voiceState: com.snapmacro.util.VoiceRecognizerState,
    hasAudioPermission: Boolean,
    onSelectMealSlot: (MealSlot?) -> Unit,
    onTextChanged: (String) -> Unit,
    onSwitchLocale: () -> Unit,
    onClearText: () -> Unit,
    onStartMic: () -> Unit,
    onStopMic: () -> Unit,
    onAudioPermissionNeeded: () -> Unit,
    onAttachGalleryPhoto: () -> Unit,
    onAnalyzeTextOnly: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fieldValue = if (voiceState.isListening) {
        voiceState.combinedTranscript
    } else {
        voiceState.confirmedText
    }

    Column(
        modifier = modifier
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(top = 96.dp, start = 18.dp, end = 18.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Log by Voice or Text",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Text(
                    text = "Describe what you ate — no photo needed. Include portions or brands for best accuracy.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }

            MealSlotSelectorBar(
                selectedSlot = selectedMealSlot,
                enabled = enabled,
                onSelect = onSelectMealSlot,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (voiceState.isListening) "Listening..." else "Meal description",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (voiceState.isListening) Color(0xFFE93A3C) else Color.White.copy(alpha = 0.85f),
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
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = "Switch language",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = voiceState.activeLocaleTag,
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }

                    if (fieldValue.isNotBlank()) {
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onClearText),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = "Clear text",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "Clear",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = fieldValue,
                onValueChange = onTextChanged,
                enabled = enabled,
                minLines = 4,
                maxLines = 8,
                placeholder = {
                    Text(
                        text = "e.g. 1 scoop whey protein, 200ml milk, 1 banana\nor: 200g frango grelhado, 150g arroz, salada com azeite",
                        color = Color.White.copy(alpha = 0.45f),
                    )
                },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = Color.White.copy(alpha = 0.08f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.06f),
                    focusedBorderColor = Color(0xFFE93A3C),
                    unfocusedBorderColor = Color(0xFFD3DADA).copy(alpha = 0.35f),
                    cursorColor = Color(0xFFE93A3C),
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            if (!voiceState.errorMessage.isNullOrBlank()) {
                Text(
                    text = voiceState.errorMessage,
                    color = Color(0xFFFCA5A5),
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            OutlinedButton(
                onClick = onAttachGalleryPhoto,
                enabled = enabled,
                shape = CircleShape,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White.copy(alpha = 0.9f)),
                modifier = Modifier.align(Alignment.Start),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Attach Photo from Gallery")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MicControlButton(
                isListening = voiceState.isListening,
                enabled = hasAudioPermission && enabled,
                onStart = onStartMic,
                onStop = onStopMic,
                onPermissionNeeded = onAudioPermissionNeeded,
            )

            Button(
                onClick = onAnalyzeTextOnly,
                enabled = fieldValue.isNotBlank() && enabled,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFE93A3C),
                    contentColor = Color.White,
                    disabledContainerColor = Color.White.copy(alpha = 0.16f),
                    disabledContentColor = Color.White.copy(alpha = 0.45f),
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Analyze Meal",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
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
    showTextOnlySubmit: Boolean,
    placeholderHint: String,
    onSwitchLocale: () -> Unit,
    onEditClick: () -> Unit,
    onClearClick: () -> Unit,
    onAnalyzeTextOnly: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.Black.copy(alpha = 0.65f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onEditClick),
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
                        transcript.isNotBlank() -> "Meal Note (tap to edit)"
                        else -> placeholderHint
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isListening) Color(0xFFE93A3C) else Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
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
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (showTextOnlySubmit) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFFE93A3C).copy(alpha = 0.24f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .border(1.5.dp, Color(0xFFE93A3C), CircleShape)
                        .clickable(onClick = onAnalyzeTextOnly),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = Color(0xFFE93A3C),
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "Analyze without photo",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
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
                if (isListening) Color(0xFFE93A3C) else Color.White.copy(alpha = 0.2f)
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
            tint = Color(0xFF17191A),
            modifier = Modifier.size(30.dp),
        )
    }
}

@Composable
private fun PermissionPlaceholder(
    onRequestPermissions: () -> Unit,
    onPickFromGallery: () -> Unit,
    onUseVoiceText: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Camera Access Needed",
            style = MaterialTheme.typography.titleLarge,
            color = Color.White,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "Grant camera access to snap meals directly, or pick a photo from your gallery / log by voice or text instead.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.8f),
        )
        Button(onClick = onRequestPermissions) {
            Text("Grant Camera Permission")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onPickFromGallery,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            ) {
                Text("Gallery")
            }
            OutlinedButton(
                onClick = onUseVoiceText,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            ) {
                Text("Voice / Text")
            }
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
