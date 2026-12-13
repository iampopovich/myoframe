package io.github.iampopovich.aikit.memory

import io.github.iampopovich.aikit.core.ChatMessage
import io.github.iampopovich.aikit.core.TokenEstimate

/**
 * One block of a request context. [title] is printed on its own line above [text] (empty = no title line).
 * Droppable sections are removed when the request is over budget, lowest [priority] first.
 */
public data class ContextSection(
    val id: String,
    val title: String,
    val text: String,
    val priority: Int = 0,
    val droppable: Boolean = true,
)

public data class AssembledContext(
    /** The sections that stayed, in the given order, separated by blank lines. */
    val context: String,
    /** The history messages that stayed (oldest first); the question is not part of it. */
    val history: List<ChatMessage>,
    /** Estimated tokens of [base] + [context] + [history] + question. */
    val tokens: Int,
    /** Ids of the dropped sections, in the order they were dropped. */
    val dropped: List<String>,
    /** Number of dropped history messages (oldest first). */
    val droppedMessages: Int,
    /** Still above the budget after every allowed step (the host warns or sends less data). */
    val overBudget: Boolean,
)

/**
 * Builds the context of a request (memory + host data + history + question) under a size budget, with
 * sizes estimated by [TokenEstimate]. The kit does not read or change the texts; it only keeps or drops whole
 * parts. Trimming order when over [budgetTokens]:
 *
 * 1. the oldest history messages, one question-answer pair at a time, keeping the last [keepMessages];
 * 2. droppable sections, lowest priority first (ties: the later section first);
 * 3. nothing else: fixed sections (e.g. memory, the host's data block), [base] and the question always stay,
 *    and [AssembledContext.overBudget] tells the host to send less data.
 */
public class ContextAssembler(
    public val budgetTokens: Int,
    private val keepMessages: Int = 2,
) {
    public fun assemble(
        base: String,
        sections: List<ContextSection>,
        history: List<ChatMessage> = emptyList(),
        question: String = "",
    ): AssembledContext {
        val kept = sections.filter { it.text.isNotBlank() }.toMutableList()
        var past = history
        val dropped = mutableListOf<String>()
        var droppedMessages = 0

        fun size() = TokenEstimate.of(base) + TokenEstimate.of(render(kept)) + TokenEstimate.of(past.map { it.text }) + TokenEstimate.of(question)

        while (size() > budgetTokens && past.size > keepMessages) {
            val n = minOf(2, past.size - keepMessages)
            past = past.drop(n)
            droppedMessages += n
        }
        while (size() > budgetTokens) {
            val victim = kept.withIndex().filter { it.value.droppable }
                .minWithOrNull(compareBy<IndexedValue<ContextSection>> { it.value.priority }.thenByDescending { it.index })
                ?: break
            kept.removeAt(victim.index)
            dropped += victim.value.id
        }
        val tokens = size()
        return AssembledContext(render(kept), past, tokens, dropped, droppedMessages, tokens > budgetTokens)
    }

    public companion object {
        public fun render(sections: List<ContextSection>): String = sections.filter { it.text.isNotBlank() }.joinToString("\n\n") { s ->
            if (s.title.isEmpty()) s.text.trimEnd() else s.title + "\n" + s.text.trimEnd()
        }
    }
}
