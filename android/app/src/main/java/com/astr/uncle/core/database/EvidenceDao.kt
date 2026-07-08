package com.astr.uncle.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.astr.uncle.data.local.entities.EvidenceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EvidenceDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(evidence: EvidenceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(evidenceList: List<EvidenceEntity>)

    @Query("SELECT * FROM evidence ORDER BY timestamp DESC")
    fun getAllFlow(): Flow<List<EvidenceEntity>>

    @Query("SELECT * FROM evidence WHERE id = :id")
    suspend fun getById(id: String): EvidenceEntity?

    @Query("SELECT * FROM evidence WHERE violationType = :type ORDER BY timestamp DESC")
    fun getByViolationType(type: String): Flow<List<EvidenceEntity>>

    @Query("SELECT * FROM evidence WHERE plateNumber LIKE '%' || :query || '%' OR violationLabel LIKE '%' || :query || '%' ORDER BY timestamp DESC")
    fun search(query: String): Flow<List<EvidenceEntity>>

    @Query("SELECT * FROM evidence WHERE timestamp BETWEEN :startMs AND :endMs ORDER BY timestamp DESC")
    fun getByDateRange(startMs: Long, endMs: Long): Flow<List<EvidenceEntity>>

    @Query("SELECT COUNT(*) FROM evidence")
    fun getTotalCountFlow(): Flow<Int>

    @Query("SELECT COUNT(*) FROM evidence WHERE violationType = :type")
    suspend fun getCountByType(type: String): Int

    @Query("SELECT COUNT(*) FROM evidence WHERE timestamp >= :sinceMs")
    suspend fun getCountSince(sinceMs: Long): Int

    @Query("DELETE FROM evidence WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM evidence")
    suspend fun deleteAll()

    @Query("UPDATE evidence SET isSynced = 1 WHERE id = :id")
    suspend fun markSynced(id: String)

    @Query("SELECT * FROM evidence WHERE frameId = :frameId LIMIT 1")
    suspend fun getByFrameId(frameId: String): EvidenceEntity?
}
