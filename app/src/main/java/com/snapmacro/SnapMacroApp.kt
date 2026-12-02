package com.snapmacro

import android.app.Application
import com.snapmacro.data.health.HealthConnectRepository
import com.snapmacro.data.local.SecurePreferences
import com.snapmacro.data.local.SettingsStore
import com.snapmacro.data.local.SnapMacroDatabase
import com.snapmacro.data.remote.AiMacroCoachService
import com.snapmacro.data.remote.AiNutritionRouter
import com.snapmacro.data.remote.AnthropicNutritionService
import com.snapmacro.data.remote.AppUpdateManager
import com.snapmacro.data.remote.GeminiNutritionService
import com.snapmacro.data.remote.MfpRepository
import com.snapmacro.data.remote.OnDeviceNutritionService
import com.snapmacro.data.remote.OpenAiNutritionService
import com.snapmacro.data.remote.OpenFoodFactsService
import com.snapmacro.data.repository.MealRepository
import com.snapmacro.worker.BiteLogSyncWorker
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class SnapMacroApp : Application() {

    lateinit var settingsStore: SettingsStore
        private set

    lateinit var database: SnapMacroDatabase
        private set

    lateinit var okHttpClient: OkHttpClient
        private set

    lateinit var openAiService: OpenAiNutritionService
        private set

    lateinit var geminiService: GeminiNutritionService
        private set

    lateinit var anthropicService: AnthropicNutritionService
        private set

    lateinit var onDeviceService: OnDeviceNutritionService
        private set

    lateinit var aiNutritionRouter: AiNutritionRouter
        private set

    lateinit var aiMacroCoachService: AiMacroCoachService
        private set

    lateinit var mfpRepository: MfpRepository
        private set

    lateinit var mealRepository: MealRepository
        private set

    lateinit var appUpdateManager: AppUpdateManager
        private set

    lateinit var healthConnectRepository: HealthConnectRepository
        private set

    lateinit var openFoodFactsService: OpenFoodFactsService
        private set

    override fun onCreate() {
        super.onCreate()
        settingsStore = SecurePreferences(this)
        database = SnapMacroDatabase.getInstance(this)
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
        openAiService = OpenAiNutritionService(httpClient = okHttpClient)
        geminiService = GeminiNutritionService(httpClient = okHttpClient)
        anthropicService = AnthropicNutritionService(httpClient = okHttpClient)
        onDeviceService = OnDeviceNutritionService()
        aiNutritionRouter = AiNutritionRouter(
            openAiService = openAiService,
            geminiService = geminiService,
            anthropicService = anthropicService,
            onDeviceService = onDeviceService,
        )
        aiMacroCoachService = AiMacroCoachService(
            httpClient = okHttpClient,
        )
        mfpRepository = MfpRepository(httpClient = okHttpClient)
        mealRepository = MealRepository(
            appContext = this,
            mealLogDao = database.mealLogDao(),
            favoriteMealDao = database.favoriteMealDao(),
            mfpRepository = mfpRepository,
            settingsStore = settingsStore,
        )
        appUpdateManager = AppUpdateManager(
            httpClient = okHttpClient,
            updatesDir = File(cacheDir, "updates"),
            currentVersionName = BuildConfig.VERSION_NAME,
        )
        healthConnectRepository = HealthConnectRepository(
            appContext = this,
            settingsStore = settingsStore,
        )
        openFoodFactsService = OpenFoodFactsService(httpClient = okHttpClient)
        BiteLogSyncWorker.schedulePeriodicSync(this)
    }
}
