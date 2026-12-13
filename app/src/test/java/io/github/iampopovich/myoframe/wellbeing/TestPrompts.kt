package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.myoframe.l10n.StringsXml
import io.github.iampopovich.myoframe.tracker.data.BodyWeightEntity
import io.github.iampopovich.myoframe.tracker.data.SessionEntity
import io.github.iampopovich.myoframe.tracker.data.SetEntity
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import io.github.iampopovich.myoframe.wellbeing.data.PromptData
import io.github.iampopovich.myoframe.wellbeing.data.ReactionTestEntity
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingCheckEntity
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

/** Prompt texts read from res/values*\/llm_prompts.xml, plus shared sample records. */
object TestPrompts {
    private fun load(folder: String): PromptTexts {
        val strings = StringsXml.load(File("src/main/res"), folder).strings
        return PromptTexts.load { strings[it.resName] ?: error("${it.resName} missing in $folder") }
    }

    val en: PromptTexts by lazy { load("values") }
    val ru: PromptTexts by lazy { load("values-ru") }

    val zone: ZoneOffset = ZoneOffset.UTC
    fun ms(h: Int, m: Int = 0) = LocalDate.of(2026, 12, 13).atTime(h, m).toInstant(zone).toEpochMilli()

    val data = PromptData(
        entries = listOf(
            MoodEntryEntity(id = 1, at = ms(7), kind = MoodEntryEntity.KIND_MORNING, mood = -2, energy = 2, hooperFatigue = 6, sleepH = 5.5,
                cognitiveLoad = "high", tags = "low\nheavy head", note = "slept badly\nwork deadline"),
            MoodEntryEntity(id = 2, at = ms(18), kind = MoodEntryEntity.KIND_PRE, sessionId = 5, mood = 0),
            MoodEntryEntity(id = 3, at = ms(19, 10), kind = MoodEntryEntity.KIND_POST, sessionId = 5, mood = 2, energy = 4),
        ),
        sessions = listOf(SessionEntity(id = 5, startedAt = ms(18, 5), endedAt = ms(19, 5), rpe = 7)),
        sets = listOf(
            SetEntity(sessionId = 5, exerciseId = "squat", position = 0, kind = SetEntity.KIND_WARMUP, weight = 40.0, reps = 10, createdAt = 0),
            SetEntity(sessionId = 5, exerciseId = "squat", position = 1, weight = 80.0, reps = 8, rir = 2, createdAt = 0),
            SetEntity(sessionId = 5, exerciseId = "plank", position = 2, durationS = 60, createdAt = 0),
        ),
        weights = listOf(BodyWeightEntity(LocalDate.of(2026, 12, 13).toEpochDay(), 109.5)),
        checks = listOf(WellbeingCheckEntity(at = ms(20), instrument = "who5", answers = "1,2,1,0,2")),
        reactions = listOf(ReactionTestEntity(at = ms(21), trialsMs = "312,F,287")),
    )

    val names: (String) -> String = { if (it == "squat") "Barbell Squat" else it }
}
