package io.github.iampopovich.myoframe.tracker.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A named list of exercises with targets ("Push day"). */
@Entity(tableName = "routine")
data class RoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

/** One exercise of a routine: [sets] x [repsMin]..[repsMax] (double progression range). */
@Entity(
    tableName = "routine_slot",
    foreignKeys = [ForeignKey(RoutineEntity::class, ["id"], ["routineId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("routineId")],
)
data class RoutineSlotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val routineId: Long,
    val position: Int,
    val exerciseId: String,
    val sets: Int = 3,
    val repsMin: Int = 8,
    val repsMax: Int = 12,
)

/** Which routine is planned for a weekday (1 = Monday .. 7 = Sunday, ISO). */
@Entity(tableName = "week_plan")
data class WeekPlanEntity(
    @PrimaryKey val weekday: Int,
    val routineId: Long?,
)

@Entity(tableName = "session")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long? = null,
    val routineId: Long? = null,
    val note: String = "",
    /** Session RPE 0..10 asked at the finish (Foster sRPE), raw. */
    val rpe: Int? = null,
)

/** One logged set. [kind]: work or warmup (warm-ups do not count for 1RM and progression). */
@Entity(
    tableName = "set_entry",
    foreignKeys = [ForeignKey(SessionEntity::class, ["id"], ["sessionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("sessionId"), Index("exerciseId")],
)
data class SetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: String,
    val position: Int,
    val kind: String = KIND_WORK,
    val weight: Double? = null,
    val reps: Int? = null,
    val durationS: Int? = null,
    val rir: Int? = null,
    val createdAt: Long,
) {
    companion object {
        const val KIND_WORK = "work"
        const val KIND_WARMUP = "warmup"
    }
}

@Entity(tableName = "body_weight")
data class BodyWeightEntity(
    @PrimaryKey val epochDay: Long,
    val kg: Double,
)
/**
 * A video file in app-specific storage. Recorded from a workout it belongs to the session and
 * the exercise, and gets [setId] when the next set of that exercise is logged.
 */
@Entity(
    tableName = "media",
    foreignKeys = [ForeignKey(SessionEntity::class, ["id"], ["sessionId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("sessionId"), Index("setId")],
)
data class MediaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val path: String,
    val sessionId: Long? = null,
    val exerciseId: String? = null,
    val setId: Long? = null,
    val durationMs: Long = 0,
    val createdAt: Long,
)
/**
 * Raw pose of a video (spec 6, PoseTrack). Keyed by the video URI; [blob] is the PoseTrack JSON
 * compressed with deflate (~100 KB per minute at 15 fps). Kept even when the video is deleted.
 * [displayName] = the file name as the user knows it, resolved when the video was imported (v5);
 * [durationMs] = time of the last analysed frame; [repSpec] = the exercise the user picked for it.
 */
@Entity(tableName = "pose_track")
data class PoseTrackEntity(
    @PrimaryKey val videoUri: String,
    val model: String,
    val frameCount: Int,
    val analysisMs: Long,
    val createdAt: Long,
    @androidx.room.ColumnInfo(typeAffinity = androidx.room.ColumnInfo.BLOB) val blob: ByteArray,
    val displayName: String? = null,
    val durationMs: Long? = null,
    val repSpec: String? = null,
)
