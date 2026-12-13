package io.github.iampopovich.aikit.core

/**
 * Rough size of a request in tokens: characters / 4. A transport limit, not a tokenizer: good enough to keep
 * a request under a model's context window and to warn before sending a very large one.
 */
public object TokenEstimate {
    public const val CHARS_PER_TOKEN: Int = 4

    public fun of(text: String): Int = (text.length + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN

    public fun of(texts: Iterable<String>): Int = texts.sumOf { of(it) }
}
