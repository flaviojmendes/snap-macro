package com.snapmacro.ui.coach

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapmacro.data.remote.AiMacroCoachService
import com.snapmacro.domain.model.MacroCoachRecommendation
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.RemainingMacroBudget
import com.snapmacro.ui.components.BrutalActionButton
import com.snapmacro.ui.components.BrutalCard
import com.snapmacro.ui.components.brutalBorderColor
import com.snapmacro.ui.components.brutalSubtleBorderColor
import com.snapmacro.ui.theme.BrutalInk
import com.snapmacro.ui.theme.BrutalPositive
import com.snapmacro.ui.theme.BrutalRed
import com.snapmacro.ui.theme.BrutalUmber
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MacroCoachScreen(
    viewModel: MacroCoachViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToSettings: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(AiMacroCoachService.MAX_OPTION_IMAGES)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addPhotoUris(context, uris)
        }
    }

    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            viewModel.addPhotoUris(context, listOf(uri))
        }
    }

    fun launchCameraOptionPhoto() {
        val dir = File(context.cacheDir, "coach_photos").apply { mkdirs() }
        val file = File(dir, "option_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingCameraUri = uri
        takePhotoLauncher.launch(uri)
    }

    val dateBadge = remember(state.targetDateIso) {
        val today = LocalDate.now()
        val parsed = runCatching { LocalDate.parse(state.targetDateIso) }.getOrDefault(today)
        when (parsed) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> parsed.format(DateTimeFormatter.ofPattern("MMM d"))
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Macro Coach",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                        )
                        Text(
                            text = "${state.activeProvider.shortName} • $dateBadge",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Live Remaining Budget Hero Card
            item {
                RemainingBudgetHeroCard(budget = state.budget)
            }

            // Missing AI key banner
            if (!state.hasAiKey) {
                item {
                    BrutalCard(
                        modifier = Modifier.fillMaxWidth(),
                        shadowOffset = 0.dp,
                        cornerRadius = 14.dp,
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Add an AI API key in Settings to use Macro Coach.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = BrutalInk,
                                modifier = Modifier.clickable(onClick = onNavigateToSettings),
                            ) {
                                Text(
                                    text = "Settings",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Option Photos + Prompt Composer Card
            item {
                CoachComposerCard(
                    optionPhotos = state.optionPhotos,
                    promptText = state.promptText,
                    selectedMealSlot = state.selectedMealSlot,
                    isLoading = state.isLoading,
                    hasAiKey = state.hasAiKey,
                    onPromptChange = viewModel::updatePrompt,
                    onQuickChip = viewModel::applyQuickChip,
                    onSelectSlot = viewModel::selectMealSlot,
                    onTakePhoto = ::launchCameraOptionPhoto,
                    onPickPhotos = {
                        multiPhotoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onRemovePhoto = viewModel::removePhoto,
                    onAskCoach = viewModel::askCoach,
                )
            }

            // Banner / Error feedback
            state.bannerMessage?.let { msg ->
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BrutalPositive.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, BrutalPositive.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = viewModel::dismissBanner),
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            state.errorMessage?.let { err ->
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BrutalRed.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, BrutalRed.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = BrutalRed,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            // AI Coach Summary + Ranked Picks
            val coachResponse = state.response
            if (coachResponse != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.2.dp, brutalBorderColor()),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = BrutalRed,
                                modifier = Modifier.size(18.dp).padding(top = 2.dp),
                            )
                            Text(
                                text = coachResponse.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                items(
                    items = coachResponse.recommendations,
                    key = { "${it.rank}_${it.mealName}" },
                ) { rec ->
                    RecommendationCard(
                        rec = rec,
                        isLogged = rec.rank in state.loggedRanks,
                        isLogging = state.loggingRank == rec.rank,
                        onLog = { viewModel.logRecommendation(rec) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RemainingBudgetHeroCard(budget: RemainingMacroBudget) {
    val headlineText = if (budget.caloriesLeft >= 0) {
        "${budget.caloriesLeft} kcal left"
    } else {
        "${abs(budget.caloriesLeft)} kcal over goal"
    }
    val headlineColor = if (budget.caloriesLeft >= 0) Color.White else Color(0xFFF87171)

    BrutalCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BrutalInk,
        borderColor = BrutalInk,
        shadowOffset = 4.dp,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Remaining budget",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.72f),
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "${budget.caloriesEaten} / ${budget.calorieGoal} kcal",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                )
            }

            Text(
                text = headlineText,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                color = headlineColor,
            )

            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BudgetMacroStat(label = "Protein left", value = "${budget.proteinLeftG.roundToInt()}g")
                BudgetMacroStat(label = "Carbs left", value = "${budget.carbsLeftG.roundToInt()}g")
                BudgetMacroStat(label = "Fat left", value = "${budget.fatLeftG.roundToInt()}g")
            }
        }
    }
}

@Composable
private fun BudgetMacroStat(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.6f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

@Composable
private fun CoachComposerCard(
    optionPhotos: List<CoachOptionPhoto>,
    promptText: String,
    selectedMealSlot: MealSlot?,
    isLoading: Boolean,
    hasAiKey: Boolean,
    onPromptChange: (String) -> Unit,
    onQuickChip: (String) -> Unit,
    onSelectSlot: (MealSlot?) -> Unit,
    onTakePhoto: () -> Unit,
    onPickPhotos: () -> Unit,
    onRemovePhoto: (Long) -> Unit,
    onAskCoach: () -> Unit,
) {
    val quickChips = remember(optionPhotos.isNotEmpty()) {
        if (optionPhotos.isNotEmpty()) {
            listOf("Best pick from photos", "High protein", "Lowest calorie", "Most filling")
        } else {
            listOf("High protein", "Quick 5-min", "Light & filling", "Sweet tooth")
        }
    }

    BrutalCard(
        modifier = Modifier.fillMaxWidth(),
        shadowOffset = 0.dp,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Send photos of options (optional)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${optionPhotos.size}/${AiMacroCoachService.MAX_OPTION_IMAGES}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Text(
                text = "Snap a restaurant menu, your fridge, or 2–4 food choices side-by-side and I'll pick the best macro fit.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Photo action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, brutalSubtleBorderColor()),
                    modifier = Modifier
                        .weight(1f)
                        .clickable(enabled = !isLoading && optionPhotos.size < AiMacroCoachService.MAX_OPTION_IMAGES) {
                            onTakePhoto()
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Take Photo",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, brutalSubtleBorderColor()),
                    modifier = Modifier
                        .weight(1f)
                        .clickable(enabled = !isLoading && optionPhotos.size < AiMacroCoachService.MAX_OPTION_IMAGES) {
                            onPickPhotos()
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Gallery",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            // Attached option thumbnails
            if (optionPhotos.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    optionPhotos.forEachIndexed { idx, photo ->
                        Box(
                            modifier = Modifier
                                .size(86.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            photo.previewBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Option ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = BrutalInk.copy(alpha = 0.8f),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(4.dp),
                            ) {
                                Text(
                                    text = "#${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = BrutalInk.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(22.dp)
                                    .clickable(enabled = !isLoading) { onRemovePhoto(photo.id) },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove photo",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Optional preferences text field
            OutlinedTextField(
                value = promptText,
                onValueChange = onPromptChange,
                enabled = !isLoading,
                placeholder = {
                    Text(
                        text = if (optionPhotos.isNotEmpty()) {
                            "Optional note: e.g. \"Pick the best dinner from this menu\""
                        } else {
                            "What are you in the mood for? (optional)"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            // Quick preference chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickChips.forEach { chip ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, brutalSubtleBorderColor()),
                        modifier = Modifier.clickable(enabled = !isLoading) { onQuickChip(chip) },
                    ) {
                        Text(
                            text = chip,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // Target meal slot strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SlotFilterPill(
                    label = "Auto slot",
                    selected = selectedMealSlot == null,
                    onClick = { onSelectSlot(null) },
                )
                MealSlot.entries.forEach { slot ->
                    SlotFilterPill(
                        label = slot.displayName,
                        selected = selectedMealSlot == slot,
                        onClick = { onSelectSlot(slot) },
                    )
                }
            }

            // Primary CTA
            val ctaLabel = when {
                isLoading -> "Analyzing your macros..."
                optionPhotos.size > 1 -> "Compare ${optionPhotos.size} Options"
                optionPhotos.size == 1 -> "Analyze Option Photo"
                else -> "What Should I Eat?"
            }

            BrutalActionButton(
                onClick = onAskCoach,
                enabled = !isLoading && hasAiKey,
                containerColor = BrutalRed,
                contentColor = Color.White,
                borderColor = BrutalInk,
                shadowColor = BrutalInk,
                shadowOffset = 3.dp,
                cornerRadius = 12.dp,
                contentPadding = PaddingValues(vertical = 13.dp, horizontal = 16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                } else {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = ctaLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun SlotFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) BrutalInk else Color.Transparent,
        border = BorderStroke(1.dp, if (selected) BrutalInk else brutalSubtleBorderColor()),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun RecommendationCard(
    rec: MacroCoachRecommendation,
    isLogged: Boolean,
    isLogging: Boolean,
    onLog: () -> Unit,
) {
    val isTopPick = rec.rank == 1

    BrutalCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = if (isTopPick) BrutalInk else brutalSubtleBorderColor(),
        shadowOffset = if (isTopPick) 3.dp else 0.dp,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isTopPick) BrutalRed else BrutalInk,
                    ) {
                        Text(
                            text = "#${rec.rank} ${rec.badge}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                    Text(
                        text = rec.resolvedMealSlot().displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    text = "${rec.calories} kcal",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                )
            }

            Text(
                text = rec.mealName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = "P ${rec.proteinG.roundToInt()}g  •  C ${rec.carbsG.roundToInt()}g  •  F ${rec.fatG.roundToInt()}g",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (rec.whyItFits.isNotBlank()) {
                Text(
                    text = rec.whyItFits,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (rec.portionTip.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TipsAndUpdates,
                            contentDescription = null,
                            tint = BrutalUmber,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = rec.portionTip,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        isLogged -> BrutalPositive
                        isTopPick -> BrutalInk
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isLogged) BrutalPositive else brutalBorderColor(),
                    ),
                    modifier = Modifier.clickable(enabled = !isLogged && !isLogging, onClick = onLog),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        when {
                            isLogging -> CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = if (isTopPick) Color.White else MaterialTheme.colorScheme.onSurface,
                            )
                            isLogged -> Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            else -> Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = if (isTopPick) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = when {
                                isLogged -> "Logged"
                                isLogging -> "Logging..."
                                else -> "Log This"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isLogged || isTopPick) Color.White else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}
