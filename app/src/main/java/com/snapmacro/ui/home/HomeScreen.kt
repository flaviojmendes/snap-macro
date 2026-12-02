package com.snapmacro.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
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
import com.snapmacro.ui.components.brutalSubtleBorderColor
import com.snapmacro.ui.theme.BrutalCanvas
import com.snapmacro.ui.theme.BrutalInk
import com.snapmacro.ui.theme.BrutalPositive
import com.snapmacro.ui.theme.BrutalRed
import com.snapmacro.ui.theme.BrutalSlate
import com.snapmacro.ui.theme.BrutalUmber
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToCapture: (targetDateIso: String) -> Unit,
    onNavigateToBarcodeCapture: (targetDateIso: String) -> Unit,
    onNavigateToVoiceTextCapture: (targetDateIso: String) -> Unit,
    onImportGalleryPhoto: (Uri, targetDateIso: String) -> Unit,
    onNavigateToMfpAuth: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToOnboarding: () -> Unit,
    onNavigateToInsights: () -> Unit,
    onNavigateToCoach: (targetDateIso: String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { selectedUri ->
        if (selectedUri != null) {
            onImportGalleryPhoto(selectedUri, state.selectedDateIso)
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

    val mealsSectionTitle = remember(state.selectedDateIso) {
        val today = LocalDate.now()
        val parsed = runCatching { LocalDate.parse(state.selectedDateIso) }.getOrDefault(today)
        when (parsed) {
            today -> "Today's Meals"
            today.minusDays(1) -> "Yesterday's Meals"
            else -> "${parsed.format(DateTimeFormatter.ofPattern("MMM d"))} Meals"
        }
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
                    IconButton(onClick = onNavigateToInsights) {
                        Icon(
                            imageVector = Icons.Rounded.BarChart,
                            contentDescription = "Weekly Insights",
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            BrutalActionButton(
                onClick = { onNavigateToCapture(state.selectedDateIso) },
                containerColor = BrutalRed,
                contentColor = Color.White,
                borderColor = BrutalInk,
                shadowColor = BrutalInk,
                cornerRadius = 14.dp,
                shadowOffset = 3.dp,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (state.isViewingToday) "Snap Meal" else "Log Meal",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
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
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    SevenDayDateStrip(
                        selectedDateIso = state.selectedDateIso,
                        onSelectDate = viewModel::selectDate,
                    )
                }

                item {
                    TodayDashboardCard(
                        selectedDateIso = state.selectedDateIso,
                        totals = state.dailyTotals,
                        goals = state.macroGoals,
                        showRemainingMode = state.showRemainingMode,
                        balance = state.calorieBalance,
                        activeProvider = state.activeProvider,
                        activeModel = state.activeModel,
                        onToggleRemaining = viewModel::setShowRemainingMode,
                        onClickAiBadge = onNavigateToSettings,
                        onClickBalance = onNavigateToSettings,
                        onOpenCoach = { onNavigateToCoach(state.selectedDateIso) },
                        onOpenInsights = onNavigateToInsights,
                    )
                }

                item {
                    QuickLogDock(
                        onCameraClick = { onNavigateToCapture(state.selectedDateIso) },
                        onBarcodeClick = { onNavigateToBarcodeCapture(state.selectedDateIso) },
                        onGalleryClick = openGallery,
                        onVoiceTextClick = { onNavigateToVoiceTextCapture(state.selectedDateIso) },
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
                        title = mealsSectionTitle,
                        subtitle = if (state.todayMeals.isNotEmpty()) "${state.todayMeals.size}" else null,
                        modifier = Modifier.padding(top = 2.dp),
                        trailing = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BrutalPill(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    borderColor = brutalSubtleBorderColor(),
                                    onClick = viewModel::openFavoritesSheet,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Repeat,
                                        contentDescription = "Quick Repeat",
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "Repeat",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }

                                BrutalPill(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    borderColor = brutalSubtleBorderColor(),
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
                                            modifier = Modifier.size(15.dp),
                                            tint = BrutalRed,
                                        )
                                    }
                                    Text(
                                        text = if (state.isSyncingMfp) "Syncing" else "Sync",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        },
                    )
                }

                if (state.todayMeals.isEmpty()) {
                    item {
                        EmptyMealsCard(
                            isToday = state.isViewingToday,
                            onCapture = { onNavigateToCapture(state.selectedDateIso) },
                            onRepeat = viewModel::openFavoritesSheet,
                        )
                    }
                } else {
                    items(
                        items = state.todayMeals,
                        key = { it.id },
                    ) { meal ->
                        MealLogItemCard(
                            meal = meal,
                            isFavorited = state.isFavorited(meal),
                            isRetrying = state.retryingMealId == meal.id,
                            isDeleting = state.deletingMealId == meal.id,
                            onUpdateMealSlot = { slot -> viewModel.updateMealSlot(meal.id, slot) },
                            onToggleFavorite = { viewModel.toggleFavorite(meal) },
                            onEdit = { viewModel.startEditMeal(meal) },
                            onRetry = { viewModel.retryMeal(meal.id) },
                            onRequestDelete = { viewModel.requestDeleteMeal(meal) },
                        )
                    }
                }
            }
        }
    }

    // Quick Repeat / Favorites Sheet
    if (state.showFavoritesSheet) {
        FavoritesSheet(
            targetDateIso = state.selectedDateIso,
            favorites = state.favorites,
            recentMeals = state.recentDistinctMeals,
            isLogging = state.isQuickLogging,
            onLogFavorite = viewModel::quickLogFavorite,
            onLogRecent = viewModel::quickLogRecent,
            onDeleteFavorite = viewModel::deleteFavorite,
            onDismiss = viewModel::dismissFavoritesSheet,
        )
    }

    // Delete Confirmation Dialog
    state.pendingDeleteMeal?.let { mealToDelete ->
        val isSynced = mealToDelete.status == SyncStatus.SYNCED
        AlertDialog(
            onDismissRequest = viewModel::cancelDeleteMeal,
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = "Delete meal?",
                    fontWeight = FontWeight.ExtraBold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${mealToDelete.mealName} (${mealToDelete.calories} kcal · ${mealToDelete.mealSlot})",
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (isSynced) {
                            "This will also remove it from your MyFitnessPal diary so it stays deleted on sync."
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
                    borderColor = BrutalInk,
                    shadowColor = BrutalInk,
                    shadowOffset = 2.dp,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelDeleteMeal) {
                    Text("Cancel", fontWeight = FontWeight.SemiBold)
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
private fun SevenDayDateStrip(
    selectedDateIso: String,
    onSelectDate: (String) -> Unit,
) {
    val today = remember { LocalDate.now() }
    val days = remember(today) {
        (0L..6L).map { offset -> today.minusDays(offset) }.reversed()
    }
    val scrollState = rememberScrollState()

    LaunchedEffect(Unit) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        days.forEach { date ->
            val iso = date.toString()
            val selected = iso == selectedDateIso
            val isToday = date == today
            val dayLabel = when {
                isToday -> "Today"
                date == today.minusDays(1) -> "Yest"
                else -> date.format(DateTimeFormatter.ofPattern("EEE"))
            }
            val numLabel = date.dayOfMonth.toString()

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (selected) BrutalInk else MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) BrutalInk else brutalSubtleBorderColor(),
                ),
                onClick = { onSelectDate(iso) },
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = dayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) {
                            if (isToday) BrutalRed else BrutalSlate
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(
                        text = numLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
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
            MaterialTheme.colorScheme.surface,
            BrutalPositive,
            MaterialTheme.colorScheme.onSurface,
            "MFP",
        )
        MfpConnectionState.EXPIRED -> Quad(
            BrutalRed,
            Color.White,
            Color.White,
            "MFP Expired",
        )
        MfpConnectionState.NOT_CONNECTED -> Quad(
            BrutalUmber,
            BrutalCanvas,
            Color.White,
            "Connect MFP",
        )
    }

    BrutalPill(
        containerColor = bgColor,
        borderColor = if (status.state == MfpConnectionState.CONNECTED) brutalSubtleBorderColor() else BrutalInk,
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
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

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

/**
 * Unified Swiss Neo-Brutalist Hero Card with Eaten / Left budget toggle.
 */
@Composable
private fun TodayDashboardCard(
    selectedDateIso: String,
    totals: DailyMacroTotals,
    goals: DailyMacroGoals,
    showRemainingMode: Boolean,
    balance: CalorieBalanceSummary,
    activeProvider: AiProvider,
    activeModel: String,
    onToggleRemaining: (Boolean) -> Unit,
    onClickAiBadge: () -> Unit,
    onClickBalance: () -> Unit,
    onOpenCoach: () -> Unit,
    onOpenInsights: () -> Unit,
) {
    val dateLabel = remember(selectedDateIso) {
        val parsed = runCatching { LocalDate.parse(selectedDateIso) }.getOrDefault(LocalDate.now())
        parsed.format(DateTimeFormatter.ofPattern("EEE, MMM d"))
    }
    val proteinKcal = (totals.proteinG * 4.0).coerceAtLeast(0.0)
    val carbsKcal = (totals.carbsG * 4.0).coerceAtLeast(0.0)
    val fatKcal = (totals.fatG * 9.0).coerceAtLeast(0.0)
    val totalMacroKcal = proteinKcal + carbsKcal + fatKcal

    val remainingCalories = goals.calories - totals.calories
    val remainingProtein = goals.proteinG - totals.proteinG.roundToInt()
    val remainingCarbs = goals.carbsG - totals.carbsG.roundToInt()
    val remainingFat = goals.fatG - totals.fatG.roundToInt()

    val heroDeltaColor = when {
        balance.isSurplus -> BrutalRed
        else -> BrutalCanvas
    }
    val stripNetColor = when {
        balance.isDeficit -> BrutalPositive
        balance.isSurplus -> BrutalRed
        else -> MaterialTheme.colorScheme.onSurface
    }

    BrutalCard(
        containerColor = MaterialTheme.colorScheme.surface,
        borderColor = brutalBorderColor(),
        shadowColor = BrutalInk,
        cornerRadius = 16.dp,
        borderWidth = 1.5.dp,
        shadowOffset = 4.dp,
        contentPadding = PaddingValues(0.dp),
    ) {
        // Upper Carbon Ink hero block
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(BrutalInk)
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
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
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = BrutalSlate,
                    )
                    // Compact Eaten | Left mode toggle
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFF282C2E),
                    ) {
                        Row(modifier = Modifier.padding(2.dp)) {
                            HeroModeChip(
                                label = "Eaten",
                                selected = !showRemainingMode,
                                onClick = { onToggleRemaining(false) },
                            )
                            HeroModeChip(
                                label = "Left",
                                selected = showRemainingMode,
                                onClick = { onToggleRemaining(true) },
                            )
                        }
                    }
                }
                Text(
                    text = "${activeProvider.shortName} · $activeModel",
                    style = MaterialTheme.typography.labelSmall,
                    color = BrutalSlate,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onClickAiBadge)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val primaryNumber = if (showRemainingMode) {
                            abs(remainingCalories).toString()
                        } else {
                            totals.calories.toString()
                        }
                        val primaryUnit = if (showRemainingMode) {
                            if (remainingCalories >= 0) "kcal left" else "kcal over"
                        } else {
                            "kcal"
                        }
                        Text(
                            text = primaryNumber,
                            style = MaterialTheme.typography.displaySmall,
                            color = if (showRemainingMode && remainingCalories < 0) BrutalRed else Color.White,
                        )
                        Text(
                            text = primaryUnit,
                            style = MaterialTheme.typography.titleSmall,
                            color = BrutalRed,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    Text(
                        text = "Goal ${goals.calories} kcal",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrutalSlate,
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = balance.formattedKgDelta(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = heroDeltaColor,
                    )
                    Text(
                        text = balance.weeklyPaceLabel(),
                        style = MaterialTheme.typography.labelSmall,
                        color = BrutalSlate,
                    )
                }
            }

            // Crisp 6dp flat segmented macro bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xFF2B2F31)),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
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

            // Clean typographic macro figures with goal progress
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                HeroMacroFigure(
                    label = "Protein",
                    value = if (showRemainingMode) formatRemainingGrams(remainingProtein) else "${totals.proteinG.roundToInt()}g",
                    goalHint = if (showRemainingMode) "of ${goals.proteinG}g" else "/ ${goals.proteinG}g",
                    dotColor = BrutalRed,
                    isOver = showRemainingMode && remainingProtein < 0,
                )
                HeroMacroFigure(
                    label = "Carbs",
                    value = if (showRemainingMode) formatRemainingGrams(remainingCarbs) else "${totals.carbsG.roundToInt()}g",
                    goalHint = if (showRemainingMode) "of ${goals.carbsG}g" else "/ ${goals.carbsG}g",
                    dotColor = BrutalCanvas,
                    isOver = showRemainingMode && remainingCarbs < 0,
                )
                HeroMacroFigure(
                    label = "Fat",
                    value = if (showRemainingMode) formatRemainingGrams(remainingFat) else "${totals.fatG.roundToInt()}g",
                    goalHint = if (showRemainingMode) "of ${goals.fatG}g" else "/ ${goals.fatG}g",
                    dotColor = BrutalUmber,
                    isOver = showRemainingMode && remainingFat < 0,
                )
            }
        }

        HorizontalDivider(thickness = 1.5.dp, color = brutalBorderColor())

        // Lower Balance Ledger Strip (tappable to configure Health Connect / manual burn / goals)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClickBalance)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LedgerStat(
                    label = "Spent",
                    value = "${balance.caloriesSpent}",
                    valueColor = MaterialTheme.colorScheme.onSurface,
                )
                LedgerStat(
                    label = "Eaten",
                    value = "${balance.caloriesConsumed}",
                    valueColor = MaterialTheme.colorScheme.onSurface,
                )
                LedgerStat(
                    label = "Net",
                    value = balance.formattedNetKcal(),
                    valueColor = stripNetColor,
                    alignment = Alignment.End,
                )
            }
            Text(
                text = "${balance.statusHeadline()} · ${balance.burnSource.label}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        HorizontalDivider(thickness = 1.dp, color = brutalSubtleBorderColor())

        // Split Action Ledger Strip: AI Macro Coach + Weekly Insights
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenCoach)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = BrutalRed,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Macro Coach",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
            VerticalDivider(
                thickness = 1.dp,
                color = brutalSubtleBorderColor(),
                modifier = Modifier.fillMaxHeight(),
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenInsights)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.BarChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Weekly Trends",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun HeroModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (selected) BrutalRed else Color.Transparent,
        onClick = onClick,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else BrutalSlate,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

