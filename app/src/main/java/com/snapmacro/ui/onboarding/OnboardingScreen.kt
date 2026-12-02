package com.snapmacro.ui.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapmacro.data.remote.OnDeviceAvailability
import com.snapmacro.data.remote.OnDeviceDownloadState
import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.MfpConnectionState
import com.snapmacro.ui.components.BiteLogWordmark
import com.snapmacro.ui.components.BrutalCard
import com.snapmacro.ui.components.OnDeviceNanoStatusPanel
import com.snapmacro.ui.theme.BrutalCanvas
import com.snapmacro.ui.theme.BrutalInk
import com.snapmacro.ui.theme.BrutalRed
import com.snapmacro.ui.theme.EmeraldSecondary
import com.snapmacro.ui.theme.TealPrimary

@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel,
    onNavigateToMfpAuth: () -> Unit,
    onFinishedToHome: () -> Unit,
    onFinishedToCapture: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val activeProvider = state.settings.aiProvider
    var apiKeyDraft by remember(activeProvider, state.settings.activeApiKey) {
        mutableStateOf(state.settings.activeApiKey)
    }
    var modelDraft by remember(activeProvider, state.settings.activeModel) {
        mutableStateOf(state.settings.activeModel)
    }
    var baseUrlDraft by remember(state.settings.customBaseUrl) {
        mutableStateOf(state.settings.customBaseUrl)
    }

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

    Scaffold(
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.currentStep > 0) {
                        IconButton(onClick = viewModel::previousStep) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Previous step",
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.size(48.dp))
                    }

                    Text(
                        text = "Step ${state.currentStep + 1} of ${OnboardingUiState.TOTAL_STEPS}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    TextButton(
                        onClick = {
                            viewModel.saveAiDraft(activeProvider, apiKeyDraft, modelDraft, baseUrlDraft)
                            viewModel.completeOnboarding()
                            onFinishedToHome()
                        },
                    ) {
                        Text("Skip")
                    }
                }

                LinearProgressIndicator(
                    progress = { (state.currentStep + 1f) / OnboardingUiState.TOTAL_STEPS.toFloat() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                )
            }
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (state.currentStep) {
                        0 -> {
                            Button(
                                onClick = viewModel::nextStep,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Text("Get Started", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        1 -> {
                            Button(
                                onClick = {
                                    viewModel.saveAiDraft(activeProvider, apiKeyDraft, modelDraft, baseUrlDraft)
                                    viewModel.nextStep()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Text(
                                    text = when {
                                        !activeProvider.requiresApiKey -> "Continue with On-Device AI"
                                        apiKeyDraft.isBlank() -> "Continue Without Key"
                                        else -> "Save & Continue"
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        2 -> {
                            Button(
                                onClick = viewModel::nextStep,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Text(
                                    text = if (state.sessionStatus.state == MfpConnectionState.CONNECTED) {
                                        "Continue"
                                    } else {
                                        "Skip for Now"
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        else -> {
                            OutlinedButton(
                                onClick = {
                                    viewModel.completeOnboarding()
                                    onFinishedToHome()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Text("Dashboard")
                            }
                            Button(
                                onClick = {
                                    viewModel.completeOnboarding()
                                    onFinishedToCapture()
                                },
                                modifier = Modifier
                                    .weight(1.4f)
                                    .height(52.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CameraAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Snap First Meal", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        AnimatedContent(
            targetState = state.currentStep,
            label = "onboardingStep",
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) { step ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (step) {
                    0 -> WelcomeStep()
                    1 -> AiProviderSetupStep(
                        selectedProvider = activeProvider,
                        apiKeyDraft = apiKeyDraft,
                        modelDraft = modelDraft,
                        baseUrlDraft = baseUrlDraft,
                        isTestingAi = state.isTestingAi,
                        aiTestSuccess = state.aiTestSuccess,
                        aiTestMessage = state.aiTestMessage,
                        onDeviceStatus = state.onDeviceStatus,
                        isCheckingOnDevice = state.isCheckingOnDevice,
                        onSelectProvider = { provider ->
                            viewModel.saveAiDraft(activeProvider, apiKeyDraft, modelDraft, baseUrlDraft)
                            viewModel.selectProvider(provider)
                        },
                        onApiKeyChange = { apiKeyDraft = it },
                        onModelChange = {
                            modelDraft = it
                            viewModel.selectModel(activeProvider, it)
                        },
                        onBaseUrlChange = { baseUrlDraft = it },
                        onOpenKeyHelp = { url ->
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        },
                        onVerifyKey = {
                            viewModel.verifyAiKey(activeProvider, apiKeyDraft, modelDraft, baseUrlDraft)
                        },
                        onDownloadOnDevice = viewModel::downloadOnDeviceModel,
                        onRefreshOnDevice = viewModel::refreshOnDeviceAvailability,
                    )
                    2 -> MfpConnectStep(
                        sessionState = state.sessionStatus.state,
                        onConnectMfp = onNavigateToMfpAuth,
                    )
                    else -> PermissionsAndReadyStep(
                        hasCameraPermission = hasCameraPermission,
                        hasAudioPermission = hasAudioPermission,
                        speechLocaleTag = state.settings.speechLocaleTag,
                        autoLogEnabled = state.settings.autoLogWithoutConfirmation,
                        onRequestPermissions = {
                            permissionLauncher.launch(
                                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                            )
                        },
                        onSelectLocale = viewModel::setSpeechLocale,
                        onToggleAutoLog = viewModel::setAutoLog,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun WelcomeStep() {
    BrutalCard(
        containerColor = BrutalInk,
        borderColor = BrutalInk,
        shadowColor = BrutalRed,
        cornerRadius = 16.dp,
        shadowOffset = 5.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BrutalRed,
                border = BorderStroke(2.dp, BrutalCanvas),
                modifier = Modifier.size(52.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Text(
                text = "Welcome to BiteLog",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
            )
            Text(
                text = "Snap a meal photo, scan a barcode, or speak what's on your plate — synced two-way with MyFitnessPal in seconds.",
                style = MaterialTheme.typography.bodyLarge,
                color = BrutalCanvas,
            )
        }
    }

    FeatureHighlightRow(
        icon = Icons.Rounded.Mic,
        title = "Photo + Voice Capture",
        description = "Say portions or brands naturally while taking a photo — AI combines both for accurate estimates.",
    )
    FeatureHighlightRow(
        icon = Icons.Rounded.AutoAwesome,
        title = "Choose Any AI Provider",
        description = "Use On-Device Gemini Nano (Pixel phones, \$0), Google Gemini (free tier), OpenAI, Claude, or OpenRouter.",
    )
    FeatureHighlightRow(
        icon = Icons.Rounded.Lock,
        title = "100% Private & On-Device",
        description = "No backend server. Your API keys and MyFitnessPal session stay encrypted on your phone.",
    )
}

@Composable
private fun FeatureHighlightRow(
    icon: ImageVector,
    title: String,
    description: String,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiProviderSetupStep(
    selectedProvider: AiProvider,
    apiKeyDraft: String,
    modelDraft: String,
    baseUrlDraft: String,
    isTestingAi: Boolean,
    aiTestSuccess: Boolean?,
    aiTestMessage: String?,
    onDeviceStatus: OnDeviceDownloadState?,
    isCheckingOnDevice: Boolean,
    onSelectProvider: (AiProvider) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onBaseUrlChange: (String) -> Unit,
    onOpenKeyHelp: (String) -> Unit,
    onVerifyKey: () -> Unit,
    onDownloadOnDevice: () -> Unit,
    onRefreshOnDevice: () -> Unit,
) {
    var showKey by remember { mutableStateOf(false) }

    Text(
        text = "Choose Your AI Provider",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
    )
    Text(
        text = "Pixel phones can run Gemini Nano right on-device with no key. Or bring a free-tier Google Gemini, OpenAI, Claude, or OpenRouter key.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AiProvider.entries.forEach { provider ->
            val isSelected = provider == selectedProvider
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelectProvider(provider) },
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    width = if (isSelected) 2.dp else 1.dp,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                ),
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                ),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = provider.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            val effectiveBadge = when (provider) {
                                AiProvider.ON_DEVICE_NANO -> when (onDeviceStatus?.availability) {
                                    OnDeviceAvailability.AVAILABLE -> "Ready on device"
                                    OnDeviceAvailability.DOWNLOADABLE -> "Supported"
                                    OnDeviceAvailability.DOWNLOADING -> "Downloading"
                                    OnDeviceAvailability.UNAVAILABLE -> "Unavailable"
                                    null -> provider.badgeText
                                }
                                else -> provider.badgeText
                            }
                            effectiveBadge?.let { badge ->
                                val highlightGreen = provider == AiProvider.GEMINI ||
                                    (provider == AiProvider.ON_DEVICE_NANO &&
                                        (onDeviceStatus?.availability == OnDeviceAvailability.AVAILABLE ||
                                            onDeviceStatus?.availability == OnDeviceAvailability.DOWNLOADABLE))
                                Surface(
                                    shape = CircleShape,
                                    color = if (highlightGreen) {
                                        EmeraldSecondary.copy(alpha = 0.2f)
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    },
                                ) {
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (highlightGreen) {
                                            TealPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = provider.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!selectedProvider.requiresApiKey) {
                OnDeviceNanoStatusPanel(
                    status = onDeviceStatus,
                    isChecking = isCheckingOnDevice,
                    onDownload = onDownloadOnDevice,
                    onRefresh = onRefreshOnDevice,
                )
            } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${selectedProvider.displayName} Key",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                TextButton(onClick = { onOpenKeyHelp(selectedProvider.apiKeyHelpUrl) }) {
                    Text("Get Key")
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            if (selectedProvider.supportsCustomBaseUrl) {
                OutlinedTextField(
                    value = baseUrlDraft,
                    onValueChange = onBaseUrlChange,
                    label = { Text("Base URL") },
                    placeholder = { Text(selectedProvider.defaultBaseUrl) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            OutlinedTextField(
                value = apiKeyDraft,
                onValueChange = onApiKeyChange,
                label = { Text(selectedProvider.apiKeyLabel) },
                placeholder = { Text(selectedProvider.apiKeyPlaceholder) },
                singleLine = true,
                visualTransformation = if (showKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showKey) "Hide key" else "Show key",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = "Model",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                selectedProvider.modelPresets.forEach { preset ->
                    val chosen = modelDraft == preset
                    FilterChip(
                        selected = chosen,
                        onClick = { onModelChange(preset) },
                        label = { Text(preset) },
                        leadingIcon = if (chosen) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
            }
            Text(
                text = selectedProvider.modelPresetHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (aiTestMessage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (aiTestSuccess == true) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = aiTestMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp),
                        color = if (aiTestSuccess == true) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                    )
                }
            }

            OutlinedButton(
                onClick = onVerifyKey,
                enabled = !isTestingAi && apiKeyDraft.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isTestingAi) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Verifying...")
                } else {
                    Text("Verify API Key")
                }
            }
            }
        }
    }
}

@Composable
private fun MfpConnectStep(
    sessionState: MfpConnectionState,
    onConnectMfp: () -> Unit,
) {
    val isConnected = sessionState == MfpConnectionState.CONNECTED

    Text(
        text = "Connect MyFitnessPal",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
    )
    Text(
        text = "Sign in once so BiteLog can post meals straight to your MyFitnessPal diary without any middleman server.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isConnected) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isConnected) EmeraldSecondary else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isConnected) Icons.Rounded.Check else Icons.Rounded.Restaurant,
                            contentDescription = null,
                            tint = if (isConnected) Color.White else MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                Column {
                    Text(
                        text = if (isConnected) "MyFitnessPal Connected" else "Not Connected Yet",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isConnected) {
                            "Meals will automatically sync to your diary."
                        } else {
                            "Supports email/password or Google Sign-In."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Button(
                onClick = onConnectMfp,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(if (isConnected) "Reconnect MyFitnessPal" else "Sign in to MyFitnessPal")
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Your password is never stored. BiteLog only saves your MyFitnessPal browser session encrypted locally, and meals logged offline stay queued until you connect.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PermissionsAndReadyStep(
    hasCameraPermission: Boolean,
    hasAudioPermission: Boolean,
    speechLocaleTag: String,
    autoLogEnabled: Boolean,
    onRequestPermissions: () -> Unit,
    onSelectLocale: (String) -> Unit,
    onToggleAutoLog: (Boolean) -> Unit,
) {
    Text(
        text = "Final Touches",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
    )
    Text(
        text = "Grant camera & mic access so capturing a meal takes one tap.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PermissionStatusRow(
                icon = Icons.Rounded.CameraAlt,
                title = "Camera",
                subtitle = "Photograph meals for AI portion estimates",
                granted = hasCameraPermission,
            )
            PermissionStatusRow(
                icon = Icons.Rounded.Mic,
                title = "Microphone",
                subtitle = "Dictate ingredients, weights, or brands",
                granted = hasAudioPermission,
            )
            if (!hasCameraPermission || !hasAudioPermission) {
                Button(
                    onClick = onRequestPermissions,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Allow Camera & Microphone")
                }
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Voice Language",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("pt-BR" to "Português (BR)", "en-US" to "English (US)").forEach { (tag, label) ->
                    FilterChip(
                        selected = speechLocaleTag == tag,
                        onClick = { onSelectLocale(tag) },
                        label = { Text(label) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Auto-log without review",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "Post immediately after AI estimation instead of showing the review sheet",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = autoLogEnabled,
                    onCheckedChange = onToggleAutoLog,
                )
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Widgets,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Pro tip: Long-press your home screen → Widgets → BiteLog Quick Log for 1-tap camera capture.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun PermissionStatusRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (granted) EmeraldSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Surface(
            shape = CircleShape,
            color = if (granted) EmeraldSecondary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Text(
                text = if (granted) "Allowed" else "Needed",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (granted) TealPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}
