package io.github.iampopovich.myoframe.wellbeing.data

import io.github.iampopovich.myoframe.tracker.data.BodyWeightEntity
import io.github.iampopovich.myoframe.tracker.data.SessionEntity
import io.github.iampopovich.myoframe.tracker.data.SetEntity
import io.github.iampopovich.myoframe.tracker.data.TrackerDao
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Raw records of one period, exactly as stored; input of [PromptBuilder]. */
data class PromptData(
    val entries: List<MoodEntryEntity> = emptyList(),
    val sessions: List<SessionEntity> = emptyList(),
    val sets: List<SetEntity> = emptyList(),
    val weights: List<BodyWeightEntity> = emptyList(),
    val checks: List<WellbeingCheckEntity> = emptyList(),
    val reactions: List<ReactionTestEntity> = emptyList(),
) {
    /** No record at all in the period: nothing to send to the model. */
    fun isEmpty(): Boolean = entries.isEmpty() && sessions.isEmpty() && weights.isEmpty() && checks.isEmpty() && reactions.isEmpty()
}

@Singleton
class WellbeingRepository @Inject constructor(
    private val dao: WellbeingDao,
    private val tracker: TrackerDao,
) {
    val entries: Flow<List<MoodEntryEntity>> = dao.entries()
    val checks: Flow<List<WellbeingCheckEntity>> = dao.checks()
    val reactions: Flow<List<ReactionTestEntity>> = dao.reactions()
    val reports: Flow<List<LlmReportEntity>> = dao.reports()

    fun entriesOfSession(sessionId: Long) = dao.entriesOfSession(sessionId)
    suspend fun entry(id: Long) = dao.entry(id)

    /** Inserts a new entry ([MoodEntryEntity.id] == 0) or updates an existing one. */
    suspend fun save(e: MoodEntryEntity): Long {
        // A session without sets is dropped at the finish: keep the entry, without the link.
        val entry = if (e.sessionId != null && tracker.session(e.sessionId) == null) e.copy(sessionId = null) else e
        return if (entry.id == 0L) dao.insertEntry(entry) else entry.id.also { dao.updateEntry(entry) }
    }
    suspend fun delete(e: MoodEntryEntity) = dao.deleteEntry(e)

    suspend fun saveWho5(answers: List<Int>) =
        dao.insertCheck(WellbeingCheckEntity(at = System.currentTimeMillis(), instrument = WellbeingCheckEntity.WHO5, answers = answers.joinToString(",")))
    suspend fun delete(c: WellbeingCheckEntity) = dao.deleteCheck(c)

    suspend fun saveReaction(trials: List<Long?>) =
        dao.insertReaction(ReactionTestEntity(at = System.currentTimeMillis(), trialsMs = trials.joinToString(",") { it?.toString() ?: "F" }))
    suspend fun delete(r: ReactionTestEntity) = dao.deleteReaction(r)

    suspend fun saveReport(provider: String, prompt: String, response: String): Long =
        dao.insertReport(LlmReportEntity(at = System.currentTimeMillis(), provider = provider, prompt = prompt, response = response))
    fun report(id: Long): Flow<LlmReportEntity?> = dao.report(id)
    suspend fun delete(r: LlmReportEntity) = dao.deleteReport(r)

    /**
     * Everything recorded from the start of [from] to the end of [to] (local days, both included). Records
     * dated after [to] (a wrong clock) are left out. Plain selects, nothing computed.
     */
    suspend fun between(from: LocalDate, to: LocalDate, zone: ZoneId = ZoneId.systemDefault()): PromptData {
        val (start, until) = bounds(from, to, zone)
        return PromptData(
            entries = dao.entriesBetween(start, until),
            sessions = tracker.sessionsBetween(start, until),
            sets = tracker.setsOfSessionsBetween(start, until),
            weights = tracker.bodyWeightsBetween(from.toEpochDay(), to.toEpochDay()),
            checks = dao.checksBetween(start, until),
            reactions = dao.reactionsBetween(start, until),
        )
    }

    suspend fun latestReports(n: Int): List<LlmReportEntity> = dao.latestReports(n)

    /** Day of the oldest record of any kind (null = no records): whether the records cover an analysis period. */
    suspend fun earliestDay(zone: ZoneId = ZoneId.systemDefault()): LocalDate? {
        val ms = listOfNotNull(dao.firstEntryAt(), dao.firstCheckAt(), dao.firstReactionAt(), dao.firstSessionAt()).minOrNull()
        val days = listOfNotNull(ms?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }, dao.firstWeightDay()?.let(LocalDate::ofEpochDay))
        return days.minOrNull()
    }

    companion object {
        /** [from] 00:00 (inclusive) .. the day after [to] 00:00 (exclusive), epoch ms in [zone]. */
        fun bounds(from: LocalDate, to: LocalDate, zone: ZoneId): Pair<Long, Long> =
            from.atStartOfDay(zone).toInstant().toEpochMilli() to to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
}
