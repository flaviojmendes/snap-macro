package com.snapmacro.ui.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.snapmacro.SnapMacroApp
import com.snapmacro.ui.auth.MfpAuthViewModel
import com.snapmacro.ui.auth.MfpLoginWebViewScreen
import com.snapmacro.ui.capture.CaptureScreen
import com.snapmacro.ui.capture.CaptureViewModel
import com.snapmacro.ui.coach.MacroCoachScreen
import com.snapmacro.ui.coach.MacroCoachViewModel
import com.snapmacro.ui.home.HomeScreen
import com.snapmacro.ui.home.HomeViewModel
import com.snapmacro.ui.insights.InsightsScreen
import com.snapmacro.ui.insights.InsightsViewModel
import com.snapmacro.ui.onboarding.OnboardingScreen
import com.snapmacro.ui.onboarding.OnboardingViewModel
import com.snapmacro.ui.settings.SettingsScreen
import com.snapmacro.ui.settings.SettingsViewModel
import java.time.LocalDate

object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val CAPTURE = "capture"
    const val MFP_AUTH = "mfp_auth"
    const val SETTINGS = "settings"
    const val INSIGHTS = "insights"
    const val COACH = "coach/{dateIso}"

    fun coachRoute(dateIso: String): String = "coach/$dateIso"
}

