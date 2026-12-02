package com.snapmacro.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapmacro.BuildConfig
import com.snapmacro.data.health.HealthConnectAvailability
import com.snapmacro.data.remote.AppUpdateState
import com.snapmacro.data.remote.OnDeviceAvailability
import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.MfpConnectionState
import com.snapmacro.ui.components.AppUpdateBannerCard
import com.snapmacro.ui.components.BrutalCard
import com.snapmacro.ui.components.OnDeviceNanoStatusPanel
import com.snapmacro.ui.theme.EmeraldSecondary
import com.snapmacro.ui.theme.TealPrimary
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToMfpAuth: () -> Unit,
    onNavigateToOnboarding: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val activeProvider = state.settings.aiProvider
    var apiKeyDraft by remember(activeProvider, state.settings.activeApiKey) {
        mutableStateOf(state.settings.activeApiKey)
    }
    var showApiKey by remember { mutableStateOf(false) }

    var customModelDraft by remember(activeProvider, state.settings.activeModel) {
        mutableStateOf(state.settings.activeModel)
    }
    var customBaseUrlDraft by remember(state.settings.customBaseUrl) {
        mutableStateOf(state.settings.customBaseUrl)
    }
    var manualBurnDraft by remember(state.settings.manualDailyBurnKcal) {
        mutableStateOf(state.settings.manualDailyBurnKcal.toString())
    }
    var goalCaloriesDraft by remember(state.settings.dailyCalorieGoal) {
        mutableStateOf(state.settings.dailyCalorieGoal.toString())
    }
    var goalProteinDraft by remember(state.settings.dailyProteinGoalG) {
        mutableStateOf(state.settings.dailyProteinGoalG.toString())
    }
    var goalCarbsDraft by remember(state.settings.dailyCarbsGoalG) {
        mutableStateOf(state.settings.dailyCarbsGoalG.toString())
    }
    var goalFatDraft by remember(state.settings.dailyFatGoalG) {
        mutableStateOf(state.settings.dailyFatGoalG.toString())
    }

    val healthConnectPermissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) {
        viewModel.refreshHealthConnectStatus()
    }

    LaunchedEffect(state.savedNotice) {
        val msg = state.savedNotice
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearNotices()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.ExtraBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // AI Provider & Credentials Section
            BrutalCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "AI Provider",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Choose any vision AI provider. Keys are stored separately and encrypted on your device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AiProvider.entries.forEach { provider ->
                            val selected = activeProvider == provider
                            val isReady = if (provider.requiresApiKey) {
                                state.settings.apiKeyFor(provider).isNotBlank()
                            } else {
                                state.onDeviceStatus?.availability == OnDeviceAvailability.AVAILABLE
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                },
                                border = if (selected) {
                                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                } else {
                                    null
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { viewModel.selectProvider(provider) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (isReady) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(EmeraldSecondary),
                                        )
                                    }
                                    Text(
                                        text = provider.shortName,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                    if (provider == AiProvider.GEMINI) {
                                        Text(
                                            text = "Free",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TealPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    } else if (provider == AiProvider.ON_DEVICE_NANO) {
                                        Text(
                                            text = "Local",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TealPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!activeProvider.requiresApiKey) {
                        OnDeviceNanoStatusPanel(
                            status = state.onDeviceStatus,
                            isChecking = state.isCheckingOnDevice,
                            onDownload = viewModel::downloadOnDeviceModel,
                            onRefresh = viewModel::refreshOnDeviceAvailability,
                        )
                    } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = activeProvider.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        TextButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(activeProvider.apiKeyHelpUrl))
                                    )
                                }
                            },
                        ) {
                            Text("Get API Key")
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }

                    if (activeProvider.supportsCustomBaseUrl) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = customBaseUrlDraft,
                                onValueChange = { customBaseUrlDraft = it },
                                label = { Text("Base URL") },
                                placeholder = { Text(activeProvider.defaultBaseUrl) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = { viewModel.saveCustomBaseUrl(customBaseUrlDraft) },
                            ) {
                                Text("Save")
                            }
                        }
                    }

                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text(activeProvider.apiKeyLabel) },
                        placeholder = { Text(activeProvider.apiKeyPlaceholder) },
                        singleLine = true,
                        visualTransformation = if (showApiKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showApiKey) "Hide API key" else "Show API key",
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (state.aiTestMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (state.aiTestSuccess == true) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = state.aiTestMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp),
                                color = if (state.aiTestSuccess == true) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.testAiConnection(activeProvider, apiKeyDraft, customBaseUrlDraft)
                            },
                            enabled = !state.isTestingAi && apiKeyDraft.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (state.isTestingAi) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text("Verify Key")
                        }
                        Button(
                            onClick = { viewModel.saveApiKey(activeProvider, apiKeyDraft) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Save Key")
                        }
                    }

                    Text(
                        text = "Multimodal Model",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        activeProvider.modelPresets.forEach { preset ->
                            val selected = state.settings.activeModel == preset
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    customModelDraft = preset
                                    viewModel.selectModel(activeProvider, preset)
                                },
                                label = { Text(preset) },
                                leadingIcon = if (selected) {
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
                        text = activeProvider.modelPresetHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = customModelDraft,
                            onValueChange = { customModelDraft = it },
                            label = { Text("Custom Model ID") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = { viewModel.selectModel(activeProvider, customModelDraft) },
                        ) {
                            Text("Apply")
                        }
                    }
                    }
                }
            }

            // Capture & Voice Preferences
            BrutalCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Logging & Voice",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Auto-save to MyFitnessPal immediately",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "Skip confirmation sheet after AI macro estimation",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.settings.autoLogWithoutConfirmation,
                            onCheckedChange = viewModel::setAutoLog,
                        )
                    }

                    Text(
                        text = "Voice Recognition Language",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("pt-BR", "en-US").forEach { locale ->
                            val selected = state.settings.speechLocaleTag == locale
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.setSpeechLocale(locale) },
                                label = { Text(locale) },
                            )
                        }
                    }
                }
            }

            // MyFitnessPal Account Section
            BrutalCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "MyFitnessPal Account",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        val (statusText, statusColor) = when (state.sessionStatus.state) {
                            MfpConnectionState.CONNECTED -> "Connected" to Color(0xFF10B981)
                            MfpConnectionState.EXPIRED -> "Expired" to MaterialTheme.colorScheme.error
                            MfpConnectionState.NOT_CONNECTED -> "Not Connected" to Color(0xFFF59E0B)
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = statusColor,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    state.sessionStatus.savedAtEpochMs?.let { savedAt ->
                        val formatted = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(Date(savedAt))
                        Text(
                            text = "Cookies saved: $formatted",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (state.testConnectionMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (state.testConnectionSuccess == true) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = state.testConnectionMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp),
                                color = if (state.testConnectionSuccess == true) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                            )
                        }
                    }

                    Button(
                        onClick = onNavigateToMfpAuth,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Connect / Refresh MyFitnessPal")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = viewModel::testMfpConnection,
                            enabled = !state.isTestingConnection,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (state.isTestingConnection) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text("Test MFP Connection")
                        }
                        if (state.settings.mfpCookies.isNotBlank()) {
                            TextButton(onClick = viewModel::clearMfpSession) {
                                Text("Clear")
                            }
                        }
                    }
                }
            }

            // Calorie Balance & Health Connect Section
            BrutalCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val hcStatus = state.healthConnectStatus
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Calorie Balance & Health Connect",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        val (hcLabel, hcColor) = when {
                            hcStatus?.hasCaloriePermissions == true -> "Connected" to Color(0xFF10B981)
                            hcStatus?.availability == HealthConnectAvailability.AVAILABLE -> "Not Connected" to Color(0xFFF59E0B)
                            hcStatus?.availability == HealthConnectAvailability.UPDATE_REQUIRED -> "Update HC" to Color(0xFFF59E0B)
                            else -> "Unavailable" to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = hcLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = hcColor,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Text(
                        text = "Powers the BiteLog Calorie Balance widget (calories spent vs. consumed and estimated kg lost today at 7,700 kcal/kg).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (hcStatus?.hasCaloriePermissions == true && hcStatus.todayBurnedKcal > 0) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Today from Health Connect: ${hcStatus.todayBurnedKcal} kcal burned",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    if (hcStatus?.availability == HealthConnectAvailability.AVAILABLE) {
                        Button(
                            onClick = {
                                runCatching {
                                    healthConnectPermissionLauncher.launch(viewModel.healthConnectPermissions())
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (hcStatus.hasCaloriePermissions) {
                                    "Manage Health Connect Permissions"
                                } else {
                                    "Connect Health Connect (Auto Burn)"
                                }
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
                                text = "Use Health Connect live burn",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "Falls back to your manual daily estimate when unavailable",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.settings.useHealthConnectBurn,
                            onCheckedChange = viewModel::setUseHealthConnectBurn,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = manualBurnDraft,
                            onValueChange = { manualBurnDraft = it },
                            label = { Text("Fallback Daily Burn (kcal)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = { viewModel.setManualDailyBurnKcal(manualBurnDraft) },
                        ) {
                            Text("Save")
                        }
                    }

                    Text(
                        text = "Widget tip: Long-press home screen → Widgets → BiteLog Calorie Balance.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Daily Calorie & Macro Goals Section
            BrutalCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Daily Calorie & Macro Goals",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Powers the Remaining budget toggle (Eaten / Left) and macro progress bars on Home.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = goalCaloriesDraft,
                            onValueChange = { goalCaloriesDraft = it },
                            label = { Text("Calories (kcal)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = goalProteinDraft,
                            onValueChange = { goalProteinDraft = it },
                            label = { Text("Protein (g)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = goalCarbsDraft,
                            onValueChange = { goalCarbsDraft = it },
                            label = { Text("Carbs (g)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = goalFatDraft,
                            onValueChange = { goalFatDraft = it },
                            label = { Text("Fat (g)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Background sync refreshes every 30 min.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        Button(
                            onClick = {
                                viewModel.saveDailyMacroGoals(
                                    caloriesRaw = goalCaloriesDraft,
                                    proteinRaw = goalProteinDraft,
                                    carbsRaw = goalCarbsDraft,
                                    fatRaw = goalFatDraft,
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Save goals", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Onboarding, Updates & Share Section
            BrutalCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Updates, Setup & Sharing",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )

                    AppUpdateBannerCard(
                        updateState = updateState,
                        onDownload = viewModel::downloadUpdate,
                        onDismiss = viewModel::dismissUpdate,
                        showDismiss = false,
                    )

                    if (updateState is AppUpdateState.UpToDate) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "You're on the latest version (v${(updateState as AppUpdateState.UpToDate).currentVersion}).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    } else if (updateState is AppUpdateState.Error && (updateState as AppUpdateState.Error).info == null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = (updateState as AppUpdateState.Error).message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = viewModel::checkForUpdates,
                        enabled = updateState !is AppUpdateState.Checking && updateState !is AppUpdateState.Downloading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (updateState is AppUpdateState.Checking) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Checking GitHub Releases...")
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Check for Updates")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onNavigateToOnboarding,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Setup Guide")
                        }
                        OutlinedButton(
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Try BiteLog")
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "Try BiteLog — snap a photo of your meal, speak what's on your plate, " +
                                            "and log calories & macros straight into MyFitnessPal using On-Device Gemini Nano " +
                                            "(Pixel phones), Google Gemini (free tier), OpenAI, Claude, or OpenRouter.\n\n" +
                                            "Download latest APK: https://github.com/flaviojmendes/snap-macro/releases/latest"
                                    )
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(shareIntent, "Share BiteLog"))
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share Info")
                        }
                    }
                    Text(
                        text = "BiteLog v${BuildConfig.VERSION_NAME} • OTA updates via GitHub Releases • Encrypted on-device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
