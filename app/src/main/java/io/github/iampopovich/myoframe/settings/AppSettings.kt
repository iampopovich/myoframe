package io.github.iampopovich.myoframe.settings

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.myoframe.tracker.data.PoseDao
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingDao
import io.github.iampopovich.myoframe.wellbeing.data.ProfileDao
import io.github.iampopovich.aikit.core.AiKit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import javax.inject.Inject
import javax.inject.Singleton

/** App-level preferences (Settings screen). Small and synchronous: plain SharedPreferences. */
@Singleton
class AppSettings @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)

    private val _wellbeingInExport = MutableStateFlow(prefs.getBoolean(KEY_WELLBEING_EXPORT, false))
    /** Wellbeing records are sensitive: they go into the export file only when the user turns this on (spec 4.10). */
    val wellbeingInExport: StateFlow<Boolean> = _wellbeingInExport.asStateFlow()

    fun setWellbeingInExport(on: Boolean) {
        prefs.edit { putBoolean(KEY_WELLBEING_EXPORT, on) }
        _wellbeingInExport.value = on
    }

    private companion object {
        const val KEY_WELLBEING_EXPORT = "wellbeing_in_export"
    }
}

/**
 * The JSON export of Settings > Data: workouts and the list of video analyses (metadata only, never pose
 * frames) always; wellbeing records and the assistant's reports only with the Privacy switch on.
 */
class DataExport @Inject constructor(
    private val tracker: TrackerRepository,
    private val wellbeing: WellbeingDao,
    private val poses: PoseDao,
    private val profiles: ProfileDao,
    private val kit: AiKit,
    private val settings: AppSettings,
) {
    suspend fun json(): String {
        val t = tracker
        val videos = JsonArray(poses.allInfos().map {
            t.exportObject(
                "analysedAt" to it.createdAt, "fileName" to it.displayName, "durationMs" to it.durationMs,
                "frameCount" to it.frameCount, "exercise" to it.repSpec, "model" to it.model,
            )
        })
        if (!settings.wellbeingInExport.value) return tracker.exportJson(mapOf("videoAnalyses" to videos))
        currentCoroutineContext().ensureActive()
        val extra: Map<String, JsonElement> = mapOf(
            "videoAnalyses" to videos,
            "wellbeingEntries" to JsonArray(wellbeing.allEntries().map {
                t.exportObject(
                    "id" to it.id, "at" to it.at, "kind" to it.kind, "sessionId" to it.sessionId, "mood" to it.mood,
                    "energy" to it.energy, "calm" to it.calm, "stress" to it.stress, "motivation" to it.motivation,
                    "focus" to it.focus, "cognitiveLoad" to it.cognitiveLoad, "sleepH" to it.sleepH, "sleepQ" to it.sleepQ,
                    "hooperSleep" to it.hooperSleep, "hooperStress" to it.hooperStress, "hooperFatigue" to it.hooperFatigue,
                    "hooperDoms" to it.hooperDoms, "tags" to it.tagList, "note" to it.note,
                )
            }),
            "questionnaires" to JsonArray(wellbeing.allChecks().map { t.exportObject("id" to it.id, "at" to it.at, "instrument" to it.instrument, "answers" to it.answers) }),
            "reactionTests" to JsonArray(wellbeing.allReactions().map { t.exportObject("id" to it.id, "at" to it.at, "trialsMs" to it.trialsMs) }),
            // The assistant's answers as saved (the internal request is not exported).
            "assistantReports" to JsonArray(wellbeing.allReports().map { t.exportObject("id" to it.id, "at" to it.at, "provider" to it.provider, "response" to it.response) }),
            // v0.18: the profile as typed, the assistant memory (every version, verbatim) and its summaries.
            "athleteProfile" to (profiles.profileOnce()?.let {
                t.exportObject("goals" to it.goals, "injuries" to it.injuries, "preferences" to it.preferences, "equipment" to it.equipment, "notes" to it.notes, "updatedAt" to it.updatedAt)
            } ?: kotlinx.serialization.json.JsonNull),
            "assistantMemory" to JsonArray(kit.memory.all().flatMap { (doc, versions) ->
                versions.map { t.exportObject("document" to doc, "version" to it.id, "at" to it.at, "source" to it.source.name, "text" to it.text) }
            }),
            "assistantSummaries" to JsonArray(kit.summaries.list().map { t.exportObject("from" to it.from, "to" to it.to, "at" to it.at, "text" to it.text) }),
        )
        currentCoroutineContext().ensureActive()
        return tracker.exportJson(extra)
    }
}
