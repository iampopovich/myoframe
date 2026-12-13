package io.github.iampopovich.myoframe.wellbeing.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Plain reads and writes only: no aggregate queries by design (spec 4.10). */
@Dao
interface WellbeingDao {
    @Query("SELECT * FROM mood_entry ORDER BY at DESC") fun entries(): Flow<List<MoodEntryEntity>>
    @Query("SELECT * FROM mood_entry WHERE id = :id") suspend fun entry(id: Long): MoodEntryEntity?
    @Query("SELECT * FROM mood_entry WHERE sessionId = :sessionId") fun entriesOfSession(sessionId: Long): Flow<List<MoodEntryEntity>>
    @Query("SELECT * FROM mood_entry WHERE at >= :since ORDER BY at") suspend fun entriesSince(since: Long): List<MoodEntryEntity>
    @Insert suspend fun insertEntry(e: MoodEntryEntity): Long
    @Update suspend fun updateEntry(e: MoodEntryEntity)
    @Delete suspend fun deleteEntry(e: MoodEntryEntity)

    @Query("SELECT * FROM wellbeing_check ORDER BY at DESC") fun checks(): Flow<List<WellbeingCheckEntity>>
    @Query("SELECT * FROM wellbeing_check WHERE at >= :since ORDER BY at") suspend fun checksSince(since: Long): List<WellbeingCheckEntity>
    @Insert suspend fun insertCheck(c: WellbeingCheckEntity): Long
    @Delete suspend fun deleteCheck(c: WellbeingCheckEntity)

    @Query("SELECT * FROM reaction_test ORDER BY at DESC") fun reactions(): Flow<List<ReactionTestEntity>>
    @Query("SELECT * FROM reaction_test WHERE at >= :since ORDER BY at") suspend fun reactionsSince(since: Long): List<ReactionTestEntity>
    @Insert suspend fun insertReaction(r: ReactionTestEntity): Long
    @Delete suspend fun deleteReaction(r: ReactionTestEntity)

    @Query("SELECT * FROM llm_report ORDER BY at DESC") fun reports(): Flow<List<LlmReportEntity>>
    @Query("SELECT * FROM llm_report WHERE id = :id") fun report(id: Long): Flow<LlmReportEntity?>
    @Insert suspend fun insertReport(r: LlmReportEntity): Long
    @Delete suspend fun deleteReport(r: LlmReportEntity)

    // Export (only when "Include wellbeing in export" is on)
    @Query("SELECT * FROM mood_entry ORDER BY at") suspend fun allEntries(): List<MoodEntryEntity>
    @Query("SELECT * FROM wellbeing_check ORDER BY at") suspend fun allChecks(): List<WellbeingCheckEntity>
    @Query("SELECT * FROM reaction_test ORDER BY at") suspend fun allReactions(): List<ReactionTestEntity>
}
