package io.github.iampopovich.myoframe.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey
import io.github.iampopovich.myoframe.R
import kotlinx.serialization.Serializable

/** Top-level screens: the five of spec section 5 plus Settings (Alex, 08.12.2026) and Assistant (13.12.2026). */
@Serializable
enum class TopLevel(@StringRes val label: Int, val icon: ImageVector) : NavKey {
    Today(R.string.tab_today, Icons.Outlined.Today),
    Workout(R.string.tab_workout, Icons.Outlined.FitnessCenter),
    Review(R.string.tab_review, Icons.Outlined.VideoLibrary),
    Plan(R.string.tab_plan, Icons.Outlined.CalendarMonth),
    Body(R.string.tab_body, Icons.Outlined.AccessibilityNew),
    /** All AI features: one-tap analysis, chat, history, connection. */
    Assistant(R.string.tab_assistant, Icons.Outlined.AutoAwesome),
    Settings(R.string.tab_settings, Icons.Outlined.Settings),
}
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

/** Wellbeing journal (spec 4.10), opened from Today and Body. */
@Serializable
data object JournalKey : NavKey

/** New wellbeing entry of [kind] (optionally tied to a session), or editing [entryId]. */
@Serializable
data class CheckInKey(val kind: String, val sessionId: Long? = null, val entryId: Long? = null) : NavKey

@Serializable
data object Who5Key : NavKey

@Serializable
data object ReactionKey : NavKey

/** Assistant connection settings (provider, key, model). */
@Serializable
data object AiSettingsKey : NavKey

@Serializable
data object AssistantChatKey : NavKey

/** A saved analysis from the assistant. */
@Serializable
data class ReportKey(val id: Long) : NavKey
