package io.github.iampopovich.myoframe.l10n

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Android string resources read straight from res/values*\/ XML on the JVM (no Robolectric). */
object StringsXml {
    data class Res(
        val strings: Map<String, String>,
        /** Plural name -> quantity -> text. */
        val plurals: Map<String, Map<String, String>>,
    )

    /** All values XML files of [resDir]/[folder] merged ("values", "values-ru"). */
    fun load(resDir: File, folder: String): Res {
        val strings = mutableMapOf<String, String>()
        val plurals = mutableMapOf<String, Map<String, String>>()
        File(resDir, folder).listFiles { f -> f.extension == "xml" }.orEmpty().sorted().forEach { file ->
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val root = doc.documentElement
            root.children("string").forEach { e ->
                if (e.getAttribute("translatable") != "false") strings[e.getAttribute("name")] = unescape(e.textContent)
            }
            root.children("plurals").forEach { e ->
                plurals[e.getAttribute("name")] = e.children("item").associate { it.getAttribute("quantity") to unescape(it.textContent) }
            }
        }
        return Res(strings, plurals)
    }

    /** aapt rules: outer double quotes keep whitespace and are dropped; \' \" \n \\ escapes. */
    fun unescape(raw: String): String {
        var s = raw.trim()
        if (s.length >= 2 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length - 1)
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (val n = s[i + 1]) {
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    else -> out.append(n)
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    /** Positional format placeholders (%1$s, %2$d, %d, %.1f...) in order of appearance; %% excluded. */
    fun placeholders(text: String): List<String> =
        Regex("%(\\d+\\$)?[-#+ 0,(]*\\d*(\\.\\d+)?[sdfxXc]").findAll(text.replace("%%", "")).map { it.value }.toList().sorted()

    private fun Element.children(tag: String): List<Element> {
        val list = getElementsByTagName(tag)
        return (0 until list.length).map { list.item(it) as Element }.filter { it.parentNode == this || tag == "item" }
    }
}
