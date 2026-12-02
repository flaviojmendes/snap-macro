package com.snapmacro.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.snapmacro.MainActivity
import com.snapmacro.SnapMacroApp
import com.snapmacro.data.health.HealthConnectRepository
import com.snapmacro.data.local.SecurePreferences
import com.snapmacro.data.local.SnapMacroDatabase
import com.snapmacro.domain.model.BurnSource
import com.snapmacro.domain.model.CalorieBalanceSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

class CalorieBalanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, EXPANDED_SIZE)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val summary = loadTodayBalance(context)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        provideContent {
            val size = LocalSize.current
            if (size.height < 115.dp || size.width < 200.dp) {
                CompactBalanceLayout(summary = summary, openAppIntent = openAppIntent)
            } else {
                ExpandedBalanceLayout(summary = summary, openAppIntent = openAppIntent)
            }
        }
    }

    private suspend fun loadTodayBalance(context: Context): CalorieBalanceSummary =
        withContext(Dispatchers.IO) {
            runCatching {
                val todayIso = LocalDate.now().toString()
                val app = context.applicationContext as? SnapMacroApp
                // Pull latest meals from MyFitnessPal before aggregating today's consumed calories
                runCatching {
                    withTimeoutOrNull(6_000L) {
                        app?.mealRepository?.syncTodayFromMfp(
                            dateIso = todayIso,
                            refreshWidgets = false,
                        )
                    }
                }
                val dao = app?.database?.mealLogDao()
                    ?: SnapMacroDatabase.getInstance(context).mealLogDao()
                val localConsumed = dao.getMealsForDateOnce(todayIso)
                    .sumOf { it.calories }
                val hcRepo = app?.healthConnectRepository
                    ?: HealthConnectRepository(
                        appContext = context.applicationContext,
                        settingsStore = SecurePreferences(context.applicationContext),
                    )
                hcRepo.computeTodayBalance(
                    localConsumedKcal = localConsumed,
                    tryLiveHealthConnect = true,
                )
            }.getOrElse {
                CalorieBalanceSummary(
                    caloriesSpent = 2200,
                    caloriesConsumed = 0,
                    burnSource = BurnSource.MANUAL_ESTIMATE,
                )
            }
        }

    @Composable
    private fun CompactBalanceLayout(
        summary: CalorieBalanceSummary,
        openAppIntent: Intent,
    ) {
        val accent = deltaAccentColor(summary)
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(14.dp)
                .background(ColorProvider(Color(0xFF17191A)))
                .clickable(actionStartActivity(openAppIntent))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "BITELOG • ${summary.burnSource.label.uppercase()}",
                    style = TextStyle(
                        color = ColorProvider(Color(0xFFC2C9C9)),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Text(
                    text = summary.formattedKgDelta(),
                    style = TextStyle(
                        color = ColorProvider(accent),
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Text(
                    text = "${summary.caloriesSpent} out • ${summary.caloriesConsumed} in",
                    style = TextStyle(
                        color = ColorProvider(Color(0xFFD3DADA)),
                        fontSize = 11.sp,
                    ),
                )
            }
            Spacer(modifier = GlanceModifier.width(8.dp))
            Box(
                modifier = GlanceModifier
                    .cornerRadius(10.dp)
                    .background(ColorProvider(Color(0xFFE93A3C)))
                    .clickable(actionRunCallback<RefreshCalorieBalanceAction>())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "↻",
                    style = TextStyle(
                        color = ColorProvider(Color.White),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }
    }

    @Composable
    private fun ExpandedBalanceLayout(
        summary: CalorieBalanceSummary,
        openAppIntent: Intent,
    ) {
        val accent = deltaAccentColor(summary)
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(16.dp)
                .background(ColorProvider(Color(0xFF17191A)))
                .clickable(actionStartActivity(openAppIntent))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "BITELOG BALANCE",
                    style = TextStyle(
                        color = ColorProvider(Color(0xFFE93A3C)),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    modifier = GlanceModifier.defaultWeight(),
                )
                Text(
                    text = summary.burnSource.label.uppercase(),
                    style = TextStyle(
                        color = ColorProvider(Color(0xFFC2C9C9)),
                        fontSize = 10.sp,
                    ),
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
                Box(
                    modifier = GlanceModifier
                        .cornerRadius(8.dp)
                        .background(ColorProvider(Color(0xFF5D4B4E)))
                        .clickable(actionRunCallback<RefreshCalorieBalanceAction>())
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "↻",
                        style = TextStyle(
                            color = ColorProvider(Color.White),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
            }

            Spacer(modifier = GlanceModifier.height(6.dp))

            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = summary.formattedKgDelta(),
                    style = TextStyle(
                        color = ColorProvider(accent),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Spacer(modifier = GlanceModifier.width(10.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = summary.statusHeadline(),
                        style = TextStyle(
                            color = ColorProvider(Color.White),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    Text(
                        text = summary.weeklyPaceLabel(),
                        style = TextStyle(
                            color = ColorProvider(Color(0xFFC2C9C9)),
                            fontSize = 10.sp,
                        ),
                    )
                }
            }

            Spacer(modifier = GlanceModifier.height(10.dp))

            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BalanceStatPill(
                    label = "SPENT",
                    value = "${summary.caloriesSpent}",
                    accent = Color(0xFFD3DADA),
                    modifier = GlanceModifier.defaultWeight(),
                )
                Spacer(modifier = GlanceModifier.width(6.dp))
                BalanceStatPill(
                    label = "EATEN",
                    value = "${summary.caloriesConsumed}",
                    accent = Color(0xFFE93A3C),
                    modifier = GlanceModifier.defaultWeight(),
                )
                Spacer(modifier = GlanceModifier.width(6.dp))
                BalanceStatPill(
                    label = "NET",
                    value = summary.formattedNetKcal().removeSuffix(" kcal"),
                    accent = accent,
                    modifier = GlanceModifier.defaultWeight(),
                )
            }
        }
    }

    @Composable
    private fun BalanceStatPill(
        label: String,
        value: String,
        accent: Color,
        modifier: GlanceModifier = GlanceModifier,
    ) {
        Column(
            modifier = modifier
                .cornerRadius(8.dp)
                .background(ColorProvider(Color(0xFF26292B)))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = TextStyle(
                    color = ColorProvider(Color(0xFFC2C9C9)),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Text(
                text = value,
                style = TextStyle(
                    color = ColorProvider(accent),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
    }

    private fun deltaAccentColor(summary: CalorieBalanceSummary): Color = when {
        summary.isDeficit -> Color(0xFFD3DADA)
        summary.isSurplus -> Color(0xFFE93A3C)
        else -> Color.White
    }

    companion object {
        private val COMPACT_SIZE = DpSize(160.dp, 72.dp)
        private val EXPANDED_SIZE = DpSize(240.dp, 128.dp)
    }
}

class RefreshCalorieBalanceAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        CalorieBalanceWidget().updateAll(context)
        runCatching { SnapMacroWidget().updateAll(context) }
    }
}

class CalorieBalanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CalorieBalanceWidget()
}
