package com.snapmacro.ui.insights

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MonitorWeight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.snapmacro.data.health.HealthConnectAvailability
import com.snapmacro.data.health.WeightDataPoint
import com.snapmacro.domain.model.DailyInsightPoint
import com.snapmacro.domain.model.WeeklyInsightsSummary
import com.snapmacro.ui.components.BrutalActionButton
import com.snapmacro.ui.components.BrutalCard
import com.snapmacro.ui.components.brutalBorderColor
import com.snapmacro.ui.components.brutalSubtleBorderColor
import com.snapmacro.ui.theme.BrutalInk
import com.snapmacro.ui.theme.BrutalPositive
import com.snapmacro.ui.theme.BrutalRed
import com.snapmacro.ui.theme.BrutalUmber
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(
    viewModel: InsightsViewModel,
    onNavigateBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val weightPermissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) {
        viewModel.onHealthPermissionsResult()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Insights",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    RangeTogglePill(
                        selectedDays = state.rangeDays,
                        onSelect = viewModel::setRangeDays,
                    )
                    IconButton(
                        onClick = { viewModel.refreshData(syncMfp = true) },
                        enabled = !state.isLoadingRemote,
                    ) {
                        if (state.isLoadingRemote) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh insights",
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        val summary = state.summary
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            state.bannerMessage?.let { msg ->
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, brutalSubtleBorderColor()),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = viewModel::dismissBanner),
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            if (summary != null) {
                item {
                    WeeklyHeroCard(summary = summary)
                }

                item {
                    DailyCaloriesBarChartCard(
                        summary = summary,
                        selectedDayIso = state.selectedDayIso,
                        onSelectDay = viewModel::selectDay,
                    )
                }

                item {
                    MacroAveragesCard(summary = summary)
                }

                item {
                    WeightCorrelationCard(
                        summary = summary,
                        hcAvailability = state.hcStatus.availability,
                        hasWeightPermission = state.hcStatus.hasWeightPermission,
                        onRequestWeightPermission = {
                            weightPermissionLauncher.launch(viewModel.weightPermissionsToRequest())
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RangeTogglePill(
    selectedDays: Int,
    onSelect: (Int) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.2.dp, brutalBorderColor()),
        modifier = Modifier.padding(end = 4.dp),
    ) {
        Row(modifier = Modifier.padding(2.dp)) {
            listOf(7, 14).forEach { days ->
                val selected = selectedDays == days
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) BrutalInk else Color.Transparent,
                    modifier = Modifier.clickable { onSelect(days) },
                ) {
                    Text(
                        text = "${days}D",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WeeklyHeroCard(summary: WeeklyInsightsSummary) {
    val isDeficit = summary.totalNetCalories <= 0
    val netSign = if (summary.totalNetCalories > 0) "+" else ""
    val projectedSign = if (summary.projectedWeightDeltaKg > 0.005) "+" else ""
    val deltaColor = if (summary.loggedDaysCount == 0) {
        Color.White.copy(alpha = 0.7f)
    } else if (isDeficit) {
        Color(0xFF4ADE80)
    } else {
        Color(0xFFF87171)
    }

    BrutalCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = BrutalInk,
        borderColor = BrutalInk,
        shadowOffset = 4.dp,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Last ${summary.rangeDays} days balance",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.72f),
                    fontWeight = FontWeight.SemiBold,
                )
                if (summary.currentStreakDays > 0) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = BrutalRed,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocalFireDepartment,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "${summary.currentStreakDays}d streak",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = if (summary.loggedDaysCount == 0) {
                            "No logs yet"
                        } else {
                            "$netSign${summary.totalNetCalories} kcal"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                    )
                    Text(
                        text = if (summary.loggedDaysCount == 0) {
                            "Log meals to track your weekly balance"
                        } else {
                            val kgStr = String.format(Locale.US, "%s%.2f kg", projectedSign, summary.projectedWeightDeltaKg)
                            "≈ $kgStr est. from ${summary.loggedDaysCount} logged day${if (summary.loggedDaysCount == 1) "" else "s"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = deltaColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                HeroStatBlock(
                    label = "Avg intake",
                    value = if (summary.loggedDaysCount > 0) "${summary.avgCaloriesEaten} kcal" else "—",
                )
                HeroStatBlock(
                    label = "Daily goal",
                    value = "${summary.calorieGoal} kcal",
                )
                HeroStatBlock(
                    label = "Logged",
                    value = "${summary.loggedDaysCount}/${summary.rangeDays}d",
                )
            }
        }
    }
}

@Composable
private fun HeroStatBlock(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.6f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

@Composable
private fun DailyCaloriesBarChartCard(
    summary: WeeklyInsightsSummary,
    selectedDayIso: String?,
    onSelectDay: (String) -> Unit,
) {
    val selectedDay = summary.days.firstOrNull { it.dateIso == selectedDayIso }
        ?: summary.days.lastOrNull()
    val maxChartKcal = max(
        summary.calorieGoal,
        summary.days.maxOfOrNull { it.caloriesEaten } ?: 0,
    ).coerceAtLeast(1000)
    val chartCeiling = (maxChartKcal * 1.15f)
    val barDefaultColor = MaterialTheme.colorScheme.onSurface
    val emptyBarColor = MaterialTheme.colorScheme.surfaceVariant
    val goalLineColor = BrutalUmber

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
                    text = "Daily Calories vs. Goal",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Goal ${summary.calorieGoal} kcal",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            // Interactive Bar Chart
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp),
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 6.dp, bottom = 4.dp),
                ) {
                    val goalY = size.height * (1f - (summary.calorieGoal / chartCeiling).coerceIn(0f, 1f))
                    drawLine(
                        color = goalLineColor.copy(alpha = 0.55f),
                        start = Offset(0f, goalY),
                        end = Offset(size.width, goalY),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 6.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (summary.days.size > 7) 4.dp else 8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    summary.days.forEach { day ->
                        val isSelected = day.dateIso == selectedDay?.dateIso
                        val ratio = (day.caloriesEaten / chartCeiling).coerceIn(0f, 1f)
                        val barColor = when {
                            !day.isLogged -> emptyBarColor
                            day.isOverGoal -> BrutalRed
                            isSelected -> BrutalInk
                            else -> barDefaultColor.copy(alpha = 0.72f)
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clickable { onSelectDay(day.dateIso) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                val minBarFraction = if (day.isLogged) 0.08f else 0.04f
                                val barFraction = max(ratio, minBarFraction)
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth(if (summary.days.size > 7) 0.85f else 0.68f)
                                        .fillMaxSize(),
                                ) {
                                    val barHeight = size.height * barFraction
                                    val topY = size.height - barHeight
                                    drawRoundRect(
                                        color = barColor,
                                        topLeft = Offset(0f, topY),
                                        size = Size(size.width, barHeight),
                                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                                    )
                                    if (isSelected && day.isLogged) {
                                        drawRoundRect(
                                            color = BrutalRed,
                                            topLeft = Offset(0f, topY),
                                            size = Size(size.width, 3.dp.toPx()),
                                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Day labels row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (summary.days.size > 7) 4.dp else 8.dp),
            ) {
                summary.days.forEachIndexed { idx, day ->
                    val isSelected = day.dateIso == selectedDay?.dateIso
                    val showLabel = summary.days.size <= 7 || idx % 2 == 0 || idx == summary.days.lastIndex
                    Text(
                        text = if (showLabel) {
                            if (summary.days.size <= 7) day.shortDayLabel else day.shortDateLabel.takeLast(2).trim()
                        } else {
                            ""
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Black else FontWeight.Medium,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelectDay(day.dateIso) },
                    )
                }
            }

            // Selected Day Inspector Strip
            if (selectedDay != null) {
                SelectedDayDetailStrip(day = selectedDay)
            }
        }
    }
}

@Composable
private fun SelectedDayDetailStrip(day: DailyInsightPoint) {
    val netSign = if (day.netCalories > 0) "+" else ""
    val netColor = if (day.netCalories <= 0) BrutalPositive else BrutalRed

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, brutalSubtleBorderColor()),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${day.shortDayLabel}, ${day.shortDateLabel}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (day.isLogged) {
                    Text(
                        text = "$netSign${day.netCalories} net",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = netColor,
                    )
                } else {
                    Text(
                        text = "No meals logged",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (day.isLogged) {
                Text(
                    text = "${day.caloriesEaten} eaten • ${day.caloriesBurned} burn • " +
                        "P ${day.proteinG.roundToInt()}g · C ${day.carbsG.roundToInt()}g · F ${day.fatG.roundToInt()}g",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MacroAveragesCard(summary: WeeklyInsightsSummary) {
    BrutalCard(
        modifier = Modifier.fillMaxWidth(),
        shadowOffset = 0.dp,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Average Daily Macros",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )

            MacroProgressRow(
                label = "Protein",
                actualG = summary.avgProteinG,
                goalG = summary.proteinGoalG,
                accentColor = BrutalInk,
            )
            MacroProgressRow(
                label = "Carbs",
                actualG = summary.avgCarbsG,
                goalG = summary.carbsGoalG,
                accentColor = BrutalUmber,
            )
            MacroProgressRow(
                label = "Fat",
                actualG = summary.avgFatG,
                goalG = summary.fatGoalG,
                accentColor = BrutalRed,
            )
        }
    }
}

@Composable
private fun MacroProgressRow(
    label: String,
    actualG: Int,
    goalG: Int,
    accentColor: Color,
) {
    val safeGoal = goalG.coerceAtLeast(1)
    val pct = ((actualG.toDouble() / safeGoal) * 100).roundToInt()
    val progress = (actualG.toFloat() / safeGoal.toFloat()).coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${actualG}g / ${goalG}g  ($pct%)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(accentColor),
            )
        }
    }
}

@Composable
private fun WeightCorrelationCard(
    summary: WeeklyInsightsSummary,
    hcAvailability: HealthConnectAvailability,
    hasWeightPermission: Boolean,
    onRequestWeightPermission: () -> Unit,
) {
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MonitorWeight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Weight vs. Calorie Balance",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                summary.latestWeightKg?.let { latest ->
                    Text(
                        text = String.format(Locale.US, "%.1f kg", latest),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Black,
                    )
                }
            }

            when {
                hcAvailability != HealthConnectAvailability.AVAILABLE -> {
                    Text(
                        text = "Health Connect is unavailable on this device. Install Health Connect to plot scale weight against your calorie balance.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                !hasWeightPermission -> {
                    Text(
                        text = "Grant read-only Weight access in Health Connect to compare your real scale trend with your predicted weekly deficit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    BrutalActionButton(
                        onClick = onRequestWeightPermission,
                        containerColor = BrutalInk,
                        contentColor = Color.White,
                        borderColor = BrutalInk,
                        shadowOffset = 2.dp,
                        cornerRadius = 10.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "Connect Weight in Health Connect",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                summary.weightPoints.isEmpty() -> {
                    Text(
                        text = "Connected to Health Connect, but no weigh-ins were found in the last 30 days. Weigh-ins synced from your smart scale or MyFitnessPal will show up here automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                summary.weightPoints.size == 1 -> {
                    val only = summary.weightPoints.first()
                    Text(
                        text = "Latest weigh-in: ${String.format(Locale.US, "%.1f kg", only.weightKg)} on ${only.dateIso}. Log one more weigh-in to see your trend line.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                else -> {
                    WeightLineChart(points = summary.weightPoints)

                    val actualDelta = summary.weightDeltaKg ?: 0.0
                    val actualSign = if (actualDelta > 0.005) "+" else ""
                    val predSign = if (summary.projectedWeightDeltaKg > 0.005) "+" else ""

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.weight(1f),
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "Actual scale delta",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = String.format(Locale.US, "%s%.2f kg", actualSign, actualDelta),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Black,
                                    color = if (actualDelta <= 0.0) BrutalPositive else BrutalRed,
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.weight(1f),
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "Calorie-predicted",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = String.format(Locale.US, "%s%.2f kg", predSign, summary.projectedWeightDeltaKg),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Black,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeightLineChart(points: List<WeightDataPoint>) {
    val minKg = points.minOf { it.weightKg }
    val maxKg = points.maxOf { it.weightKg }
    val span = max(0.6, maxKg - minKg)
    val paddedMin = minKg - span * 0.15
    val paddedMax = maxKg + span * 0.15
    val lineColor = MaterialTheme.colorScheme.onSurface
    val dotFill = BrutalRed

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = String.format(Locale.US, "High %.1f kg", maxKg),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = String.format(Locale.US, "Low %.1f kg", minKg),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            val count = points.size
            if (count < 2) return@Canvas
            val stepX = size.width / (count - 1).toFloat()
            val coords = points.mapIndexed { idx, pt ->
                val x = idx * stepX
                val normY = ((pt.weightKg - paddedMin) / (paddedMax - paddedMin)).toFloat().coerceIn(0f, 1f)
                val y = size.height * (1f - normY)
                Offset(x, y)
            }

            val path = Path().apply {
                moveTo(coords.first().x, coords.first().y)
                for (i in 1 until coords.size) {
                    lineTo(coords[i].x, coords[i].y)
                }
            }

            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            coords.forEachIndexed { idx, pt ->
                drawCircle(
                    color = if (idx == coords.lastIndex) dotFill else lineColor,
                    radius = if (idx == coords.lastIndex) 5.dp.toPx() else 3.5.dp.toPx(),
                    center = pt,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = points.first().dateIso.takeLast(5),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${points.size} weigh-ins",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = points.last().dateIso.takeLast(5),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
