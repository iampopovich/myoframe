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
    @Query("SELECT videoUri, frameCount, createdAt FROM pose_track ORDER BY createdAt DESC") fun infos(): Flow<List<PoseTrackInfo>>
}
