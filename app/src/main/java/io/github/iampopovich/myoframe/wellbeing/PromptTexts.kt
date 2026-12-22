package io.github.iampopovich.myoframe.wellbeing

/**
 * Every LLM-facing text of the app, in one language (spec 4.10). The texts live in
 * res/values*\/llm_prompts.xml; the app layer loads them for the current app language, unit tests load
 * them straight from the XML files. Pure Kotlin: [PromptBuilder] and [AssistantPrompts] stay JVM-testable.
 */
enum class PromptKey {
    ANSWER_LANGUAGE,
    ANALYSIS_INSTRUCTION,
    CHAT_ROLE,
    CHAT_DATA_INTRO,
    DATA_HEADER,
    DATA_NOTICE,
    DATA_LEGEND,
    SECTION_ENTRIES,
    SECTION_WORKOUTS,
    SECTION_BODY_WEIGHT,
    SECTION_WHO5,
    SECTION_REACTIONS,
    NONE,
    SESSION_LINE,
    SESSION_REF,
    SESSION_RPE,
    NOT_FINISHED,
    NOTE,
    TAGS,
    KIND_MORNING,
    KIND_PRE,
    KIND_POST,
    KIND_ADHOC,
    MOOD,
    ENERGY,
    CALM,
    STRESS,
    MOTIVATION,
    FOCUS,
    COGNITIVE_LOAD,
    SLEPT,
    SLEEP_QUALITY,
    HOOPER,
    HOOPER_SLEEP,
    HOOPER_STRESS,
    HOOPER_FATIGUE,
    HOOPER_SORENESS,
    LOAD_LOW,
    LOAD_MID,
    LOAD_HIGH,
    SECONDS,
    WARMUP,
    RIR,
    TAG_LOW,
    TAG_APATHY,
    TAG_UPLIFTED,
    TAG_CALM,
    TAG_ANXIOUS,
    TAG_IRRITATED,
    TAG_FOCUSED,
    TAG_SCATTERED,
    TAG_ENERGETIC,
    TAG_DRAINED,
    PROFILE_HEADER,
    PROFILE_GOALS,
    PROFILE_INJURIES,
    PROFILE_PREFERENCES,
    PROFILE_EQUIPMENT,
    PROFILE_NOTES,
    MEMORY_HEADER,
    REPORTS_HEADER,
    REPORT_ITEM,
    MEMORY_ANALYSIS_REQUEST,
    PERIOD_DAYS,
    PERIOD_MONTHS,
    CHAT_DATA_TRIMMED,
    EXPERT_TRAUMA_FOCUS,
    EXPERT_TRAUMA_ROLE,
    EXPERT_TRAUMA_LIMITS,
    EXPERT_REHAB_FOCUS,
    EXPERT_REHAB_ROLE,
    EXPERT_REHAB_LIMITS,
    EXPERT_PSYCHOLOGY_FOCUS,
    EXPERT_PSYCHOLOGY_ROLE,
    EXPERT_PSYCHOLOGY_LIMITS,
    REMEMBER,
    ;

    /** Name of the string resource in llm_prompts.xml. */
    val resName: String get() = "llm_" + name.lowercase()
}

class PromptTexts(private val texts: Map<PromptKey, String>) {
    init {
        val missing = PromptKey.entries.filter { texts[it].isNullOrBlank() }
        require(missing.isEmpty()) { "missing prompt texts: $missing" }
    }

    operator fun get(key: PromptKey): String = texts.getValue(key)

    /** Positional %1\$s-style template filled with [args] (no locale-dependent number formatting). */
    fun format(key: PromptKey, vararg args: Any): String = String.format(java.util.Locale.ROOT, get(key), *args)

    /** Display text of a stored entry kind (morning, pre, post, adhoc); unknown kinds go in as stored. */
    fun kind(id: String): String = when (id) {
        "morning" -> get(PromptKey.KIND_MORNING)
        "pre" -> get(PromptKey.KIND_PRE)
        "post" -> get(PromptKey.KIND_POST)
        "adhoc" -> get(PromptKey.KIND_ADHOC)
        else -> id
    }

    /** Built-in state tags in this language; the user's own tags go in as typed. */
    fun tag(id: String): String = TAGS[id]?.let(::get) ?: id

    /** Cognitive load of the day (low/mid/high). */
    fun load(id: String): String = when (id) {
        "low" -> get(PromptKey.LOAD_LOW)
        "mid" -> get(PromptKey.LOAD_MID)
        "high" -> get(PromptKey.LOAD_HIGH)
        else -> id
    }

    companion object {
        private val TAGS = mapOf(
            "low" to PromptKey.TAG_LOW,
            "apathy" to PromptKey.TAG_APATHY,
            "uplifted" to PromptKey.TAG_UPLIFTED,
            "calm" to PromptKey.TAG_CALM,
            "anxious" to PromptKey.TAG_ANXIOUS,
            "irritated" to PromptKey.TAG_IRRITATED,
            "focused" to PromptKey.TAG_FOCUSED,
            "scattered" to PromptKey.TAG_SCATTERED,
            "energetic" to PromptKey.TAG_ENERGETIC,
            "drained" to PromptKey.TAG_DRAINED,
        )

        /** Loads every key through [text] (resource lookup in the app, an XML map in tests). */
        fun load(text: (PromptKey) -> String): PromptTexts = PromptTexts(PromptKey.entries.associateWith(text))
    }
}
