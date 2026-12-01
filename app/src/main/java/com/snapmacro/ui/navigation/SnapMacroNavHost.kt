package com.snapmacro.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import com.snapmacro.ui.home.HomeScreen
import com.snapmacro.ui.home.HomeViewModel
import com.snapmacro.ui.onboarding.OnboardingScreen
import com.snapmacro.ui.onboarding.OnboardingViewModel
import com.snapmacro.ui.settings.SettingsScreen
import com.snapmacro.ui.settings.SettingsViewModel

object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val CAPTURE = "capture"
    const val MFP_AUTH = "mfp_auth"
    const val SETTINGS = "settings"
}

@Composable
fun SnapMacroNavHost(
    app: SnapMacroApp,
    startInQuickCapture: Boolean,
    quickCaptureNonce: Int,
    navController: NavHostController = rememberNavController(),
) {
    val startDestination = remember(startInQuickCapture) {
        val onboardingDone = app.settingsStore.currentSettings().onboardingCompleted
        when {
            !onboardingDone -> Routes.ONBOARDING
            startInQuickCapture -> Routes.CAPTURE
            else -> Routes.HOME
        }
    }

    LaunchedEffect(quickCaptureNonce) {
        if (quickCaptureNonce > 0 && navController.currentDestination?.route != Routes.CAPTURE) {
            navController.navigate(Routes.CAPTURE) {
                launchSingleTop = true
            }
        }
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
                onNavigateToCapture = {
                    navController.navigate(Routes.CAPTURE) { launchSingleTop = true }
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
            )
        }

        composable(Routes.CAPTURE) {
            val vm: CaptureViewModel = viewModel(
                factory = CaptureViewModel.Factory(
                    aiRouter = app.aiNutritionRouter,
                    mealRepository = app.mealRepository,
                    settingsStore = app.settingsStore,
                )
            )
            CaptureScreen(
                viewModel = vm,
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
    }
}
