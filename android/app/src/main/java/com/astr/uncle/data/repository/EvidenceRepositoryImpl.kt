package com.astr.uncle.data.repository

import com.astr.uncle.core.database.EvidenceDao
import com.astr.uncle.core.gps.GpsData
import com.astr.uncle.core.storage.FrameFileStore
import com.astr.uncle.data.local.entities.EvidenceEntity
import com.astr.uncle.domain.models.DetectionResult
import com.astr.uncle.domain.models.Evidence
import com.astr.uncle.domain.models.ViolationType
import com.astr.uncle.domain.repository.EvidenceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.firstOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class EvidenceRepositoryImpl @Inject constructor(
    private val evidenceDao: EvidenceDao,
    private val frameFileStore: FrameFileStore,
    private val apiService: com.astr.uncle.data.remote.FrameUploadApiService,
    private val appDataStore: com.astr.uncle.data.local.datastore.AppDataStore
) : EvidenceRepository {

    override suspend fun saveEvidence(result: DetectionResult, imageBytes: ByteArray): Result<Evidence> {
        return try {
            val evidenceId = result.frameId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val savedPath = frameFileStore.saveEvidence(evidenceId, imageBytes)
            
            if (savedPath != null) {
                val plateBox = result.boundingBoxes.firstOrNull { it.className.contains("plate", ignoreCase = true) }
                val entity = EvidenceEntity(
                    id = evidenceId,
                    frameId = result.frameId ?: "",
                    deviceId = result.deviceId ?: "",
                    timestamp = result.timestamp ?: System.currentTimeMillis(),
                    violationType = result.violationType ?: "UNKNOWN",
                    violationLabel = result.violationLabel ?: "Unknown Violation",
                    plateNumber = result.plateNumber,
                    trackId = result.trackId?.toString(),
                    confidence = result.confidence,
                    helmetDetected = result.helmetDetected,
                    riderCount = result.boundingBoxes.count { it.className.equals("rider", ignoreCase = true) },
                    boxLeft = result.primaryBoundingBox?.xMin ?: 0f,
                    boxTop = result.primaryBoundingBox?.yMin ?: 0f,
                    boxRight = result.primaryBoundingBox?.xMax ?: 0f,
                    boxBottom = result.primaryBoundingBox?.yMax ?: 0f,
                    plateBoxLeft = plateBox?.xMin ?: 0f,
                    plateBoxTop = plateBox?.yMin ?: 0f,
                    plateBoxRight = plateBox?.xMax ?: 0f,
                    plateBoxBottom = plateBox?.yMax ?: 0f,
                    latitude = 0.0, // Should be passed if available
                    longitude = 0.0,
                    accuracy = 0f,
                    originalImagePath = savedPath,
                    annotatedImagePath = null,
                    isSynced = false
                )
                evidenceDao.insert(entity)
                Result.success(mapToDomain(entity))
            } else {
                Result.failure(Exception("Failed to save evidence image to disk"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun getAllEvidence(): Flow<List<Evidence>> {
        return evidenceDao.getAllFlow().map { list -> list.map { mapToDomain(it) } }
    }

    override fun searchEvidence(query: String): Flow<List<Evidence>> {
        return evidenceDao.search(query).map { list -> list.map { mapToDomain(it) } }
    }

    override fun getEvidenceByType(violationType: String): Flow<List<Evidence>> {
        return evidenceDao.getByViolationType(violationType).map { list -> list.map { mapToDomain(it) } }
    }

    override suspend fun getEvidenceById(id: String): Evidence? {
        val entity = evidenceDao.getById(id)
        return entity?.let { mapToDomain(it) }
    }

    override suspend fun deleteEvidence(id: String) {
        val entity = evidenceDao.getById(id)
        if (entity != null) {
            frameFileStore.deleteFrame(entity.originalImagePath)
            entity.annotatedImagePath?.let { frameFileStore.deleteFrame(it) }
            evidenceDao.deleteById(id)
        }
    }

    override fun getTotalCountFlow(): Flow<Int> {
        return evidenceDao.getTotalCountFlow()
    }

    override suspend fun getTodayCount(): Int {
        val todayStartMs = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        return evidenceDao.getCountSince(todayStartMs)
    }

    override suspend fun getCountByType(type: String): Int {
        return evidenceDao.getCountByType(type)
    }

    override suspend fun syncEvidenceFromServer(): Result<Unit> {
        return try {
            val customUrlString = appDataStore.serverUrlFlow.firstOrNull()?.trimEnd('/')
            val baseApiUrl = if (customUrlString.isNullOrBlank()) {
                com.astr.uncle.BuildConfig.BASE_URL.trimEnd('/')
            } else {
                customUrlString
            }

            val response = apiService.getViolations(limit = 100)
            if (response.isSuccessful) {
                val violations = response.body().orEmpty()
                
                fun buildProxyUrl(s3Url: String?): String {
                    if (s3Url.isNullOrBlank()) return ""
                    val bucketMarker = "uncle-evidence/"
                    val idx = s3Url.indexOf(bucketMarker)
                    val objectPath = if (idx != -1) {
                        s3Url.substring(idx + bucketMarker.length)
                    } else {
                        val parts = s3Url.split("/")
                        parts.takeLast(2).joinToString("/")
                    }
                    val suffix = if (baseApiUrl.endsWith("/api/v1")) "/admin/evidence/" else "/api/v1/admin/evidence/"
                    return "$baseApiUrl$suffix$objectPath"
                }

                val entities = mutableListOf<EvidenceEntity>()
                for (dto in violations) {
                    val formattedId = dto.id.toString()
                    val vehicleUrl = buildProxyUrl(dto.vehicleCropUrl)
                    val plateUrl = buildProxyUrl(dto.plateCropUrl)
                    val originalUrl = buildProxyUrl(dto.originalFrameUrl)
                    
                    val combinedPath = "$vehicleUrl|$plateUrl|$originalUrl"
                    
                    // Check if we have a local unsynced version of this evidence
                    val localMatch = dto.frameId?.let { fid -> evidenceDao.getByFrameId(fid) }
                    
                    // If we have a local match and the file exists, use its local path to avoid redownloading,
                    // then delete the local match from the DB to prevent duplicates.
                    val imagePath = if (localMatch != null && java.io.File(localMatch.originalImagePath).exists()) {
                        localMatch.originalImagePath
                    } else {
                        combinedPath
                    }

                    if (localMatch != null) {
                        evidenceDao.deleteById(localMatch.id)
                    }
                    
                    val parsedTimestamp = try {
                        java.time.Instant.parse(dto.timestamp ?: "").toEpochMilli()
                    } catch (e: Exception) {
                        try {
                            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSSSS", java.util.Locale.US)
                            sdf.timeZone = java.util.TimeZone.getTimeZone("UTC")
                            sdf.parse(dto.timestamp ?: "")?.time ?: System.currentTimeMillis()
                        } catch (e2: Exception) {
                            System.currentTimeMillis()
                        }
                    }

                    entities.add(
                        EvidenceEntity(
                            id = formattedId,
                            frameId = dto.frameId ?: "",
                            deviceId = dto.deviceId,
                            timestamp = parsedTimestamp,
                            violationType = dto.violationType,
                            violationLabel = dto.violationType,
                            plateNumber = dto.plateNumber,
                            trackId = dto.trackId,
                            confidence = dto.confidence,
                            helmetDetected = !dto.violationType.contains("helmet", ignoreCase = true),
                            riderCount = 1,
                            boxLeft = 0f,
                            boxTop = 0f,
                            boxRight = 1f,
                            boxBottom = 1f,
                            plateBoxLeft = 0f,
                            plateBoxTop = 0f,
                            plateBoxRight = 1f,
                            plateBoxBottom = 1f,
                            latitude = dto.latitude ?: 0.0,
                            longitude = dto.longitude ?: 0.0,
                            accuracy = 0f,
                            originalImagePath = imagePath,
                            annotatedImagePath = vehicleUrl,
                            isSynced = true
                        )
                    )
                }
                if (entities.isNotEmpty()) {
                    evidenceDao.insertAll(entities)
                }
                Result.success(Unit)
            } else {
                Result.failure(Exception("Violations API error: ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun mapToDomain(entity: EvidenceEntity): Evidence {
        return Evidence(
            id = entity.id,
            frameId = entity.frameId,
            deviceId = entity.deviceId,
            timestamp = entity.timestamp,
            violationType = ViolationType.fromCode(entity.violationType),
            violationLabel = entity.violationLabel,
            plateNumber = entity.plateNumber,
            trackId = entity.trackId,
            confidence = entity.confidence,
            helmetDetected = entity.helmetDetected,
            riderCount = entity.riderCount,
            boxLeft = entity.boxLeft,
            boxTop = entity.boxTop,
            boxRight = entity.boxRight,
            boxBottom = entity.boxBottom,
            plateBoxLeft = entity.plateBoxLeft,
            plateBoxTop = entity.plateBoxTop,
            plateBoxRight = entity.plateBoxRight,
            plateBoxBottom = entity.plateBoxBottom,
            gpsData = GpsData(
                latitude = entity.latitude,
                longitude = entity.longitude,
                accuracy = entity.accuracy,
                speed = 0f,
                heading = 0f,
                altitude = 0.0,
                timestamp = entity.timestamp
            ),
            originalImagePath = entity.originalImagePath,
            annotatedImagePath = entity.annotatedImagePath,
            isSynced = entity.isSynced,
            createdAt = entity.createdAt,
            notes = entity.notes
        )
    }

    override suspend fun downloadImage(url: String): ByteArray? {
        return withContext(Dispatchers.IO) {
            try {
                val response = apiService.downloadFile(url)
                if (response.isSuccessful) {
                    response.body()?.bytes()
                } else {
                    null
                }
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }
    }

    override suspend fun downloadExportZip(violationType: String?, isValidated: Boolean?): ByteArray? {
        return withContext(Dispatchers.IO) {
            try {
                val response = apiService.exportViolations(violationType, isValidated)
                if (response.isSuccessful) {
                    response.body()?.bytes()
                } else {
                    null
                }
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }
    }
}
