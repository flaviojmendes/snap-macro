package com.snapmacro.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapmacro.data.local.MealLogEntity
import com.snapmacro.data.local.SyncStatus
import com.snapmacro.domain.model.AiProvider
import com.snapmacro.domain.model.CalorieBalanceSummary
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.MfpConnectionState
import com.snapmacro.domain.model.MfpSessionStatus
import com.snapmacro.ui.components.AppUpdateBannerCard
import com.snapmacro.ui.theme.CarbsColor
import com.snapmacro.ui.theme.EmeraldSecondary
import com.snapmacro.ui.theme.FatColor
import com.snapmacro.ui.theme.ProteinColor
import com.snapmacro.ui.theme.TealPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToCapture: () -> Unit,
    onNavigateToBarcodeCapture: () -> Unit,
    onNavigateToVoiceTextCapture: () -> Unit,
    onImportGalleryPhoto: (Uri) -> Unit,
    onNavigateToMfpAuth: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToOnboarding: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { selectedUri ->
        if (selectedUri != null) {
            onImportGalleryPhoto(selectedUri)
        }
    }

    val openGallery = {
        galleryPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    LaunchedEffect(Unit) {
        viewModel.checkForUpdateOnLaunch()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshTodayData(force = false)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "BiteLog",
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                actions = {
                    MfpStatusPill(
                        status = state.sessionStatus,
                        onClick = onNavigateToMfpAuth,
                    )
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNavigateToCapture,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                    )
                },
                text = { Text("Snap Meal", fontWeight = FontWeight.SemiBold) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                DailyMacroSummaryCard(
                    totals = state.dailyTotals,
                    mealCount = state.todayMeals.size,
                    activeProvider = state.activeProvider,
                    activeModel = state.activeModel,
                    onClickAiBadge = onNavigateToSettings,
                )
            }

            item {
                CalorieBalanceCard(
                    balance = state.calorieBalance,
                    onClickConfigure = onNavigateToSettings,
                )
            }

            item {
                QuickLogShortcutRow(
                    onCameraClick = onNavigateToCapture,
                    onBarcodeClick = onNavigateToBarcodeCapture,
                    onGalleryClick = openGallery,
                    onVoiceTextClick = onNavigateToVoiceTextCapture,
                )
            }

            item {
                AppUpdateBannerCard(
                    updateState = updateState,
                    onDownload = viewModel::downloadUpdate,
                    onDismiss = viewModel::dismissUpdate,
                    showDismiss = true,
                )
            }

            if (!state.hasAiKey || state.sessionStatus.state == MfpConnectionState.NOT_CONNECTED) {
                item {
                    SetupChecklistCard(
                        hasAiKey = state.hasAiKey,
                        providerName = state.activeProvider.shortName,
                        mfpConnected = state.sessionStatus.state == MfpConnectionState.CONNECTED,
                        onOpenSetupGuide = onNavigateToOnboarding,
                        onOpenSettings = onNavigateToSettings,
                        onOpenMfpAuth = onNavigateToMfpAuth,
                    )
                }
            }

            if (state.bannerMessage != null) {
                item {
                    StatusAlertCard(
                        message = state.bannerMessage.orEmpty(),
                        showReloginAction = state.promptMfpRelogin,
                        onRelogin = onNavigateToMfpAuth,
                        onDismiss = viewModel::dismissBanner,
                    )
                }
            }

            if (state.pendingMeals.isNotEmpty()) {
                item {
                    RetryQueueCard(
                        pendingCount = state.pendingMeals.size,
                        isRetrying = state.isRetrying,
                        sessionExpired = state.sessionStatus.state != MfpConnectionState.CONNECTED,
                        onRetryAll = viewModel::retryAllPending,
                        onOpenAuth = onNavigateToMfpAuth,
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Today's Meals",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "${state.todayMeals.size} logged",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(enabled = !state.isSyncingMfp) {
                                    viewModel.refreshTodayData(force = true)
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (state.isSyncingMfp) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(13.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Sync,
                                        contentDescription = "Sync MyFitnessPal",
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Text(
                                    text = if (state.isSyncingMfp) "Syncing" else "Sync MFP",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            if (state.todayMeals.isEmpty()) {
                item {
                    EmptyMealsCard(
                        onCapture = onNavigateToCapture,
                        onVoiceText = onNavigateToVoiceTextCapture,
                    )
                }
            } else {
                items(
                    items = state.todayMeals,
                    key = { it.id },
                ) { meal ->
                    MealLogItemCard(
                        meal = meal,
                        isRetrying = state.retryingMealId == meal.id,
                        onUpdateMealSlot = { slot -> viewModel.updateMealSlot(meal.id, slot) },
                        onRetry = { viewModel.retryMeal(meal.id) },
                        onDelete = { viewModel.deleteMeal(meal.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MfpStatusPill(
    status: MfpSessionStatus,
    onClick: () -> Unit,
) {
    val (bgColor, dotColor, textColor, label) = when (status.state) {
        MfpConnectionState.CONNECTED -> Quad(
            MaterialTheme.colorScheme.secondaryContainer,
            Color(0xFF10B981),
            MaterialTheme.colorScheme.onSecondaryContainer,
            "MFP Connected",
        )
        MfpConnectionState.EXPIRED -> Quad(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.error,
            MaterialTheme.colorScheme.onErrorContainer,
            "MFP Expired",
        )
        MfpConnectionState.NOT_CONNECTED -> Quad(
            MaterialTheme.colorScheme.surfaceVariant,
            Color(0xFFF59E0B),
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Connect MFP",
        )
    }

    Surface(
        shape = CircleShape,
        color = bgColor,
        modifier = Modifier
            .padding(end = 4.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = textColor,
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun DailyMacroSummaryCard(
    totals: DailyMacroTotals,
    mealCount: Int,
    activeProvider: AiProvider,
    activeModel: String,
    onClickAiBadge: () -> Unit,
) {
    val dateLabel = remember {
        SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date())
    }
    val proteinKcal = (totals.proteinG * 4.0).coerceAtLeast(0.0)
    val carbsKcal = (totals.carbsG * 4.0).coerceAtLeast(0.0)
    val fatKcal = (totals.fatG * 9.0).coerceAtLeast(0.0)
    val totalMacroKcal = proteinKcal + carbsKcal + fatKcal

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(TealPrimary, Color(0xFF065F46), Color(0xFF0F172A)),
                )
            ),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column {
                    Text(
                        text = "Today • $dateLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.78f),
                    )
                    Text(
                        text = "${totals.calories} kcal",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onClickAiBadge),
                    ) {
                        Text(
                            text = "${activeProvider.shortName} • $activeModel",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Text(
                        text = if (mealCount == 1) "1 meal logged" else "$mealCount meals logged",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                }
            }

            if (totalMacroKcal > 0.0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f)),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (proteinKcal > 0.0) {
                        Box(
                            modifier = Modifier
                                .weight(proteinKcal.toFloat())
                                .fillMaxSize()
                                .background(ProteinColor),
                        )
                    }
                    if (carbsKcal > 0.0) {
                        Box(
                            modifier = Modifier
                                .weight(carbsKcal.toFloat())
                                .fillMaxSize()
                                .background(CarbsColor),
                        )
                    }
                    if (fatKcal > 0.0) {
                        Box(
                            modifier = Modifier
                                .weight(fatKcal.toFloat())
                                .fillMaxSize()
                                .background(FatColor),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MacroStatTile(
                    label = "Protein",
                    value = "${totals.proteinG.roundToInt()}g",
                    accentColor = ProteinColor,
                    modifier = Modifier.weight(1f),
                )
                MacroStatTile(
                    label = "Carbs",
                    value = "${totals.carbsG.roundToInt()}g",
                    accentColor = CarbsColor,
                    modifier = Modifier.weight(1f),
                )
                MacroStatTile(
                    label = "Fat",
                    value = "${totals.fatG.roundToInt()}g",
                    accentColor = FatColor,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MacroStatTile(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.12f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f),
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun CalorieBalanceCard(
    balance: CalorieBalanceSummary,
    onClickConfigure: () -> Unit,
) {
    val accentColor = when {
        balance.isDeficit -> EmeraldSecondary
        balance.isSurplus -> Color(0xFFF59E0B)
        else -> MaterialTheme.colorScheme.onSurface
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClickConfigure),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Today's Weight Delta",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = balance.burnSource.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column {
                    Text(
                        text = balance.formattedKgDelta(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = accentColor,
                    )
                    Text(
                        text = "${balance.statusHeadline()} • ${balance.weeklyPaceLabel()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = balance.formattedNetKcal(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Spent: ${balance.caloriesSpent} kcal",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFEA580C),
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Consumed: ${balance.caloriesConsumed} kcal",
                    style = MaterialTheme.typography.labelMedium,
                    color = ProteinColor,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun SetupChecklistCard(
    hasAiKey: Boolean,
    providerName: String,
    mfpConnected: Boolean,
    onOpenSetupGuide: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMfpAuth: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Finish Quick Setup",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                TextButton(onClick = onOpenSetupGuide) {
                    Text("Guided Setup")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenSettings)
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (hasAiKey) "AI key configured ($providerName)" else "Add $providerName or Gemini/OpenAI/Claude key",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (hasAiKey) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (hasAiKey) "Done" else "Configure",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (hasAiKey) EmeraldSecondary else MaterialTheme.colorScheme.primary,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenMfpAuth)
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (mfpConnected) "MyFitnessPal connected" else "Sign in to MyFitnessPal for auto-sync",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (mfpConnected) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (mfpConnected) "Done" else "Connect",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (mfpConnected) EmeraldSecondary else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun StatusAlertCard(
    message: String,
    showReloginAction: Boolean,
    onRelogin: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (showReloginAction) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = if (showReloginAction) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (showReloginAction) {
                    TextButton(onClick = onRelogin) {
                        Text("Sign in to MFP")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Dismiss")
                }
            }
        }
    }
}

@Composable
private fun RetryQueueCard(
    pendingCount: Int,
    isRetrying: Boolean,
    sessionExpired: Boolean,
    onRetryAll: () -> Unit,
    onOpenAuth: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = "$pendingCount meal(s) waiting to sync to MyFitnessPal",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onRetryAll,
                    enabled = !isRetrying,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    if (isRetrying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Retry All")
                }
                if (sessionExpired) {
                    OutlinedButton(onClick = onOpenAuth) {
                        Text("Refresh MFP Login")
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickLogShortcutRow(
    onCameraClick: () -> Unit,
    onBarcodeClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onVoiceTextClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QuickLogShortcutTile(
            icon = Icons.Rounded.CameraAlt,
            label = "Camera",
            tint = TealPrimary,
            onClick = onCameraClick,
            modifier = Modifier.weight(1f),
        )
        QuickLogShortcutTile(
            icon = Icons.Rounded.QrCodeScanner,
            label = "Barcode",
            tint = Color(0xFF8B5CF6),
            onClick = onBarcodeClick,
            modifier = Modifier.weight(1f),
        )
        QuickLogShortcutTile(
            icon = Icons.Rounded.PhotoLibrary,
            label = "Gallery",
            tint = Color(0xFF0EA5E9),
            onClick = onGalleryClick,
            modifier = Modifier.weight(1f),
        )
        QuickLogShortcutTile(
            icon = Icons.Rounded.Mic,
            label = "Voice",
            tint = EmeraldSecondary,
            onClick = onVoiceTextClick,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QuickLogShortcutTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EmptyMealsCard(
    onCapture: () -> Unit,
    onVoiceText: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CameraAlt,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "No meals logged today yet",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Snap a meal, pick from your gallery, or log by voice/text — straight to MyFitnessPal.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onCapture) {
                    Text("Snap Meal")
                }
                OutlinedButton(onClick = onVoiceText) {
                    Text("Voice / Text")
                }
            }
        }
    }
}

@Composable
private fun MealLogItemCard(
    meal: MealLogEntity,
    isRetrying: Boolean,
    onUpdateMealSlot: (MealSlot) -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    val timeString = SimpleDateFormat("HH:mm", Locale.getDefault())
        .format(Date(meal.createdAtEpochMs))
    val canEditSlot = meal.status != SyncStatus.SYNCED
    var slotMenuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = if (canEditSlot) {
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = !isRetrying) { slotMenuExpanded = true }
                            } else {
                                Modifier
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    start = 8.dp,
                                    end = if (canEditSlot) 4.dp else 8.dp,
                                    top = 3.dp,
                                    bottom = 3.dp,
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = meal.mealSlot,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                if (canEditSlot) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDropDown,
                                        contentDescription = "Change meal slot",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }

                        if (canEditSlot) {
                            DropdownMenu(
                                expanded = slotMenuExpanded,
                                onDismissRequest = { slotMenuExpanded = false },
                            ) {
                                MealSlot.entries.forEach { slot ->
                                    DropdownMenuItem(
                                        text = { Text(slot.displayName) },
                                        onClick = {
                                            slotMenuExpanded = false
                                            onUpdateMealSlot(slot)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = timeString,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    SyncStatusChip(status = meal.status)
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete meal",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = meal.mealName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${meal.calories} kcal",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "P ${meal.proteinG.roundToInt()}g",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ProteinColor,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "C ${meal.carbsG.roundToInt()}g",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CarbsColor,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "F ${meal.fatG.roundToInt()}g",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FatColor,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (meal.voiceTranscript.isNotBlank()) {
                Text(
                    text = "\"${meal.voiceTranscript}\"",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (meal.status != SyncStatus.SYNCED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = meal.errorMessage ?: "Pending MyFitnessPal sync",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onRetry,
                        enabled = !isRetrying,
                    ) {
                        if (isRetrying) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Retry")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncStatusChip(status: SyncStatus) {
    val (icon, tint, label) = when (status) {
        SyncStatus.SYNCED -> Triple(Icons.Rounded.CheckCircle, Color(0xFF10B981), "Synced")
        SyncStatus.QUEUED -> Triple(Icons.Rounded.Schedule, Color(0xFFF59E0B), "Queued")
        SyncStatus.FAILED -> Triple(Icons.Rounded.ErrorOutline, Color(0xFFEF4444), "Failed")
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(end = 6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
        )
    }
}
