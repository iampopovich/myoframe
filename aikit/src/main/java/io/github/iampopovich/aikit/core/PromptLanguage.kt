package io.github.iampopovich.aikit.core

import java.util.Locale

/**
 * Model-facing text is English; the answer language is the first prompt line, built from the BCP-47 tag
 * of the app language at the moment of the request.
 */
public object PromptLanguage {
    /** English name of the language ("Russian", "English"); the tag itself if the JDK does not know it. */
    public fun displayLanguage(tag: String): String =
        Locale.forLanguageTag(tag).getDisplayLanguage(Locale.ENGLISH).ifBlank { tag }

    /** First line of every prompt whose answer the user reads. */
    public fun languageLine(tag: String): String =
        "Always answer in ${displayLanguage(tag)} (language tag: $tag), regardless of the language of the question or the data."

    /** Generic assistant prompt without host data. */
    public fun generic(tag: String): String =
        languageLine(tag) + "\nYou are a helpful assistant. Answer briefly and to the point; use Markdown for structure when it helps."
}
