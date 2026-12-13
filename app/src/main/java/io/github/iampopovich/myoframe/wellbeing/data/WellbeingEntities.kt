package io.github.iampopovich.myoframe.wellbeing.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.iampopovich.myoframe.tracker.data.SessionEntity

/**
 * One wellbeing record (spec 4.10). Every value is optional and stored exactly as entered:
 * the app never derives anything from it (no scores, trends or advice). Analysis happens only
 * in an LLM, through the prompt builder.
 *
 * Scales: mood -3..3 (low -> high), energy/calm/stress/motivation/focus/sleepQ 1..5,
 * hooper* 1..7 (Hooper index), cognitiveLoad low|mid|high, sleepH hours.
 * [tags] is a newline-separated list of built-in tag ids and free-text tags.
 */
@Entity(
    tableName = "mood_entry",
    foreignKeys = [ForeignKey(SessionEntity::class, ["id"], ["sessionId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("sessionId"), Index("at")],
)
data class MoodEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val kind: String = KIND_ADHOC,
    val sessionId: Long? = null,
    val mood: Int? = null,
    val energy: Int? = null,
    val calm: Int? = null,
    val stress: Int? = null,
    val motivation: Int? = null,
    val focus: Int? = null,
    val cognitiveLoad: String? = null,
    val sleepH: Double? = null,
    val sleepQ: Int? = null,
    val hooperSleep: Int? = null,
    val hooperStress: Int? = null,
    val hooperFatigue: Int? = null,
    val hooperDoms: Int? = null,
    val tags: String = "",
    val note: String = "",
) {
    val tagList: List<String> get() = tags.split('\n').filter { it.isNotBlank() }

    companion object {
        const val KIND_MORNING = "morning"
        const val KIND_PRE = "pre"
        const val KIND_POST = "post"
        const val KIND_ADHOC = "adhoc"
    }
}

/** A questionnaire filled in (WHO-5 so far). [answers]: comma-separated raw item answers, no score. */
@Entity(tableName = "wellbeing_check", indices = [Index("at")])
data class WellbeingCheckEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val instrument: String,
    val answers: String,
) {
    companion object {
        const val WHO5 = "who5"
    }
}

/**
 * A reaction test run (PVT-like). [trialsMs]: comma-separated reaction times in ms in order;
 * a false start (tap before the signal) is stored as "F". No median, no lapse count.
 */
@Entity(tableName = "reaction_test", indices = [Index("at")])
data class ReactionTestEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val trialsMs: String,
)

/** An LLM answer kept verbatim together with the prompt that produced it. */
@Entity(tableName = "llm_report", indices = [Index("at")])
data class LlmReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val provider: String,
    val prompt: String,
    val response: String,
)
