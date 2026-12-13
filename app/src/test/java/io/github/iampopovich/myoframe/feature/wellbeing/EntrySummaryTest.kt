package io.github.iampopovich.myoframe.feature.wellbeing

import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class EntrySummaryTest {
    private val labels = EntryLabels(
        mood = "Mood", energy = "Energy", calm = "Calm", stress = "Stress", motivation = "Motivation", focus = "Focus",
        load = "Mental load", loadLow = "Low", loadMid = "Medium", loadHigh = "High", sleepHours = "Hours slept",
        sleepQuality = "Sleep quality", hooper = "Hooper", hooperSleep = "Sleep", hooperStress = "Stress",
        hooperFatigue = "Fatigue", hooperDoms = "Soreness",
    )

    @Test
    fun `every stored value is shown, untouched ones are left out`() {
        val e = MoodEntryEntity(
            at = 0, mood = -3, stress = 5, cognitiveLoad = "high", sleepH = 7.5, hooperSleep = 6, hooperDoms = 1,
            tags = "low\nmy word", note = "text",
        )
        assertEquals(
            "Mood -3 · Stress 5 · Mental load High · Hours slept 7.5 · Hooper: Sleep 6, Soreness 1 · LOW, my word · text",
            entrySummary(e, labels, Locale.US) { if (it == "low") "LOW" else it },
        )
    }

    @Test
    fun `an entry with only Hooper or mental load is not blank`() {
        assertEquals("Hooper: Fatigue 7", entrySummary(MoodEntryEntity(at = 0, hooperFatigue = 7), labels, Locale.US) { it })
        assertEquals("Mental load Low", entrySummary(MoodEntryEntity(at = 0, cognitiveLoad = "low"), labels, Locale.US) { it })
        assertEquals("", entrySummary(MoodEntryEntity(at = 0), labels, Locale.US) { it })
    }

    @Test
    fun `hours follow the app locale, zero stays zero`() {
        assertEquals("Hours slept 7,5", entrySummary(MoodEntryEntity(at = 0, sleepH = 7.5), labels, Locale.forLanguageTag("ru")) { it })
        assertEquals("Mood +3 · Hours slept 0", entrySummary(MoodEntryEntity(at = 0, sleepH = 0.0, mood = 3), labels, Locale.US) { it })
    }
}
