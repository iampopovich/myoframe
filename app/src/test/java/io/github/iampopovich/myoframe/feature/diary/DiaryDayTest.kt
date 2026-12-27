package io.github.iampopovich.myoframe.feature.diary

import io.github.iampopovich.myoframe.tracker.data.BodyWeightEntity
import io.github.iampopovich.myoframe.tracker.data.SessionEntity
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DiaryDayTest {
    private val date = LocalDate.of(2026, 12, 27)
    private fun workout(id: Long, record: Boolean = false) = DiaryItem.Workout(SessionEntity(id = id, startedAt = id, endedAt = id + 1), sets = 3, record = record)
    private fun entry(id: Long, kind: String) = DiaryItem.Entry(MoodEntryEntity(id = id, at = id, kind = kind))

    @Test
    fun `each kind of record is one pictogram`() {
        val items = listOf(
            DiaryItem.Weight(BodyWeightEntity(date.toEpochDay(), 110.0)),
            entry(1, MoodEntryEntity.KIND_ADHOC), entry(2, MoodEntryEntity.KIND_PRE), entry(3, MoodEntryEntity.KIND_MORNING),
            workout(4), workout(5),
        )
        assertEquals(setOf(DiaryMark.Workout, DiaryMark.CheckIn, DiaryMark.Note, DiaryMark.Weight), dayCard(date, items).marks)
    }

    @Test
    fun `the cup is there when any workout of the day set a record`() {
        assertTrue(DiaryMark.Record in dayCard(date, listOf(workout(1), workout(2, record = true))).marks)
        assertFalse(DiaryMark.Record in dayCard(date, listOf(workout(1), entry(2, MoodEntryEntity.KIND_POST))).marks)
    }
}