private fun formatRemainingGrams(remaining: Int): String =
    if (remaining >= 0) "${remaining}g" else "+${abs(remaining)}g"

@Composable
private fun HeroMacroFigure(
    label: String,
    value: String,
    goalHint: String,
    dotColor: Color,
    isOver: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(dotColor),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = BrutalSlate,
            )
        }
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = if (isOver) BrutalRed else Color.White,
            )
            Text(
                text = goalHint,
                style = MaterialTheme.typography.labelSmall,
                color = BrutalSlate.copy(alpha = 0.75f),
                modifier = Modifier.padding(bottom = 1.dp),
            )
        }
    }
}

@Composable
private fun LedgerStat(
    label: String,
    value: String,
    valueColor: Color,
    alignment: Alignment.Horizontal = Alignment.Start,
) {
    Column(
        horizontalAlignment = alignment,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor,
        )
    }
}

@Composable
private fun QuickLogDock(
    onCameraClick: () -> Unit,
    onBarcodeClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onVoiceTextClick: () -> Unit,
) {
    BrutalCard(
        containerColor = MaterialTheme.colorScheme.surface,
        borderColor = brutalBorderColor(),
        cornerRadius = 14.dp,
        shadowOffset = 0.dp,
        contentPadding = PaddingValues(0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DockActionItem(
                icon = Icons.Rounded.CameraAlt,
                label = "Camera",
                iconTint = BrutalRed,
                onClick = onCameraClick,
                modifier = Modifier.weight(1f),
            )
            VerticalDivider(
                thickness = 1.dp,
                color = brutalSubtleBorderColor(),
                modifier = Modifier.fillMaxHeight().padding(vertical = 10.dp),
            )
            DockActionItem(
                icon = Icons.Rounded.QrCodeScanner,
                label = "Barcode",
                iconTint = MaterialTheme.colorScheme.onSurface,
                onClick = onBarcodeClick,
                modifier = Modifier.weight(1f),
            )
            VerticalDivider(
                thickness = 1.dp,
                color = brutalSubtleBorderColor(),
                modifier = Modifier.fillMaxHeight().padding(vertical = 10.dp),
            )
            DockActionItem(
                icon = Icons.Rounded.PhotoLibrary,
                label = "Gallery",
                iconTint = MaterialTheme.colorScheme.onSurface,
                onClick = onGalleryClick,
                modifier = Modifier.weight(1f),
            )
            VerticalDivider(
                thickness = 1.dp,
                color = brutalSubtleBorderColor(),
                modifier = Modifier.fillMaxHeight().padding(vertical = 10.dp),
            )
            DockActionItem(
                icon = Icons.Rounded.Mic,
                label = "Voice",
                iconTint = MaterialTheme.colorScheme.onSurface,
                onClick = onVoiceTextClick,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DockActionItem(
    icon: ImageVector,
    label: String,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = iconTint,
            modifier = Modifier.size(21.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Finish Quick Setup",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                TextButton(onClick = onOpenSetupGuide) {
                    Text("Guide", fontWeight = FontWeight.Bold)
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
                    text = if (hasAiKey) "AI configured ($providerName)" else "Add $providerName or Gemini/OpenAI/Claude key",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (hasAiKey) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (hasAiKey) "Done" else "Setup",
                    style = MaterialTheme.typography.labelMedium,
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
                    text = if (mfpConnected) "Done" else "Connect",
                    style = MaterialTheme.typography.labelMedium,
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
            MaterialTheme.colorScheme.surface
        },
        borderColor = if (showReloginAction) BrutalRed else brutalBorderColor(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            if (showReloginAction) {
                TextButton(onClick = onRelogin) {
                    Text("Sign in to MFP", fontWeight = FontWeight.Bold, color = BrutalRed)
                }
            }
            TextButton(onClick = onDismiss) {
                Text("Dismiss")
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
        borderColor = BrutalRed,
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
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "$pendingCount meal(s) waiting to sync to MyFitnessPal",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BrutalActionButton(
                    onClick = onRetryAll,
                    enabled = !isRetrying,
                    containerColor = BrutalRed,
                    contentColor = Color.White,
                    borderColor = BrutalInk,
                    shadowColor = BrutalInk,
                    shadowOffset = 2.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    if (isRetrying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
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
                    Text("Retry All", style = MaterialTheme.typography.labelMedium)
                }
                if (sessionExpired) {
                    TextButton(onClick = onOpenAuth) {
                        Text("Refresh MFP Login", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyMealsCard(
    isToday: Boolean,
    onCapture: () -> Unit,
    onRepeat: () -> Unit,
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
            Text(
                text = if (isToday) "No meals logged today yet" else "No meals logged on this day",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Snap a plate, scan a barcode, repeat a favorite, or describe a meal by voice.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BrutalActionButton(
                    onClick = onCapture,
                    containerColor = BrutalRed,
                    contentColor = Color.White,
                    borderColor = BrutalInk,
                    shadowColor = BrutalInk,
                    shadowOffset = 2.dp,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text("Snap Meal", fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onRepeat) {
                    Text("Quick Repeat", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun MealLogItemCard(
    meal: MealLogEntity,
    isFavorited: Boolean,
    isRetrying: Boolean,
    isDeleting: Boolean,
    onUpdateMealSlot: (MealSlot) -> Unit,
    onToggleFavorite: () -> Unit,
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
        borderColor = if (meal.status == SyncStatus.FAILED) BrutalRed else brutalSubtleBorderColor(),
        cornerRadius = 14.dp,
        borderWidth = 1.25.dp,
        shadowOffset = 0.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        onClick = if (!busy) onEdit else null,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Line 1: Meal name + bold calories
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = meal.mealName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "${meal.calories} kcal",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            // Line 2: Slot · time · macros
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = if (canQuickSwitchSlot) {
                            Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(enabled = !busy) { slotMenuExpanded = true }
                        } else {
                            Modifier
                        },
                    ) {
                        Text(
                            text = meal.mealSlot,
                            style = MaterialTheme.typography.labelMedium,
                            color = BrutalRed,
                        )
                        if (canQuickSwitchSlot) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowDropDown,
                                contentDescription = "Change meal slot",
                                tint = BrutalRed,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    if (canQuickSwitchSlot) {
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
                    text = "· $timeString · P ${meal.proteinG.roundToInt()}g · C ${meal.carbsG.roundToInt()}g · F ${meal.fatG.roundToInt()}g",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            if (meal.voiceTranscript.isNotBlank()) {
                Text(
                    text = "\"${meal.voiceTranscript}\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Line 3: Quiet status indicator on left, borderless Star / Edit / Delete on right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    val (dotColor, statusText) = when (meal.status) {
                        SyncStatus.SYNCED -> BrutalPositive to "Synced to MFP"
                        SyncStatus.QUEUED -> BrutalUmber to (meal.errorMessage ?: "Queued for MFP")
                        SyncStatus.FAILED -> BrutalRed to (meal.errorMessage ?: "Sync failed")
                    }
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (meal.status == SyncStatus.FAILED) BrutalRed else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    if (meal.status != SyncStatus.SYNCED) {
                        TextButton(
                            onClick = onRetry,
                            enabled = !busy,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        ) {
                            if (isRetrying) {
                                CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Retry", style = MaterialTheme.typography.labelMedium, color = BrutalRed)
                            }
                        }
                    }

                    IconButton(
                        onClick = onToggleFavorite,
                        enabled = !busy,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = if (isFavorited) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                            contentDescription = if (isFavorited) "Remove from Favorites" else "Save to Favorites",
                            tint = if (isFavorited) BrutalRed else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    IconButton(
                        onClick = onEdit,
                        enabled = !busy,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit meal",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    IconButton(
                        onClick = onRequestDelete,
                        enabled = !busy,
                        modifier = Modifier.size(34.dp),
                    ) {
                        if (isDeleting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = BrutalRed,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete meal",
                                tint = BrutalRed.copy(alpha = 0.85f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