@Composable
fun SnapMacroNavHost(
    app: SnapMacroApp,
    pendingCaptureLaunch: CaptureLaunchRequest?,
    onConsumeCaptureLaunch: (Int) -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    var localNonce by remember { mutableIntStateOf(10_000) }
    var localCaptureLaunch by remember { mutableStateOf<CaptureLaunchRequest?>(null) }

    val startDestination = remember {
        val onboardingDone = app.settingsStore.currentSettings().onboardingCompleted
        when {
            !onboardingDone -> Routes.ONBOARDING
            pendingCaptureLaunch != null -> Routes.CAPTURE
            else -> Routes.HOME
        }
    }

    LaunchedEffect(pendingCaptureLaunch?.nonce) {
        if (pendingCaptureLaunch != null &&
            app.settingsStore.currentSettings().onboardingCompleted &&
            navController.currentDestination?.route != Routes.CAPTURE
        ) {
            navController.navigate(Routes.CAPTURE) {
                launchSingleTop = true
            }
        }
    }

    fun openCapture(
        mode: CaptureStartMode = CaptureStartMode.CAMERA,
        imageUri: Uri? = null,
        sourceLabel: String = "Gallery Photo",
        targetDateIso: String? = null,
    ) {
        localNonce++
        localCaptureLaunch = CaptureLaunchRequest(
            nonce = localNonce,
            mode = mode,
            sharedImageUri = imageUri,
            sharedImageSourceLabel = sourceLabel,
            targetDateIso = targetDateIso,
        )
        navController.navigate(Routes.CAPTURE) { launchSingleTop = true }
    }

    NavHost(
        navController = navController,
        startDestination = startDestination,
    ) {
        composable(Routes.ONBOARDING) {
            val vm: OnboardingViewModel = viewModel(
                factory = OnboardingViewModel.Factory(app.settingsStore, app.aiNutritionRouter)
            )
            OnboardingScreen(
                viewModel = vm,
                onNavigateToMfpAuth = {
                    navController.navigate(Routes.MFP_AUTH) { launchSingleTop = true }
                },
                onFinishedToHome = {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                        launchSingleTop = true
                    }
                    if (pendingCaptureLaunch != null) {
                        navController.navigate(Routes.CAPTURE) { launchSingleTop = true }
                    }
                },
                onFinishedToCapture = {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                        launchSingleTop = true
                    }
                    navController.navigate(Routes.CAPTURE) { launchSingleTop = true }
                },
            )
        }

        composable(Routes.HOME) {
            val vm: HomeViewModel = viewModel(
                factory = HomeViewModel.Factory(
                    mealRepository = app.mealRepository,
                    settingsStore = app.settingsStore,
                    appUpdateManager = app.appUpdateManager,
                    healthConnectRepository = app.healthConnectRepository,
                )
            )
            HomeScreen(
                viewModel = vm,
                onNavigateToCapture = { dateIso ->
                    openCapture(mode = CaptureStartMode.CAMERA, targetDateIso = dateIso)
                },
                onNavigateToBarcodeCapture = { dateIso ->
                    openCapture(mode = CaptureStartMode.BARCODE, targetDateIso = dateIso)
                },
                onNavigateToVoiceTextCapture = { dateIso ->
                    openCapture(mode = CaptureStartMode.VOICE_TEXT, targetDateIso = dateIso)
                },
                onImportGalleryPhoto = { uri, dateIso ->
                    openCapture(
                        mode = CaptureStartMode.IMPORTED_PHOTO,
                        imageUri = uri,
                        sourceLabel = "Gallery Photo",
                        targetDateIso = dateIso,
                    )
                },
                onNavigateToMfpAuth = {
                    navController.navigate(Routes.MFP_AUTH) { launchSingleTop = true }
                },
                onNavigateToSettings = {
                    navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                },
                onNavigateToOnboarding = {
                    navController.navigate(Routes.ONBOARDING) { launchSingleTop = true }
                },
                onNavigateToInsights = {
                    navController.navigate(Routes.INSIGHTS) { launchSingleTop = true }
                },
                onNavigateToCoach = { dateIso ->
                    navController.navigate(Routes.coachRoute(dateIso)) { launchSingleTop = true }
                },
            )
        }

        composable(Routes.CAPTURE) {
            val vm: CaptureViewModel = viewModel(
                factory = CaptureViewModel.Factory(
                    aiRouter = app.aiNutritionRouter,
                    openFoodFactsService = app.openFoodFactsService,
                    mealRepository = app.mealRepository,
                    settingsStore = app.settingsStore,
                )
            )
            val effectiveLaunch = pendingCaptureLaunch ?: localCaptureLaunch
            CaptureScreen(
                viewModel = vm,
                launchRequest = effectiveLaunch,
                onConsumeLaunchRequest = { consumedNonce ->
                    onConsumeCaptureLaunch(consumedNonce)
                    if (localCaptureLaunch?.nonce == consumedNonce) {
                        localCaptureLaunch = null
                    }
                },
                onNavigateBack = {
                    if (!navController.popBackStack()) {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.CAPTURE) { inclusive = true }
                        }
                    }
                },
                onNavigateToSettings = {
                    navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                },
                onNavigateToMfpAuth = {
                    navController.navigate(Routes.MFP_AUTH) { launchSingleTop = true }
                },
            )
        }

        composable(Routes.MFP_AUTH) {
            val vm: MfpAuthViewModel = viewModel(
                factory = MfpAuthViewModel.Factory(app.settingsStore, app.mealRepository)
            )
            MfpLoginWebViewScreen(
                viewModel = vm,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.SETTINGS) {
            val vm: SettingsViewModel = viewModel(
                factory = SettingsViewModel.Factory(
                    settingsStore = app.settingsStore,
                    mealRepository = app.mealRepository,
                    aiRouter = app.aiNutritionRouter,
                    appUpdateManager = app.appUpdateManager,
                    healthConnectRepository = app.healthConnectRepository,
                )
            )
            SettingsScreen(
                viewModel = vm,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToMfpAuth = {
                    navController.navigate(Routes.MFP_AUTH) { launchSingleTop = true }
                },
                onNavigateToOnboarding = {
                    navController.navigate(Routes.ONBOARDING) { launchSingleTop = true }
                },
            )
        }

        composable(Routes.INSIGHTS) {
            val vm: InsightsViewModel = viewModel(
                factory = InsightsViewModel.Factory(
                    mealRepository = app.mealRepository,
                    settingsStore = app.settingsStore,
                    healthConnectRepository = app.healthConnectRepository,
                )
            )
            InsightsScreen(
                viewModel = vm,
                onNavigateBack = { navController.popBackStack() },
            )
        }

        composable(Routes.COACH) { backStackEntry ->
            val dateIso = backStackEntry.arguments?.getString("dateIso")
                ?.takeIf { it.isNotBlank() }
                ?: LocalDate.now().toString()
            val vm: MacroCoachViewModel = viewModel(
                factory = MacroCoachViewModel.Factory(
                    targetDateIso = dateIso,
                    mealRepository = app.mealRepository,
                    settingsStore = app.settingsStore,
                    coachService = app.aiMacroCoachService,
                )
            )
            MacroCoachScreen(
                viewModel = vm,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToSettings = {
                    navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
                },
            )
        }
    }
}
