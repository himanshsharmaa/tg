package com.astr.uncle.features.evidence

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.astr.uncle.core.utils.toDisplayString
import com.astr.uncle.domain.models.Evidence
import com.astr.uncle.ui.components.NeumorphicCard
import com.astr.uncle.ui.components.Status
import com.astr.uncle.ui.components.StatusIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.FileOutputStream
import java.io.FileInputStream
import java.io.BufferedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import coil3.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

@Composable
fun CroppedEvidenceImage(
    imagePath: String,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    if (imagePath.startsWith("http://") || imagePath.startsWith("https://") || imagePath.contains("|http")) {
        val urls = imagePath.split("|")
        val urlToLoad = if (urls.size >= 3) {
            if (contentDescription.contains("plate", ignoreCase = true)) {
                urls[1]
            } else if (contentDescription.contains("rider", ignoreCase = true)) {
                urls[0]
            } else {
                urls[2]
            }
        } else {
            urls.first()
        }
        AsyncImage(
            model = urlToLoad,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    } else {
        val bitmapState = produceState<Bitmap?>(initialValue = null, imagePath, left, top, right, bottom) {
            value = withContext(Dispatchers.IO) {
                try {
                    val file = File(imagePath)
                    if (file.exists()) {
                        val fullBitmap = BitmapFactory.decodeFile(file.absolutePath)
                        if (fullBitmap != null) {
                            val width = fullBitmap.width
                            val height = fullBitmap.height
                            
                            val xMin = (left * width).toInt().coerceIn(0, width - 1)
                            val yMin = (top * height).toInt().coerceIn(0, height - 1)
                            val xMax = (right * width).toInt().coerceIn(0, width)
                            val yMax = (bottom * height).toInt().coerceIn(0, height)
                            
                            val cropWidth = xMax - xMin
                            val cropHeight = yMax - yMin
                            
                            if (cropWidth > 0 && cropHeight > 0 && right > left && bottom > top && right > 0f && bottom > 0f) {
                                Bitmap.createBitmap(fullBitmap, xMin, yMin, cropWidth, cropHeight)
                            } else {
                                fullBitmap
                            }
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                } catch (e: Exception) {
                    null
                }
            }
        }

        val bitmap = bitmapState.value
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = contentDescription,
                modifier = modifier,
                contentScale = ContentScale.Crop
            )
        } else {
            Box(
                modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

private suspend fun exportEvidenceFromServer(
    context: Context,
    downloadExportZip: suspend () -> ByteArray?
) {
    withContext(Dispatchers.IO) {
        try {
            val bytes = downloadExportZip()
            if (bytes != null) {
                val zipFile = File(context.cacheDir, "traffic_guard_evidence.zip")
                zipFile.writeBytes(bytes)
                
                withContext(Dispatchers.Main) {
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        zipFile
                    )
                    
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, "UNCLE TrafficGuard Evidence Export")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    
                    context.startActivity(Intent.createChooser(intent, "Export Evidence ZIP"))
                }
            } else {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(context, "Failed to download export from server", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(context, "Export error: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
}

@Composable
fun EvidenceListScreen(
    onNavigateToDetail: (String) -> Unit,
    viewModel: EvidenceViewModel = hiltViewModel()
) {
    val evidenceList by viewModel.evidenceList.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Evidence",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary
            )
            if (evidenceList.isNotEmpty()) {
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                IconButton(onClick = {
                    scope.launch {
                        exportEvidenceFromServer(context) {
                            viewModel.downloadExportZip()
                        }
                    }
                }) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Export Evidence ZIP",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (evidenceList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "No evidence captured yet",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(evidenceList, key = { it.id }) { evidence ->
                    EvidenceListItem(
                        evidence = evidence,
                        onClick = { onNavigateToDetail(evidence.id) }
                    )
                }
            }
        }
    }
}

@Composable
fun EvidenceDetailScreen(
    evidenceId: String,
    onBack: () -> Unit,
    viewModel: EvidenceViewModel = hiltViewModel()
) {
    val evidenceList by viewModel.evidenceList.collectAsState()
    val evidence = evidenceList.firstOrNull { it.id == evidenceId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = "Evidence Details",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        if (evidence == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Evidence record not found",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Text(
                text = evidence.violationLabel.ifBlank { evidence.violationType.displayName },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Side-by-side Rider Crop and License Plate Crop inside Neumorphic Cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                NeumorphicCard(
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Rider Crop",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        CroppedEvidenceImage(
                            imagePath = evidence.originalImagePath,
                            left = evidence.boxLeft,
                            top = evidence.boxTop,
                            right = evidence.boxRight,
                            bottom = evidence.boxBottom,
                            contentDescription = "Rider Crop",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }
                }

                NeumorphicCard(
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "License Plate",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        if (evidence.plateBoxLeft != 0f || evidence.plateBoxTop != 0f || 
                            evidence.plateBoxRight != 0f || evidence.plateBoxBottom != 0f) {
                            CroppedEvidenceImage(
                                imagePath = evidence.originalImagePath,
                                left = evidence.plateBoxLeft,
                                top = evidence.plateBoxTop,
                                right = evidence.plateBoxRight,
                                bottom = evidence.plateBoxBottom,
                                contentDescription = "License Plate Crop",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = evidence.plateNumber ?: "NO PLATE",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            NeumorphicCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DetailRow("Plate", evidence.plateNumber ?: "Unknown")
                    DetailRow("Time", evidence.timestamp.toDisplayString())
                    DetailRow("Confidence", "${(evidence.confidence * 100).toInt()}%")
                    DetailRow("Helmet", if (evidence.helmetDetected) "Detected" else "Not detected")
                    DetailRow("Riders", evidence.riderCount.toString())
                    
                    // Unified Sync status indicator row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Sync Status",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatusIndicator(
                                status = if (evidence.isSynced) Status.ONLINE else Status.CONNECTING,
                                size = 8.dp
                            )
                            Text(
                                text = if (evidence.isSynced) "Synced" else "Pending Sync",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    DetailRow("Image", evidence.originalImagePath)
                }
            }

            // Display full image context inside a NeumorphicCard
            Text(
                "Full Context Frame",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold
            )
            if (evidence.originalImagePath.isNotBlank()) {
                NeumorphicCard(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.padding(12.dp)) {
                        val modelSrc: Any = if (evidence.originalImagePath.startsWith("http://") || evidence.originalImagePath.startsWith("https://") || evidence.originalImagePath.contains("|http")) {
                            val urls = evidence.originalImagePath.split("|")
                            urls.getOrNull(2) ?: urls.first()
                        } else {
                            File(evidence.originalImagePath)
                        }
                        AsyncImage(
                            model = modelSrc,
                            contentDescription = "Evidence Frame Image",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EvidenceListItem(
    evidence: Evidence,
    onClick: () -> Unit
) {
    NeumorphicCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CroppedEvidenceImage(
                    imagePath = evidence.originalImagePath,
                    left = evidence.boxLeft,
                    top = evidence.boxTop,
                    right = evidence.boxRight,
                    bottom = evidence.boxBottom,
                    contentDescription = "Rider Crop",
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                )

                if (evidence.plateBoxLeft != 0f || evidence.plateBoxTop != 0f || 
                    evidence.plateBoxRight != 0f || evidence.plateBoxBottom != 0f) {
                    CroppedEvidenceImage(
                        imagePath = evidence.originalImagePath,
                        left = evidence.plateBoxLeft,
                        top = evidence.plateBoxTop,
                        right = evidence.plateBoxRight,
                        bottom = evidence.plateBoxBottom,
                        contentDescription = "Plate Crop",
                        modifier = Modifier
                            .width(64.dp)
                            .height(24.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .width(64.dp)
                            .height(24.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = evidence.plateNumber ?: "NO PLATE",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    evidence.violationLabel.ifBlank { evidence.violationType.displayName },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Plate: ${evidence.plateNumber ?: "Unknown"}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    evidence.timestamp.toDisplayString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusIndicator(
                        status = if (evidence.isSynced) Status.ONLINE else Status.CONNECTING,
                        size = 8.dp
                    )
                    Text(
                        text = if (evidence.isSynced) "Synced" else "Pending Sync",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = if (evidence.isSynced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}
