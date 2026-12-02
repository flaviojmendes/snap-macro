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
import androidx.glance.GlanceTheme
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
import com.snapmacro.data.local.SnapMacroDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import kotlin.math.roundToInt

data class WidgetDailyTotals(
    val calories: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    val mealCount: Int,
)

class SnapMacroWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, EXPANDED_SIZE)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val totals = withContext(Dispatchers.IO) {
            runCatching {
                val todayIso = LocalDate.now().toString()
                val app = context.applicationContext as? SnapMacroApp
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
                val meals = dao.getMealsForDateOnce(todayIso)
                WidgetDailyTotals(
                    calories = meals.sumOf { it.calories },
                    proteinG = meals.sumOf { it.proteinG }.roundToInt(),
                    carbsG = meals.sumOf { it.carbsG }.roundToInt(),
                    fatG = meals.sumOf { it.fatG }.roundToInt(),
                    mealCount = meals.size,
                )
            }.getOrDefault(
                WidgetDailyTotals(calories = 0, proteinG = 0, carbsG = 0, fatG = 0, mealCount = 0)
            )
        }

        val quickCaptureIntent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_QUICK_CAPTURE
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        provideContent {
            GlanceTheme {
                WidgetContent(
                    totals = totals,
                    quickCaptureIntent = quickCaptureIntent,
                )
            }
        }
    }

    @Composable
    private fun WidgetContent(
        totals: WidgetDailyTotals,
        quickCaptureIntent: Intent,
    ) {
        val size = LocalSize.current
        val isExpanded = size.height >= EXPANDED_SIZE.height

        if (isExpanded) {
            ExpandedWidgetLayout(totals, quickCaptureIntent)
        } else {
            CompactWidgetLayout(totals, quickCaptureIntent)
        }
    }

    @Composable
    private fun CompactWidgetLayout(
        totals: WidgetDailyTotals,
        quickCaptureIntent: Intent,
    ) {
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(20.dp)
                .background(ColorProvider(Color(0xFF0F766E)))
                .clickable(actionStartActivity(quickCaptureIntent))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = GlanceModifier.defaultWeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "BiteLog",
                    style = TextStyle(
                        color = ColorProvider(Color(0xFFCCFBF1)),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
                Text(
                    text = "${totals.calories} kcal today",
                    style = TextStyle(
                        color = ColorProvider(Color.White),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
            Spacer(modifier = GlanceModifier.width(8.dp))
            Box(
                modifier = GlanceModifier
                    .cornerRadius(14.dp)
                    .background(ColorProvider(Color(0xFF34D399)))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Snap",
                    style = TextStyle(
                        color = ColorProvider(Color(0xFF064E3B)),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }
    }

    @Composable
    private fun ExpandedWidgetLayout(
        totals: WidgetDailyTotals,
        quickCaptureIntent: Intent,
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(22.dp)
                .background(ColorProvider(Color(0xFF0F172A)))
                .clickable(actionStartActivity(quickCaptureIntent))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "BiteLog",
                    style = TextStyle(
                        color = ColorProvider(Color(0xFF34D399)),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    modifier = GlanceModifier.defaultWeight(),
                )
                Text(
                    text = "${totals.mealCount} meals",
                    style = TextStyle(
                        color = ColorProvider(Color(0xFF94A3B8)),
                        fontSize = 11.sp,
                    ),
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
                Box(
                    modifier = GlanceModifier
                        .cornerRadius(10.dp)
                        .background(ColorProvider(Color(0xFF1E293B)))
                        .clickable(actionRunCallback<RefreshSnapMacroWidgetAction>())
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

            Text(
                text = "${totals.calories} kcal",
                style = TextStyle(
                    color = ColorProvider(Color.White),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )

            Spacer(modifier = GlanceModifier.height(4.dp))

            Text(
                text = "P ${totals.proteinG}g  •  C ${totals.carbsG}g  •  F ${totals.fatG}g",
                style = TextStyle(
                    color = ColorProvider(Color(0xFFCBD5E1)),
                    fontSize = 11.sp,
                ),
            )

            Spacer(modifier = GlanceModifier.height(10.dp))

            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .cornerRadius(12.dp)
                    .background(ColorProvider(Color(0xFF0F766E)))
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Quick Snap Meal",
                    style = TextStyle(
                        color = ColorProvider(Color.White),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }
    }

    companion object {
        private val COMPACT_SIZE = DpSize(120.dp, 56.dp)
        private val EXPANDED_SIZE = DpSize(160.dp, 120.dp)
    }
}

class RefreshSnapMacroWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        SnapMacroWidget().updateAll(context)
        runCatching { CalorieBalanceWidget().updateAll(context) }
    }
}

class SnapMacroWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SnapMacroWidget()
}
