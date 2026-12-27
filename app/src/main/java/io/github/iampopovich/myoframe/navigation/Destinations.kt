package io.github.iampopovich.myoframe.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Today
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey
import io.github.iampopovich.myoframe.R
import kotlinx.serialization.Serializable

/**
 * Four top-level screens (regroup of v0.16.0): Today = what I do now, Diary = what happened,
 * Plan = what next, Assistant = all AI. Settings, Help and About sit behind the overflow menu.
 */
@Serializable
enum class TopLevel(@StringRes val label: Int, val icon: ImageVector) : NavKey {
    Today(R.string.tab_today, Icons.Outlined.Today),
    Diary(R.string.tab_diary, Icons.AutoMirrored.Outlined.EventNote),
    Plan(R.string.tab_plan, Icons.Outlined.CalendarMonth),
    /** All AI features: one-tap analysis, chat, history. */
    Assistant(R.string.tab_assistant, Icons.Outlined.AutoAwesome),
}

/** The running workout as a full-screen flow (opened by Start/Continue or the mini-bar). */
@Serializable
data object ActiveWorkoutKey : NavKey

/** All records of one day (a card of the Diary). */
@Serializable
data class DiaryDayKey(val epochDay: Long) : NavKey

/** A finished workout from the Diary. */
@Serializable
data class SessionKey(val id: Long) : NavKey

/** Body weight entries as a chart and a list (from the Today weight card). */
@Serializable
data object WeightKey : NavKey

/** Pose analysis of a video; [pick] opens the system video picker right away (+ -> Video for analysis). */
@Serializable
data class ReviewKey(val pick: Boolean = false) : NavKey

/** Exercise library, optionally filtered by a muscle id. */
@Serializable
data class LibraryKey(val muscle: String? = null, val pick: Boolean = false) : NavKey

@Serializable
data class RoutineKey(val id: Long) : NavKey

/** Camera for a set of [exerciseId] in [sessionId]. */
@Serializable
data class RecordKey(val sessionId: Long, val exerciseId: String) : NavKey

@Serializable
data class ExerciseKey(val id: String) : NavKey

/** New wellbeing entry of [kind] (optionally tied to a session), or editing [entryId]. */
@Serializable
data class CheckInKey(val kind: String, val sessionId: Long? = null, val entryId: Long? = null) : NavKey

@Serializable
data object Who5Key : NavKey

@Serializable
data object ReactionKey : NavKey

/** Assistant connection wizard (provider, key, model) from :aikit. */
@Serializable
data object AiSettingsKey : NavKey

@Serializable
data object AssistantChatKey : NavKey

/** A saved analysis from the assistant. */
@Serializable
data class ReportKey(val id: Long) : NavKey

/** Athlete profile (what the assistant should know, typed by the user). */
@Serializable
data object ProfileKey : NavKey

/** "What the assistant remembers" (aikit memory screen). */
@Serializable
data object MemoryKey : NavKey

/** Skills the assistant learned. */
@Serializable
data object SkillsKey : NavKey

/** Plans and reports the assistant saved. */
@Serializable
data object ArtifactsKey : NavKey

/** App settings; [section] scrolls to one section (contextual deep link, e.g. the Assistant gear). */
@Serializable
data class SettingsKey(val section: String? = null) : NavKey {
    companion object {
        const val ASSISTANT = "assistant"
        const val PRIVACY = "privacy"
        const val DATA = "data"
        const val LANGUAGE = "language"
    }
}

@Serializable
data object HelpKey : NavKey

@Serializable
data object AboutKey : NavKey
