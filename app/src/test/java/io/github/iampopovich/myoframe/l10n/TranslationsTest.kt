package io.github.iampopovich.myoframe.l10n

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every shipped language has every string of values/ with the same format placeholders .
 * The strings of android-ai-kit are checked by lint in its own repository.
 * Lint's MissingTranslation (an error here) catches missing keys too; this test also checks placeholders
 * and the Russian plural forms, and runs with the unit tests.
 */
class TranslationsTest {
    private val modules = listOf(File("src/main/res"))
    private val languages = listOf("values-ru")
    private val pluralForms = mapOf("values-ru" to setOf("one", "few", "many", "other"))

    @Test
    fun `every language has every key with the same placeholders`() {
        val problems = mutableListOf<String>()
        modules.forEach { res ->
            assertTrue("no res dir ${res.absolutePath}", File(res, "values").isDirectory)
            val base = StringsXml.load(res, "values")
            languages.forEach { lang ->
                val tr = StringsXml.load(res, lang)
                base.strings.forEach { (key, text) ->
                    val t = tr.strings[key]
                    if (t == null) problems += "$res/$lang: missing string $key"
                    else if (StringsXml.placeholders(t) != StringsXml.placeholders(text)) {
                        problems += "$res/$lang: $key placeholders ${StringsXml.placeholders(t)} != ${StringsXml.placeholders(text)}"
                    }
                }
                (tr.strings.keys - base.strings.keys).forEach { problems += "$res/$lang: extra string $it (not in values/)" }
                base.plurals.forEach { (key, items) ->
                    val t = tr.plurals[key]
                    if (t == null) {
                        problems += "$res/$lang: missing plurals $key"
                        return@forEach
                    }
                    val expected = StringsXml.placeholders(items.getValue("other"))
                    t.forEach { (q, text) ->
                        if (StringsXml.placeholders(text) != expected) problems += "$res/$lang: $key[$q] placeholders differ"
                    }
                    pluralForms[lang]?.let { forms -> if (!t.keys.containsAll(forms)) problems += "$res/$lang: $key lacks ${forms - t.keys}" }
                }
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun `placeholder parser`() {
        assertTrue(StringsXml.placeholders("%1\$s kg on %2\$s, 100 %%") == listOf("%1\$s", "%2\$s"))
        assertTrue(StringsXml.placeholders("%d frames at %.1f fps") == listOf("%.1f", "%d"))
    }
}
