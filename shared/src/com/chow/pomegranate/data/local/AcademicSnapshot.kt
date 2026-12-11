package com.chow.pomegranate.data.local

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Query
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "academic_snapshots", primaryKeys = ["userId", "key", "isDemo"])
data class AcademicSnapshotEntity(
    val userId: String,
    val key: String,
    val isDemo: Boolean,
    val payload: String,
    val syncedAtMillis: Long,
)

@Dao
interface AcademicSnapshotDao {
    @Query("SELECT * FROM academic_snapshots WHERE userId = :userId AND key = :key AND isDemo = :isDemo")
    suspend fun get(userId: String, key: String, isDemo: Boolean): AcademicSnapshotEntity?

    @Query("SELECT payload FROM academic_snapshots WHERE userId = :userId AND key = :key AND isDemo = :isDemo")
    fun observePayload(userId: String, key: String, isDemo: Boolean): Flow<String?>

    @Upsert
    suspend fun save(snapshot: AcademicSnapshotEntity)

    @Query("SELECT key FROM academic_snapshots WHERE userId = :userId AND isDemo = :isDemo AND substr(key, 1, length(:prefix)) = :prefix")
    fun observeKeys(userId: String, isDemo: Boolean, prefix: String): Flow<List<String>>

    @Query("DELETE FROM academic_snapshots WHERE userId = :userId AND isDemo = :isDemo AND key = :key")
    suspend fun delete(userId: String, isDemo: Boolean, key: String)
}
