package io.github.iampopovich.myoframe.settings

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingDao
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

/** The JSON export of Settings > Data: workouts always, wellbeing only with the Privacy switch on. */
class DataExport @Inject constructor(
    private val tracker: TrackerRepository,
    private val wellbeing: WellbeingDao,
    private val settings: AppSettings,
) {
    suspend fun json(): String {
        if (!settings.wellbeingInExport.value) return tracker.exportJson()
        val t = tracker
        val extra: Map<String, JsonElement> = mapOf(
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
        )
        return tracker.exportJson(extra)
    }
}
