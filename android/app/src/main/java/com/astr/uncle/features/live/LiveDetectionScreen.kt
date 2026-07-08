package com.astr.uncle.features.live

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import com.astr.uncle.core.camera.CameraManager
import kotlinx.coroutines.delay
import timber.log.Timber

@Composable
fun LiveDetectionScreen(
    viewModel: LiveDetectionViewModel = hiltViewModel(),
    cameraManager: CameraManager, // Injected directly for binding the PreviewView
    onNavigateToEvidenceDetail: (String) -> Unit,
    onBack: () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestDetection by viewModel.latestDetection.collectAsState()
    val context = LocalContext.current

    var isCapturing by remember { mutableStateOf(true) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var showRotationOverlay by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val activity = context as? Activity
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        
        onDispose {
            viewModel.stopCamera()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    LaunchedEffect(isCapturing, previewViewRef, showRotationOverlay) {
        val view = previewViewRef ?: return@LaunchedEffect
        if (isCapturing && !showRotationOverlay) {
            try {
                viewModel.startCamera(lifecycleOwner, view)
            } catch (e: Exception) {
                Timber.e(e, "Failed to bind camera preview")
            }
        } else {
            viewModel.stopCamera()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Camera Preview
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PreviewView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    previewViewRef = this
                }
            }
        )

        // Top Controls Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Back Button
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.6f), shape = CircleShape)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White
                )
            }
            
            // Start/Stop Controls Row
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Stop Button
                Button(
                    onClick = { isCapturing = false },
                    enabled = isCapturing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Red.copy(alpha = 0.8f),
                        disabledContainerColor = Color.Gray.copy(alpha = 0.4f),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Stop Capture",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("STOP")
                }
                
                // Start Button
                Button(
                    onClick = { isCapturing = true },
                    enabled = !isCapturing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Green.copy(alpha = 0.8f),
                        disabledContainerColor = Color.Gray.copy(alpha = 0.4f),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Start Capture",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("START")
                }
            }
        }

        // Overlay UI for Latest Detection
        if (latestDetection != null && latestDetection?.hasViolation == true) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.7f))
                    .navigationBarsPadding()
                    .clickable {
                        latestDetection?.frameId?.let { id ->
                            onNavigateToEvidenceDetail(id)
                        }
                    }
                    .padding(16.dp)
            ) {
                Column {
                    Text(
                        text = "ALERT: ${latestDetection?.displayLabel}",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.titleLarge
                    )
                    if (!latestDetection?.plateNumber.isNullOrEmpty()) {
                        Text(
                            text = "Plate: ${latestDetection?.plateNumber}",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Tap to view evidence details",
                        color = Color.LightGray,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // Animated Rotation Transition Overlay
        if (showRotationOverlay) {
            AutomatedTransitionOverlay(
                onTransitionComplete = {
                    showRotationOverlay = false
                }
            )
        }
    }
}

@Composable
fun AutomatedTransitionOverlay(
    onTransitionComplete: () -> Unit
) {
    LaunchedEffect(Unit) {
        delay(2500) // 2.5 second preview overlay
        onTransitionComplete()
    }

    Dialog(
        onDismissRequest = { },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.95f)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(32.dp)
            ) {
                AnimatedPhoneRotation(modifier = Modifier.size(120.dp))
                
                Text(
                    text = "Rotate device to landscape\nStarting Live Detection...",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun AnimatedPhoneRotation(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "phoneRotation")
    val rotationAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -90f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 2500
                0f at 0
                0f at 600       // Hold vertical
                -90f at 1800    // Smooth rotation to landscape
                -90f at 2500    // Hold landscape
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    Box(
        modifier = modifier.size(100.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.PhoneAndroid,
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .rotate(rotationAngle),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}
