package io.github.iampopovich.myoframe.wellbeing

/**
 * Size limit of one assistant request (spec 4.10). Not an analysis of the user's data: only a transport
 * limit so a very long history does not fail at the provider. Sizes are estimated as characters / 4.
 */
object PromptBudget {
    /** Requests above this many (estimated) tokens get a warning before they are sent. */
    const val MAX_TOKENS = 48_000

    /**
     * The limit for the model in use; [contextTokens] = its whole context when it is small (a model on the phone).
     * Half of it: the other half is for the answer and for Russian, which takes about twice the estimated tokens.
     */
    fun maxTokens(contextTokens: Int?): Int = contextTokens?.let { minOf(it / 2, MAX_TOKENS) } ?: MAX_TOKENS

    /** The part of [maxTokens] for the records of a chat question. */
    fun recordTokens(contextTokens: Int?): Int = contextTokens?.let { minOf(it / 4, AssistantPrompts.CHAT_RECORDS_TOKENS) } ?: AssistantPrompts.CHAT_RECORDS_TOKENS

    /**
     * The longest period of at most [days] - 1 days whose request fits [budget] (binary search over the
     * request size for N days), or null when even one day does not fit.
     */
    suspend fun fitDays(days: Int, budget: Int = MAX_TOKENS, size: suspend (days: Int) -> Int): Int? {
        var lo = 1
        var hi = days - 1
        var best: Int? = null
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (size(mid) <= budget) {
                best = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return best
    }
}
