package com.astr.uncle.navigation

sealed class Screen(val route: String) {
    object Splash : Screen("splash")
    object Login : Screen("login")
    object Dashboard : Screen("dashboard")
    object LiveDetection : Screen("live_detection")
    object EvidenceList : Screen("evidence_list")
    object EvidenceDetail : Screen("evidence_detail/{id}") {
        fun createRoute(id: String) = "evidence_detail/$id"
    }
    object Sync : Screen("sync")
    object Settings : Screen("settings")
    object Reports : Screen("reports")
    object Logs : Screen("logs")
}
