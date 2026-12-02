package com.snapmacro.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material.icons.rounded.Edit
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.snapmacro.ui.components.BiteLogWordmark
import com.snapmacro.ui.components.BrutalActionButton
import com.snapmacro.ui.components.BrutalCard
import com.snapmacro.ui.components.BrutalPill
import com.snapmacro.ui.components.BrutalSectionHeader
import com.snapmacro.ui.components.brutalBorderColor
import com.snapmacro.ui.theme.BrutalCanvas
import com.snapmacro.ui.theme.BrutalInk
import com.snapmacro.ui.theme.BrutalPaper
import com.snapmacro.ui.theme.BrutalPositive
import com.snapmacro.ui.theme.BrutalRed
import com.snapmacro.ui.theme.BrutalRedSoft
import com.snapmacro.ui.theme.BrutalSlate
import com.snapmacro.ui.theme.BrutalUmber
import com.snapmacro.ui.theme.BrutalUmberSoft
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
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { BiteLogWordmark() },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                actions = {
                    MfpStatusPill(
                        status = state.sessionStatus,
                        onClick = onNavigateToMfpAuth,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(2.dp, brutalBorderColor()),
                        onClick = onNavigateToSettings,
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(38.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            BrutalActionButton(
                onClick = onNavigateToCapture,
                containerColor = BrutalRed,
                contentColor = Color.White,
                borderColor = brutalBorderColor(),
                shadowColor = BrutalInk,
                cornerRadius = 14.dp,
                shadowOffset = 4.dp,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "SNAP MEAL",
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.6.sp,
                )
            }
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = state.isSyncingMfp,
            onRefresh = { viewModel.refreshTodayData(force = true) },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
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
                    BrutalSectionHeader(
                        title = "Today's Meals (${state.todayMeals.size})",
                        modifier = Modifier.padding(top = 4.dp),
                        trailing = {
                            BrutalPill(
                                containerColor = MaterialTheme.colorScheme.surface,
                                onClick = if (!state.isSyncingMfp) {
                                    { viewModel.refreshTodayData(force = true) }
                                } else {
                                    null
                                },
                            ) {
                                if (state.isSyncingMfp) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(13.dp),
                                        strokeWidth = 2.dp,
                                        color = BrutalRed,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Sync,
                                        contentDescription = "Sync MyFitnessPal",
                                        modifier = Modifier.size(14.dp),
                                        tint = BrutalRed,
                                    )
                                }
                                Text(
                                    text = if (state.isSyncingMfp) "SYNCING" else "SYNC MFP",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Black,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        },
                    )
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
                            isDeleting = state.deletingMealId == meal.id,
                            onUpdateMealSlot = { slot -> viewModel.updateMealSlot(meal.id, slot) },
                            onEdit = { viewModel.startEditMeal(meal) },
                            onRetry = { viewModel.retryMeal(meal.id) },
                            onRequestDelete = { viewModel.requestDeleteMeal(meal) },
                        )
                    }
                }
            }
        }
    }

    // Delete Confirmation Dialog
    state.pendingDeleteMeal?.let { mealToDelete ->
        val isSynced = mealToDelete.status == SyncStatus.SYNCED
        AlertDialog(
            onDismissRequest = viewModel::cancelDeleteMeal,
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            title = {
                Text(
                    text = "DELETE MEAL?",
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.4.sp,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "\"${mealToDelete.mealName}\" (${mealToDelete.calories} kcal • ${mealToDelete.mealSlot})",
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isSynced) {
                            "This will remove the meal from both BiteLog and your MyFitnessPal diary so it won't come back on sync."
                        } else {
                            "This will permanently remove this unsynced meal from BiteLog."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                BrutalActionButton(
                    onClick = viewModel::confirmDeleteMeal,
                    containerColor = BrutalRed,
                    contentColor = Color.White,
                    shadowOffset = 2.dp,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text("DELETE", fontWeight = FontWeight.Black)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelDeleteMeal) {
                    Text("CANCEL", fontWeight = FontWeight.Bold)
                }
            },
        )
    }

    // Edit Meal Bottom Sheet
    state.editDraft?.let { draft ->
        val backingMeal = state.todayMeals.firstOrNull { it.id == draft.mealId }
        EditMealSheet(
            draft = draft,
            onUpdateField = viewModel::updateEditDraft,
            onSave = viewModel::saveEditMeal,
            onRequestDelete = {
                if (backingMeal != null) {
                    viewModel.requestDeleteMeal(backingMeal)
                }
            },
            onDismiss = viewModel::dismissEditMeal,
        )
    }
}

