package io.github.iampopovich.myoframe.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v0.19.0: the language picker is a settings "list preference" (one row + a radio dialog) built from
 * [AppLanguage.entries], so it fits any number of languages; these checks keep that list complete.
 */
class AppLanguageTest {
    @Test
    fun `system default is the first option and the only one without a tag`() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.entries.first())
        assertNull(AppLanguage.SYSTEM.tag)
        assertTrue(AppLanguage.entries.drop(1).all { it.tag != null })
    }

    @Test
    fun `tags and labels are unique`() {
        assertEquals(AppLanguage.entries.size, AppLanguage.entries.map { it.tag }.toSet().size)
        assertEquals(AppLanguage.entries.size, AppLanguage.entries.map { it.label }.toSet().size)
    }

    @Test
    fun `a stored tag maps back to its option, unknown or none to system default`() {
        AppLanguage.entries.forEach { assertEquals(it, AppLanguage.fromTag(it.tag)) }
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("xx"))
    }

    @Test
    fun `every translated values folder is offered in the picker`() {
        val translated = File("src/main/res").listFiles().orEmpty()
            .filter { it.isDirectory && it.name.matches(Regex("values-[a-z]{2}")) && File(it, "strings.xml").isFile }
            .map { it.name.removePrefix("values-") }.toSet()
        assertTrue("no translations found", translated.isNotEmpty())
        val offered = AppLanguage.entries.mapNotNull { it.tag }.toSet()
        // English is values/ (the default), every other language has its own folder.
        assertEquals(translated + "en", offered)
    }
}
