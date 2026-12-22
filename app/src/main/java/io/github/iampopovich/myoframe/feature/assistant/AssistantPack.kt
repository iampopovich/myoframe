package io.github.iampopovich.myoframe.feature.assistant

import androidx.annotation.StringRes
import io.github.iampopovich.aikit.agent.DomainPack
import io.github.iampopovich.aikit.agent.Expert
import io.github.iampopovich.aikit.core.AiDescription
import io.github.iampopovich.aikit.core.AiTool
import io.github.iampopovich.aikit.core.AiToolException
import io.github.iampopovich.aikit.core.aiTool
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.catalog.model.MuscleRole
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.wellbeing.PromptKey
import io.github.iampopovich.myoframe.wellbeing.PromptTexts
import kotlinx.serialization.Serializable

/** Experts of the assistant. [id] names the notes of the expert on disk: never rename it. */
enum class AssistantExpert(
    val id: String,
    @param:StringRes val title: Int,
    val focus: PromptKey,
    val role: PromptKey,
    val limits: PromptKey,
    val usesCatalog: Boolean,
) {
    TRAUMA("trauma", R.string.expert_trauma, PromptKey.EXPERT_TRAUMA_FOCUS, PromptKey.EXPERT_TRAUMA_ROLE, PromptKey.EXPERT_TRAUMA_LIMITS, true),
    REHAB("rehab", R.string.expert_rehab, PromptKey.EXPERT_REHAB_FOCUS, PromptKey.EXPERT_REHAB_ROLE, PromptKey.EXPERT_REHAB_LIMITS, true),
    PSYCHOLOGY("psychology", R.string.expert_psychology, PromptKey.EXPERT_PSYCHOLOGY_FOCUS, PromptKey.EXPERT_PSYCHOLOGY_ROLE, PromptKey.EXPERT_PSYCHOLOGY_LIMITS, false),
}

const val FIND_EXERCISES = "find_exercises"

/** What makes the shared assistant (android-ai-kit) the assistant of this app, in the language of [texts]. */
fun assistantPack(texts: PromptTexts, title: (AssistantExpert) -> String, findExercises: AiTool) = DomainPack(
    instructions = texts[PromptKey.CHAT_ROLE],
    experts = AssistantExpert.entries.map { e ->
        Expert(e.id, title(e), texts[e.focus], texts[e.role], texts[e.limits], tools = if (e.usesCatalog) setOf(findExercises.name) else emptySet())
    },
    tools = listOf(findExercises),
    remember = texts[PromptKey.REMEMBER],
)

@Serializable
private class FindExercisesArgs(
    @AiDescription("One to three words: exercise, muscle or equipment, in English or in the language of the app. All words must match.") val query: String,
)

/** The exercise library for the model, so that it names exercises the user can open in the app. */
fun findExercisesTool(index: suspend () -> LibraryIndex.Index): AiTool = aiTool<FindExercisesArgs>(
    FIND_EXERCISES,
    "Searches the exercise catalog of the app: names, equipment, level, working and stretched muscles, technique.",
    usesUserData = false,
) { args ->
    if (args.query.isBlank()) throw AiToolException("query is empty.")
    val i = index()
    i.search.search(args.query).take(5).joinToString("\n\n") { describe(it, i.language) }.ifEmpty { "Nothing found. Try fewer or other words." }
}

private fun describe(e: Exercise, language: String): String = buildString {
    appendLine(listOf(e.name[language], e.category, e.equipment, e.level).joinToString(" | "))
    MuscleRole.entries.forEach { role ->
        val muscles = e.musclesWith(role)
        if (muscles.isNotEmpty()) appendLine(role.name.lowercase() + ": " + muscles.joinToString { it.muscle.id })
    }
    append(e.instructions[language].joinToString(" "))
}
