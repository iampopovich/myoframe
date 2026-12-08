package io.github.iampopovich.myoframe.catalog

import io.github.iampopovich.myoframe.catalog.data.CatalogRepository
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.catalog.model.Muscle
import io.github.iampopovich.myoframe.catalog.model.MuscleRole
import io.github.iampopovich.myoframe.catalog.search.ExerciseSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Checks the real bundled catalog: markup sanity and search behaviour on it. */
class CatalogTest {
    private val all: List<Exercise> by lazy {
        val file = listOf("src/main/assets/catalog/exercises.json", "app/src/main/assets/catalog/exercises.json")
            .map(::File).first { it.exists() }
        CatalogRepository.parse(file.readText())
    }

    private fun byName(name: String) = all.first { it.name["en"] == name }
    private fun roles(e: Exercise, m: Muscle) = e.muscles.filter { it.muscle == m }.map { it.role }.toSet()

    @Test
    fun `catalog is complete and every exercise has muscles`() {
        assertTrue(all.size > 850)
        assertTrue(all.all { it.muscles.isNotEmpty() })
        assertEquals(all.size, all.map { it.id }.toSet().size)
    }

    @Test
    fun `romanian deadlift stretches hamstrings under load`() {
        val rdl = byName("Romanian Deadlift")
        assertTrue(MuscleRole.STRETCHED in roles(rdl, Muscle.HAMSTRINGS))
    }

    @Test
    fun `stretches have no prime movers, own stretches are in Russian`() {
        assertTrue(all.filter { it.category == "stretching" }.all { e -> e.musclesWith(MuscleRole.PRIME).isEmpty() })
        val quad = all.first { it.id == "mf_standing_quad_stretch" }
        assertEquals("Растяжка квадрицепса стоя", quad.name["ru"])
        assertTrue(quad.hold)
    }

    private val search by lazy { ExerciseSearch(all, "ru") }
    private fun top(q: String, n: Int = 5) = search.search(q).take(n).map { it.name["en"] }

    @Test
    fun `gym abbreviations`() {
        assertTrue(top("rdl").toString(), "Romanian Deadlift" in top("rdl"))
        assertTrue(top("db bench").toString(), "Dumbbell Bench Press" in top("db bench"))
        assertTrue(top("ohp").toString(), "Standing Military Press" in top("ohp", 10))
    }

    @Test
    fun `typos, prefixes and Russian`() {
        assertTrue(top("romanain deadlift").toString(), "Romanian Deadlift" in top("romanain deadlift"))
        assertTrue(top("присед").toString(), top("присед").any { it!!.contains("Squat") })
        assertTrue(top("румынская").toString(), "Romanian Deadlift" in top("румынская"))
    }

    @Test
    fun `every query word must match`() {
        assertTrue(search.search("deadlift zzzzzz").isEmpty())
    }
}