@Composable
private fun MfpStatusPill(
    status: MfpSessionStatus,
    onClick: () -> Unit,
) {
    val (bgColor, dotColor, textColor, label) = when (status.state) {
        MfpConnectionState.CONNECTED -> Quad(
            MaterialTheme.colorScheme.surface,
            BrutalPositive,
            MaterialTheme.colorScheme.onSurface,
            "MFP LIVE",
        )
        MfpConnectionState.EXPIRED -> Quad(
            BrutalRed,
            Color.White,
            Color.White,
            "MFP EXPIRED",
        )
        MfpConnectionState.NOT_CONNECTED -> Quad(
            BrutalUmber,
            BrutalCanvas,
            Color.White,
            "CONNECT MFP",
        )
    }

    BrutalPill(
        containerColor = bgColor,
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Black,
            color = textColor,
        )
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
        SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date()).uppercase()
    }
    val proteinKcal = (totals.proteinG * 4.0).coerceAtLeast(0.0)
    val carbsKcal = (totals.carbsG * 4.0).coerceAtLeast(0.0)
    val fatKcal = (totals.fatG * 9.0).coerceAtLeast(0.0)
    val totalMacroKcal = proteinKcal + carbsKcal + fatKcal

    BrutalCard(
        containerColor = BrutalInk,
        borderColor = BrutalInk,
        shadowColor = BrutalRed,
        cornerRadius = 14.dp,
        shadowOffset = 5.dp,
        contentPadding = PaddingValues(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "TODAY • $dateLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrutalSlate,
                        letterSpacing = 1.sp,
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "${totals.calories}",
                            style = MaterialTheme.typography.displaySmall,
                            color = BrutalPaper,
                            fontWeight = FontWeight.Black,
                        )
                        Text(
                            text = "KCAL",
                            style = MaterialTheme.typography.titleSmall,
                            color = BrutalRed,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                    }
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = BrutalUmber,
                        border = BorderStroke(1.5.dp, BrutalCanvas.copy(alpha = 0.6f)),
                        onClick = onClickAiBadge,
                    ) {
                        Text(
                            text = "${activeProvider.shortName.uppercase()} • $activeModel",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Text(
                        text = if (mealCount == 1) "1 ENTRY" else "$mealCount ENTRIES",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrutalSlate,
                    )
                }
            }

            // Crisp Neo-Brutalist 3-segment macro bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.5.dp, BrutalCanvas.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                    .background(Color(0xFF282B2D)),
            ) {
                if (totalMacroKcal > 0.0) {
                    if (proteinKcal > 0.0) {
                        Box(
                            modifier = Modifier
                                .weight(proteinKcal.toFloat())
                                .fillMaxSize()
                                .background(BrutalRed),
                        )
                    }
                    if (carbsKcal > 0.0) {
                        Box(
                            modifier = Modifier
                                .weight(carbsKcal.toFloat())
                                .fillMaxSize()
                                .background(BrutalCanvas),
                        )
                    }
                    if (fatKcal > 0.0) {
                        Box(
                            modifier = Modifier
                                .weight(fatKcal.toFloat())
                                .fillMaxSize()
                                .background(BrutalUmber),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HeroMacroTile(
                    label = "PROTEIN",
                    value = "${totals.proteinG.roundToInt()}g",
                    accentColor = BrutalRed,
                    modifier = Modifier.weight(1f),
                )
                HeroMacroTile(
                    label = "CARBS",
                    value = "${totals.carbsG.roundToInt()}g",
                    accentColor = BrutalCanvas,
                    modifier = Modifier.weight(1f),
                )
                HeroMacroTile(
                    label = "FAT",
                    value = "${totals.fatG.roundToInt()}g",
                    accentColor = BrutalUmber,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HeroMacroTile(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFF222526),
        border = BorderStroke(1.5.dp, BrutalCanvas.copy(alpha = 0.3f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(accentColor),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = BrutalSlate,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                fontWeight = FontWeight.Black,
            )
        }
    }
}

@Composable
private fun CalorieBalanceCard(
    balance: CalorieBalanceSummary,
    onClickConfigure: () -> Unit,
) {
    val deltaColor = when {
        balance.isDeficit -> BrutalPositive
        balance.isSurplus -> BrutalRed
        else -> MaterialTheme.colorScheme.onSurface
    }

    BrutalCard(
        containerColor = MaterialTheme.colorScheme.surface,
        onClick = onClickConfigure,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "TODAY'S WEIGHT DELTA",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                BrutalPill(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    borderWidth = 1.dp,
                ) {
                    Text(
                        text = balance.burnSource.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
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
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        color = deltaColor,
                    )
                    Text(
                        text = "${balance.statusHeadline()} • ${balance.weeklyPaceLabel()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (balance.isSurplus) BrutalRedSoft else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.5.dp, brutalBorderColor()),
                ) {
                    Text(
                        text = balance.formattedNetKcal(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Black,
                        color = deltaColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BalanceMetricBox(
                    label = "SPENT",
                    value = "${balance.caloriesSpent} kcal",
                    accentColor = BrutalUmber,
                    modifier = Modifier.weight(1f),
                )
                BalanceMetricBox(
                    label = "CONSUMED",
                    value = "${balance.caloriesConsumed} kcal",
                    accentColor = BrutalRed,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BalanceMetricBox(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = BorderStroke(1.5.dp, brutalBorderColor()),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Black,
                color = accentColor,
            )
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
    val dark = isSystemInDarkTheme()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QuickLogShortcutTile(
            icon = Icons.Rounded.CameraAlt,
            label = "CAMERA",
            containerColor = BrutalRed,
            contentColor = Color.White,
            onClick = onCameraClick,
            modifier = Modifier.weight(1f),
        )
        QuickLogShortcutTile(
            icon = Icons.Rounded.QrCodeScanner,
            label = "BARCODE",
            containerColor = if (dark) BrutalCanvas else BrutalInk,
            contentColor = if (dark) BrutalInk else Color.White,
            onClick = onBarcodeClick,
            modifier = Modifier.weight(1f),
        )
        QuickLogShortcutTile(
            icon = Icons.Rounded.PhotoLibrary,
            label = "GALLERY",
            containerColor = BrutalUmber,
            contentColor = Color.White,
            onClick = onGalleryClick,
            modifier = Modifier.weight(1f),
        )
        QuickLogShortcutTile(
            icon = Icons.Rounded.Mic,
            label = "VOICE",
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            onClick = onVoiceTextClick,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QuickLogShortcutTile(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BrutalCard(
        modifier = modifier,
        containerColor = containerColor,
        cornerRadius = 10.dp,
        shadowOffset = 3.dp,
        contentPadding = PaddingValues(vertical = 12.dp, horizontal = 4.dp),
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Black,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
    BrutalCard(
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        tint = BrutalRed,
                    )
                    Text(
                        text = "FINISH QUICK SETUP",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.5.sp,
                    )
                }
                TextButton(onClick = onOpenSetupGuide) {
                    Text("GUIDE", fontWeight = FontWeight.Black)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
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
                    text = if (hasAiKey) "DONE" else "SETUP",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    color = if (hasAiKey) BrutalPositive else BrutalRed,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenMfpAuth)
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (mfpConnected) "MyFitnessPal connected" else "Sign in to MyFitnessPal for two-way sync",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (mfpConnected) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (mfpConnected) "DONE" else "CONNECT",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Black,
                    color = if (mfpConnected) BrutalPositive else BrutalRed,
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
    BrutalCard(
        containerColor = if (showReloginAction) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        shadowOffset = 3.dp,
        contentPadding = PaddingValues(14.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            if (showReloginAction) {
                TextButton(onClick = onRelogin) {
                    Text("SIGN IN TO MFP", fontWeight = FontWeight.Black, color = BrutalRed)
                }
            }
            TextButton(onClick = onDismiss) {
                Text("DISMISS", fontWeight = FontWeight.Bold)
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
    BrutalCard(
        containerColor = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = BrutalRed,
                )
                Text(
                    text = "$pendingCount meal(s) waiting to sync to MyFitnessPal",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BrutalActionButton(
                    onClick = onRetryAll,
                    enabled = !isRetrying,
                    containerColor = BrutalRed,
                    contentColor = Color.White,
                    shadowOffset = 2.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    if (isRetrying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("RETRY ALL", fontWeight = FontWeight.Black)
                }
                if (sessionExpired) {
                    BrutalActionButton(
                        onClick = onOpenAuth,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shadowOffset = 2.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Text("REFRESH MFP", fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyMealsCard(
    onCapture: () -> Unit,
    onVoiceText: () -> Unit,
) {
    BrutalCard(
        containerColor = MaterialTheme.colorScheme.surface,
        contentPadding = PaddingValues(22.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BrutalRed)
                    .border(2.dp, brutalBorderColor(), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = "NO MEALS LOGGED YET",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.4.sp,
            )
            Text(
                text = "Snap a plate, scan a barcode, pick from your gallery, or log by voice — everything stays synced with MyFitnessPal.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BrutalActionButton(
                    onClick = onCapture,
                    containerColor = BrutalRed,
                    contentColor = Color.White,
                    shadowOffset = 3.dp,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text("SNAP MEAL", fontWeight = FontWeight.Black)
                }
                BrutalActionButton(
                    onClick = onVoiceText,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shadowOffset = 3.dp,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text("VOICE / TEXT", fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
private fun MealLogItemCard(
    meal: MealLogEntity,
    isRetrying: Boolean,
    isDeleting: Boolean,
    onUpdateMealSlot: (MealSlot) -> Unit,
    onEdit: () -> Unit,
    onRetry: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val timeString = SimpleDateFormat("HH:mm", Locale.getDefault())
        .format(Date(meal.createdAtEpochMs))
    val canQuickSwitchSlot = meal.status != SyncStatus.SYNCED
    var slotMenuExpanded by remember { mutableStateOf(false) }
    val busy = isRetrying || isDeleting

    BrutalCard(
        containerColor = MaterialTheme.colorScheme.surface,
        shadowOffset = 3.dp,
        contentPadding = PaddingValues(14.dp),
        onClick = if (!busy) onEdit else null,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            shape = RoundedCornerShape(6.dp),
                            color = BrutalUmber,
                            border = BorderStroke(1.5.dp, brutalBorderColor()),
                            modifier = if (canQuickSwitchSlot) {
                                Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(enabled = !busy) { slotMenuExpanded = true }
                            } else {
                                Modifier
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    start = 8.dp,
                                    end = if (canQuickSwitchSlot) 4.dp else 8.dp,
                                    top = 3.dp,
                                    bottom = 3.dp,
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = meal.mealSlot.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                )
                                if (canQuickSwitchSlot) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDropDown,
                                        contentDescription = "Change meal slot",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }

                        if (canQuickSwitchSlot) {
                            DropdownMenu(
                                expanded = slotMenuExpanded,
                                onDismissRequest = { slotMenuExpanded = false },
                            ) {
                                MealSlot.entries.forEach { slot ->
                                    DropdownMenuItem(
                                        text = { Text(slot.displayName, fontWeight = FontWeight.SemiBold) },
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
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    SyncStatusChip(status = meal.status)
                }

                // Crisp Edit & Delete action buttons (40dp tactile touch targets)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.5.dp, brutalBorderColor()),
                        onClick = onEdit,
                        enabled = !busy,
                    ) {
                        Box(
                            modifier = Modifier.size(34.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit meal",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.5.dp, brutalBorderColor()),
                        onClick = onRequestDelete,
                        enabled = !busy,
                    ) {
                        Box(
                            modifier = Modifier.size(34.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isDeleting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = BrutalRed,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete meal",
                                    tint = BrutalRed,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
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
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BrutalRed,
                    border = BorderStroke(1.5.dp, brutalBorderColor()),
                ) {
                    Text(
                        text = "${meal.calories} kcal",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MacroChip(label = "P", value = "${meal.proteinG.roundToInt()}g", dotColor = BrutalRed)
                MacroChip(label = "C", value = "${meal.carbsG.roundToInt()}g", dotColor = BrutalUmber)
                MacroChip(label = "F", value = "${meal.fatG.roundToInt()}g", dotColor = BrutalInk)
            }

            if (meal.voiceTranscript.isNotBlank()) {
                Text(
                    text = "\"${meal.voiceTranscript}\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (meal.notes.isNotBlank()) {
                Text(
                    text = meal.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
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
                        style = MaterialTheme.typography.bodySmall,
                        color = BrutalRed,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    BrutalActionButton(
                        onClick = onRetry,
                        enabled = !busy,
                        containerColor = BrutalInk,
                        contentColor = Color.White,
                        shadowOffset = 2.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        if (isRetrying) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        } else {
                            Text("RETRY", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MacroChip(
    label: String,
    value: String,
    dotColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, brutalBorderColor().copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(dotColor),
            )
            Text(
                text = "$label $value",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SyncStatusChip(status: SyncStatus) {
    val (icon, tint, label) = when (status) {
        SyncStatus.SYNCED -> Triple(Icons.Rounded.CheckCircle, BrutalPositive, "SYNCED")
        SyncStatus.QUEUED -> Triple(Icons.Rounded.Schedule, BrutalUmber, "QUEUED")
        SyncStatus.FAILED -> Triple(Icons.Rounded.ErrorOutline, BrutalRed, "FAILED")
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Black,
            color = tint,
        )
    }
}
