package io.github.iampopovich.myoframe.feature.diary

import io.github.iampopovich.myoframe.tracker.data.BodyWeightEntity
import io.github.iampopovich.myoframe.tracker.data.SessionEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiaryEmptyStateTest {
    private val workout = DiaryItem.Workout(SessionEntity(id = 1, startedAt = 1_000, endedAt = 2_000), sets = 3)
    private val weight = DiaryItem.Weight(BodyWeightEntity(epochDay = 20_000, kg = 80.0))

    @Test
    fun `no empty state while the records are still loading`() {
        DiaryFilter.entries.forEach { assertFalse(showEmptyState(null, it)) }
    }

    @Test
    fun `empty state only when the loaded records leave nothing for the filter`() {
        assertTrue(showEmptyState(emptyList(), DiaryFilter.All))
        assertFalse(showEmptyState(listOf(workout, weight), DiaryFilter.All))
        assertFalse(showEmptyState(listOf(workout), DiaryFilter.Workouts))
        assertTrue(showEmptyState(listOf(workout), DiaryFilter.Body))
        assertTrue(showEmptyState(listOf(weight), DiaryFilter.Wellbeing))
    }
}
