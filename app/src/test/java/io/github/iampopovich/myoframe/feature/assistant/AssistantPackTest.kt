package io.github.iampopovich.myoframe.feature.assistant

import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.catalog.model.ExerciseMuscle
import io.github.iampopovich.myoframe.catalog.model.LocalizedText
import io.github.iampopovich.myoframe.catalog.model.Muscle
import io.github.iampopovich.myoframe.catalog.model.MuscleRole
import io.github.iampopovich.myoframe.catalog.search.ExerciseSearch
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.wellbeing.TestPrompts
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantPackTest {
    private val squat = Exercise(
        "squat", LocalizedText(mapOf("en" to "Goblet Squat", "ru" to "Кубковый присед")), "strength", "dumbbell", "beginner", null, null, false,
        LocalizedText(mapOf("en" to listOf("Sit down.", "Stand up."))),
        listOf(ExerciseMuscle(Muscle.entries.first(), MuscleRole.PRIME, 1f)), "test",
    )
    private val tool = findExercisesTool { LibraryIndex.Index("ru", listOf(squat), ExerciseSearch(listOf(squat), "ru")) }
    private fun find(q: String) = runBlocking { tool.call(buildJsonObject { put("query", JsonPrimitive(q)) }) }

    @Test
    fun `the pack is valid in both languages and the ids are stable`() {
        listOf(TestPrompts.en, TestPrompts.ru).forEach { texts ->
            val pack = assistantPack(texts, { it.name }, tool)
            // The ids name the notes of the experts on disk.
            assertEquals(listOf("trauma", "rehab", "psychology"), pack.experts.map { it.id })
            assertTrue(pack.experts.all { it.boundaries.isNotBlank() })
            // The way out in a crisis must survive every edit of the texts.
            assertTrue("112" in pack.experts.last().boundaries)
            // And it must not turn into a note that is sent with every question.
            assertTrue(Regex("suicide|самоубийстве").containsMatchIn(pack.remember))
        }
    }

    @Test
    fun `the catalog is searched in the app language with technique and muscles`() {
        val found = find("присед")
        assertTrue(found, found.startsWith("Кубковый присед | strength | dumbbell | beginner\nprime: " + Muscle.entries.first().id))
        assertTrue("Sit down. Stand up." in found)
        assertTrue("Nothing found" in find("rowing"))
    }
}
