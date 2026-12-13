package io.github.iampopovich.myoframe.tracker.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PoseDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(p: PoseTrackEntity)
    @Query("SELECT * FROM pose_track WHERE videoUri = :uri") suspend fun get(uri: String): PoseTrackEntity?
    @Query("SELECT videoUri, frameCount, createdAt, displayName, durationMs, repSpec, model FROM pose_track ORDER BY createdAt DESC")
    fun infos(): Flow<List<PoseTrackInfo>>
    @Query("SELECT videoUri, frameCount, createdAt, displayName, durationMs, repSpec, model FROM pose_track ORDER BY createdAt")
    suspend fun allInfos(): List<PoseTrackInfo>
    @Query("SELECT repSpec FROM pose_track WHERE videoUri = :uri") suspend fun repSpec(uri: String): String?
    @Query("UPDATE pose_track SET repSpec = :spec WHERE videoUri = :uri") suspend fun setRepSpec(uri: String, spec: String?)
}
