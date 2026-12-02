package com.snapmacro.data.health

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.time.TimeRangeFilter
import com.snapmacro.data.local.SettingsStore
import com.snapmacro.domain.model.BurnSource
import com.snapmacro.domain.model.CalorieBalanceSummary
import com.snapmacro.widget.CalorieBalanceWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.roundToInt

enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    UNAVAILABLE,
}

data class HealthConnectStatus(
    val availability: HealthConnectAvailability,
    val hasCaloriePermissions: Boolean = false,
    val hasBackgroundPermission: Boolean = false,
    val todayBurnedKcal: Int = 0,
    val todayNutritionKcal: Int = 0,
)

data class HealthConnectTodaySnapshot(
    val totalCaloriesBurned: Int,
    val activeCaloriesBurned: Int,
    val nutritionCalories: Int,
    val fetchedAtEpochMs: Long,
)

class HealthConnectRepository(
    private val appContext: Context,
    private val settingsStore: SettingsStore,
) {

    fun getAvailability(): HealthConnectAvailability {
        return when (HealthConnectClient.getSdkStatus(appContext)) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                HealthConnectAvailability.UPDATE_REQUIRED
            else -> HealthConnectAvailability.UNAVAILABLE
        }
    }

    fun permissionsToRequest(): Set<String> {
        val base = mutableSetOf(
            HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
            HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
            HealthPermission.getReadPermission(NutritionRecord::class),
        )
        runCatching {
            val client = HealthConnectClient.getOrCreate(appContext)
            if (client.features.getFeatureStatus(
                    HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND
                ) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
            ) {
                base.add(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND)
            }
        }
        return base
    }

    suspend fun getStatus(): HealthConnectStatus = withContext(Dispatchers.IO) {
        val availability = getAvailability()
        if (availability != HealthConnectAvailability.AVAILABLE) {
            return@withContext HealthConnectStatus(availability = availability)
        }
        val client = runCatching { HealthConnectClient.getOrCreate(appContext) }.getOrNull()
            ?: return@withContext HealthConnectStatus(availability = HealthConnectAvailability.UNAVAILABLE)

        val granted = runCatching { client.permissionController.getGrantedPermissions() }
            .getOrDefault(emptySet())

        val hasCalories = granted.contains(
            HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class)
        ) || granted.contains(
            HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)
        )
        val hasBackground = granted.contains(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND)

        val snapshot = if (hasCalories) readSnapshotInternal(client, granted, LocalDate.now()) else null
        if (snapshot != null) {
            settingsStore.saveHealthConnectSnapshot(
                dateIso = LocalDate.now().toString(),
                totalBurnedKcal = snapshot.totalCaloriesBurned,
                activeBurnedKcal = snapshot.activeCaloriesBurned,
                nutritionKcal = snapshot.nutritionCalories,
            )
        }

        val settings = settingsStore.currentSettings()
        val todayIso = LocalDate.now().toString()
        val burned = snapshot?.totalCaloriesBurned
            ?: if (settings.cachedHcDateIso == todayIso) settings.cachedHcBurnedKcal else 0
        val nutrition = snapshot?.nutritionCalories
            ?: if (settings.cachedHcDateIso == todayIso) settings.cachedHcNutritionKcal else 0

        HealthConnectStatus(
            availability = availability,
            hasCaloriePermissions = hasCalories,
            hasBackgroundPermission = hasBackground,
            todayBurnedKcal = burned,
            todayNutritionKcal = nutrition,
        )
    }

    suspend fun refreshBalanceWidget() {
        runCatching {
            CalorieBalanceWidget().updateAll(appContext)
        }
    }

    suspend fun syncTodayFromHealthConnect(): HealthConnectTodaySnapshot? =
        readSnapshotForDate(LocalDate.now().toString())

    suspend fun readSnapshotForDate(dateIso: String): HealthConnectTodaySnapshot? = withContext(Dispatchers.IO) {
        if (getAvailability() != HealthConnectAvailability.AVAILABLE) return@withContext null
        val client = runCatching { HealthConnectClient.getOrCreate(appContext) }.getOrNull()
            ?: return@withContext null
        val granted = runCatching { client.permissionController.getGrantedPermissions() }
            .getOrDefault(emptySet())

        val targetDate = runCatching { LocalDate.parse(dateIso) }.getOrDefault(LocalDate.now())
        val snapshot = readSnapshotInternal(client, granted, targetDate) ?: return@withContext null
        if (targetDate == LocalDate.now()) {
            settingsStore.saveHealthConnectSnapshot(
                dateIso = dateIso,
                totalBurnedKcal = snapshot.totalCaloriesBurned,
                activeBurnedKcal = snapshot.activeCaloriesBurned,
                nutritionKcal = snapshot.nutritionCalories,
            )
        }
        snapshot
    }

    suspend fun computeTodayBalance(
        localConsumedKcal: Int,
        tryLiveHealthConnect: Boolean = true,
    ): CalorieBalanceSummary {
        val todayIso = LocalDate.now().toString()
        val settingsBefore = settingsStore.currentSettings()
        val liveSnapshot = if (tryLiveHealthConnect && settingsBefore.useHealthConnectBurn) {
            syncTodayFromHealthConnect()
        } else {
            null
        }

        val settings = settingsStore.currentSettings()
        val manualBurn = settings.manualDailyBurnKcal.coerceAtLeast(500)

        val cachedSameDay = settings.cachedHcDateIso == todayIso
        val hcTotalBurn = liveSnapshot?.totalCaloriesBurned
            ?: if (cachedSameDay) settings.cachedHcBurnedKcal else 0
        val hcActiveBurn = liveSnapshot?.activeCaloriesBurned
            ?: if (cachedSameDay) settings.cachedHcActiveKcal else 0
        val hcNutrition = liveSnapshot?.nutritionCalories
            ?: if (cachedSameDay) settings.cachedHcNutritionKcal else 0

        val mfpSyncedToday = settings.mfpCookies.isNotBlank() &&
            !settings.mfpSessionExpired &&
            settings.mfpLastDiarySyncDateIso == todayIso

        val effectiveConsumed = when {
            mfpSyncedToday -> localConsumedKcal
            settings.useHealthConnectBurn -> max(localConsumedKcal, hcNutrition)
            else -> localConsumedKcal
        }

        val (effectiveSpent, source, updatedAt) = when {
            settings.useHealthConnectBurn && hcTotalBurn > 0 -> Triple(
                hcTotalBurn,
                if (liveSnapshot != null) BurnSource.HEALTH_CONNECT else BurnSource.HEALTH_CONNECT_CACHED,
                liveSnapshot?.fetchedAtEpochMs ?: settings.cachedHcUpdatedAtMs,
            )
            settings.useHealthConnectBurn && hcActiveBurn > 0 -> {
                val nowSeconds = LocalTime.now().toSecondOfDay().toDouble()
                val dayFraction = (nowSeconds / 86_400.0).coerceIn(0.05, 1.0)
                val estimatedSoFar = (manualBurn * 0.72 * dayFraction).roundToInt() + hcActiveBurn
                Triple(
                    estimatedSoFar,
                    if (liveSnapshot != null) BurnSource.HEALTH_CONNECT else BurnSource.HEALTH_CONNECT_CACHED,
                    liveSnapshot?.fetchedAtEpochMs ?: settings.cachedHcUpdatedAtMs,
                )
            }
            else -> Triple(
                manualBurn,
                BurnSource.MANUAL_ESTIMATE,
                null,
            )
        }

        return CalorieBalanceSummary(
            caloriesSpent = effectiveSpent,
            caloriesConsumed = effectiveConsumed,
            burnSource = source,
            updatedAtEpochMs = updatedAt,
        )
    }

    private suspend fun readSnapshotInternal(
        client: HealthConnectClient,
        granted: Set<String>,
        targetDate: LocalDate,
    ): HealthConnectTodaySnapshot? {
        val canReadTotal = granted.contains(
            HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class)
        )
        val canReadActive = granted.contains(
            HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)
        )
        val canReadNutrition = granted.contains(
            HealthPermission.getReadPermission(NutritionRecord::class)
        )
        if (!canReadTotal && !canReadActive && !canReadNutrition) return null

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val startOfDay = targetDate.atStartOfDay(zone).toInstant()
        val endInstant = if (targetDate.isBefore(today)) {
            targetDate.plusDays(1).atStartOfDay(zone).toInstant()
        } else {
            Instant.now()
        }
        if (!endInstant.isAfter(startOfDay)) return null

        return runCatching {
            val metrics = buildSet {
                if (canReadTotal) add(TotalCaloriesBurnedRecord.ENERGY_TOTAL)
                if (canReadActive) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                if (canReadNutrition) add(NutritionRecord.ENERGY_TOTAL)
            }
            val result = client.aggregate(
                AggregateRequest(
                    metrics = metrics,
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, endInstant),
                )
            )
            val totalBurn = if (canReadTotal) {
                result[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories?.roundToInt() ?: 0
            } else {
                0
            }
            val activeBurn = if (canReadActive) {
                result[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories?.roundToInt() ?: 0
            } else {
                0
            }
            val nutrition = if (canReadNutrition) {
                result[NutritionRecord.ENERGY_TOTAL]?.inKilocalories?.roundToInt() ?: 0
            } else {
                0
            }
            HealthConnectTodaySnapshot(
                totalCaloriesBurned = totalBurn.coerceAtLeast(0),
                activeCaloriesBurned = activeBurn.coerceAtLeast(0),
                nutritionCalories = nutrition.coerceAtLeast(0),
                fetchedAtEpochMs = System.currentTimeMillis(),
            )
        }.getOrNull()
    }
}
