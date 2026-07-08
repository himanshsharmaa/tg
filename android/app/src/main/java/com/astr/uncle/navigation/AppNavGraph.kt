package com.astr.uncle.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.NavHostController
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.astr.uncle.core.camera.CameraManager
import com.astr.uncle.features.dashboard.DashboardScreen
import com.astr.uncle.features.evidence.EvidenceDetailScreen
import com.astr.uncle.features.evidence.EvidenceListScreen
import com.astr.uncle.features.live.LiveDetectionScreen
import com.astr.uncle.features.splash.SplashScreen
import com.astr.uncle.features.sync.SyncScreen
import com.astr.uncle.features.settings.SettingsScreen

@Composable
fun AppNavGraph(
    navController: NavHostController,
    startDestination: String = Screen.Splash.route,
    cameraManager: CameraManager
) {
    NavHost(
        navController = navController,
        startDestination = startDestination
    ) {
        composable(route = Screen.Splash.route) {
            SplashScreen(
                onNavigateToLogin = {
                    // Login is bypassed — go straight to Dashboard
                    navController.navigate(Screen.Dashboard.route) {
                        popUpTo(Screen.Splash.route) { inclusive = true }
                    }
                },
                onNavigateToDashboard = {
                    navController.navigate(Screen.Dashboard.route) {
                        popUpTo(Screen.Splash.route) { inclusive = true }
                    }
                }
            )
        }

        composable(route = Screen.Dashboard.route) {
            DashboardScreen(
                onNavigateToLive = { navController.navigate(Screen.LiveDetection.route) },
                onNavigateToEvidence = { navController.navigate(Screen.EvidenceList.route) },
                onNavigateToSync = { navController.navigate(Screen.Sync.route) },
                onNavigateToSettings = { navController.navigate(Screen.Settings.route) }
            )
        }

        composable(route = Screen.LiveDetection.route) {
            LiveDetectionScreen(
                cameraManager = cameraManager,
                onNavigateToEvidenceDetail = { evidenceId ->
                    navController.navigate(Screen.EvidenceDetail.createRoute(evidenceId))
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(route = Screen.EvidenceList.route) {
            EvidenceListScreen(
                onNavigateToDetail = { evidenceId ->
                    navController.navigate(Screen.EvidenceDetail.createRoute(evidenceId))
                }
            )
        }

        composable(
            route = Screen.EvidenceDetail.route,
            arguments = listOf(navArgument("id") { type = NavType.StringType })
        ) { backStackEntry ->
            EvidenceDetailScreen(
                evidenceId = backStackEntry.arguments?.getString("id").orEmpty(),
                onBack = { navController.popBackStack() }
            )
        }

        composable(route = Screen.Sync.route) {
            SyncScreen(onBack = { navController.popBackStack() })
        }

        composable(route = Screen.Settings.route) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}
