package com.astr.uncle

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.navigation.compose.rememberNavController
import com.astr.uncle.core.camera.CameraManager
import com.astr.uncle.navigation.AppNavGraph
import com.astr.uncle.services.upload.UploadService
import com.astr.uncle.services.websocket.WebSocketService
import com.astr.uncle.ui.theme.UncleTheme
import dagger.hilt.android.AndroidEntryPoint
import timber.log.Timber
import javax.inject.Inject
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat

import androidx.compose.material3.Scaffold
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import com.astr.uncle.ui.components.neumorphic
import com.astr.uncle.ui.theme.NeumorphicLightShadowLight
import com.astr.uncle.ui.theme.NeumorphicLightShadowDark
import com.astr.uncle.ui.theme.NeumorphicDarkShadowLight
import com.astr.uncle.ui.theme.NeumorphicDarkShadowDark
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.currentBackStackEntryAsState
import com.astr.uncle.navigation.Screen
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Settings

data class NavigationItem(
    val label: String,
    val route: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var cameraManager: CameraManager
    @Inject lateinit var appDataStore: com.astr.uncle.data.local.datastore.AppDataStore
    @Inject lateinit var syncService: com.astr.uncle.services.sync.SyncService

    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (allGranted) {
            startServices()
            startSyncJobs()
        } else {
            Timber.e("Permissions not granted")
            // In a real app, handle permission denial gracefully
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        
        WindowCompat.setDecorFitsSystemWindows(window, false)
        
        checkAndRequestPermissions()

        setContent {
            val isDarkMode by appDataStore.darkModeFlow.collectAsState(initial = false)
            UncleTheme(darkTheme = isDarkMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val navController = rememberNavController()
                    val navBackStackEntry by navController.currentBackStackEntryAsState()
                    val currentRoute = navBackStackEntry?.destination?.route

                    val showBottomBar = currentRoute != null &&
                            currentRoute != Screen.Splash.route &&
                            currentRoute != Screen.LiveDetection.route &&
                            currentRoute != Screen.EvidenceDetail.route

                    val lightShadow = if (isDarkMode) NeumorphicDarkShadowLight else NeumorphicLightShadowLight
                    val darkShadow = if (isDarkMode) NeumorphicDarkShadowDark else NeumorphicLightShadowDark

                    Scaffold(
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        bottomBar = {
                            AnimatedVisibility(
                                visible = showBottomBar,
                                enter = fadeIn(animationSpec = tween(250)) + slideInVertically(
                                    initialOffsetY = { it },
                                    animationSpec = tween(250)
                                ),
                                exit = fadeOut(animationSpec = tween(250)) + slideOutVertically(
                                    targetOffsetY = { it },
                                    animationSpec = tween(250)
                                )
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                        .neumorphic(
                                            lightShadowColor = lightShadow,
                                            darkShadowColor = darkShadow,
                                            bgColor = MaterialTheme.colorScheme.background,
                                            shape = RoundedCornerShape(24.dp),
                                            blurRadius = 8.dp,
                                            offset = 4.dp
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val items = listOf(
                                            NavigationItem("Console", Screen.Dashboard.route, Icons.Default.Dashboard),
                                            NavigationItem("Evidence", Screen.EvidenceList.route, Icons.Default.Folder),
                                            NavigationItem("Detection", Screen.LiveDetection.route, Icons.Default.CameraAlt),
                                            NavigationItem("Sync", Screen.Sync.route, Icons.Default.Sync),
                                            NavigationItem("Settings", Screen.Settings.route, Icons.Default.Settings)
                                        )
                                        for (item in items) {
                                            val isSelected = currentRoute == item.route
                                            if (item.route == Screen.LiveDetection.route) {
                                                // Center prominent camera circle button
                                                Box(
                                                    modifier = Modifier
                                                        .size(66.dp)
                                                        .neumorphic(
                                                            lightShadowColor = lightShadow,
                                                            darkShadowColor = darkShadow,
                                                            bgColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background,
                                                            shape = CircleShape,
                                                            blurRadius = 6.dp,
                                                            offset = 3.dp
                                                        )
                                                        .clip(CircleShape)
                                                        .clickable {
                                                            if (currentRoute != item.route) {
                                                                navController.navigate(item.route) {
                                                                    popUpTo(Screen.Dashboard.route) {
                                                                        saveState = true
                                                                    }
                                                                    launchSingleTop = true
                                                                    restoreState = true
                                                                }
                                                            }
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = item.icon,
                                                        contentDescription = item.label,
                                                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(33.dp)
                                                    )
                                                }
                                            } else {
                                                // Standard bottom navigation item
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Column(
                                                        modifier = Modifier
                                                            .size(60.dp)
                                                            .clip(CircleShape)
                                                            .clickable {
                                                                if (currentRoute != item.route) {
                                                                    navController.navigate(item.route) {
                                                                        popUpTo(Screen.Dashboard.route) {
                                                                            saveState = true
                                                                        }
                                                                        launchSingleTop = true
                                                                        restoreState = true
                                                                    }
                                                                }
                                                            },
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = item.icon,
                                                            contentDescription = item.label,
                                                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(24.dp)
                                                        )
                                                        Spacer(modifier = Modifier.height(2.dp))
                                                        Text(
                                                            text = item.label,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(modifier = Modifier.padding(innerPadding)) {
                            AppNavGraph(
                                navController = navController,
                                cameraManager = cameraManager
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (hasRequiredPermissions()) {
            startServices()
            startSyncJobs()
        }
    }

    override fun onStop() {
        super.onStop()
        stopServices()
        cancelSyncJobs()
    }

    private fun hasRequiredPermissions(): Boolean {
        val requiredPermissions = mutableListOf(
            Manifest.permission.CAMERA,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requiredPermissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        return requiredPermissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun checkAndRequestPermissions() {
        val requiredPermissions = mutableListOf(
            Manifest.permission.CAMERA,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requiredPermissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val missingPermissions = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isNotEmpty()) {
            requestPermissionsLauncher.launch(missingPermissions.toTypedArray())
        }
    }

    private fun startServices() {
        try {
            val uploadIntent = Intent(this, UploadService::class.java)
            val wsIntent = Intent(this, WebSocketService::class.java)
            
            startForegroundService(uploadIntent)
            startForegroundService(wsIntent)
            Timber.i("Foreground services started")
        } catch (e: Exception) {
            Timber.e(e, "Failed to start foreground services")
        }
    }

    private fun stopServices() {
        try {
            val uploadIntent = Intent(this, UploadService::class.java)
            val wsIntent = Intent(this, WebSocketService::class.java)
            stopService(uploadIntent)
            stopService(wsIntent)
            Timber.i("Foreground services stopped")
        } catch (e: Exception) {
            Timber.e(e, "Failed to stop foreground services")
        }
    }

    private fun startSyncJobs() {
        try {
            syncService.startPeriodicSync()
            syncService.startPeriodicCleanup()
        } catch (e: Exception) {
            Timber.e(e, "Failed to start periodic sync/cleanup jobs")
        }
    }

    private fun cancelSyncJobs() {
        try {
            syncService.stopPeriodicSync()
            syncService.stopPeriodicCleanup()
        } catch (e: Exception) {
            Timber.e(e, "Failed to stop periodic sync/cleanup jobs")
        }
    }
}
