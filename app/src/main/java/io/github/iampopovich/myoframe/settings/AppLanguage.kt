package io.github.iampopovich.myoframe.settings

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.wellbeing.PromptKey
import io.github.iampopovich.myoframe.wellbeing.PromptTexts

/**
 * Per-app language: "System default" or one of the shipped languages. Stored by the system on
 * Android 13+ (also settable in system settings) and by AppCompat's AppLocalesMetadataHolderService
 * below. Adding a language: values-xx/ strings + llm_prompts, an entry here, a picker label.
 */
enum class AppLanguage(val tag: String?, @StringRes val label: Int) {
    /** Always first in the picker. */
    SYSTEM(null, R.string.settings_language_system),
    ENGLISH("en", R.string.language_en),
    RUSSIAN("ru", R.string.language_ru),
    ;

    companion object {
        fun current(): AppLanguage = fromTag(AppCompatDelegate.getApplicationLocales()[0]?.language)

        /** The entry for an app-locale language tag; none or an unknown one = [SYSTEM]. */
        fun fromTag(tag: String?): AppLanguage = entries.firstOrNull { it.tag != null && it.tag == tag } ?: SYSTEM

        /** Applies [language]; AppCompat recreates the activity in the new language. */
        fun set(language: AppLanguage) {
            AppCompatDelegate.setApplicationLocales(
                language.tag?.let { LocaleListCompat.forLanguageTags(it) } ?: LocaleListCompat.getEmptyLocaleList(),
            )
        }

        /**
         * [context] with the app language applied. Android 13+ applies a per-app language to the whole
         * process; below 13 AppCompat applies it only to activities, so non-UI code (prompts) uses this.
         */
        fun localized(context: Context): Context {
            val app = AppCompatDelegate.getApplicationLocales()
            if (app.isEmpty) return context
            val config = Configuration(context.resources.configuration)
            config.setLocales(LocaleList.forLanguageTags(app.toLanguageTags()))
            return context.createConfigurationContext(config)
        }

        /** BCP-47 tag of the language the app UI is shown in right now. */
        fun uiTag(context: Context): String = localized(context).resources.configuration.locales[0].toLanguageTag()
    }
}

/** LLM-facing texts of llm_prompts.xml in the current app language. */
fun promptTexts(context: Context): PromptTexts {
    val res = localized(context).resources
    return PromptTexts.load { res.getString(PROMPT_RES.getValue(it)) }
}

private fun localized(context: Context) = AppLanguage.localized(context)

/** Compile-checked resource ids of every [PromptKey] (no getIdentifier: R8 resource shrinking stays safe). */
private val PROMPT_RES: Map<PromptKey, Int> = mapOf(
    PromptKey.ANSWER_LANGUAGE to R.string.llm_answer_language,
    PromptKey.ANALYSIS_INSTRUCTION to R.string.llm_analysis_instruction,
    PromptKey.CHAT_ROLE to R.string.llm_chat_role,
    PromptKey.CHAT_DATA_INTRO to R.string.llm_chat_data_intro,
    PromptKey.DATA_HEADER to R.string.llm_data_header,
    PromptKey.DATA_NOTICE to R.string.llm_data_notice,
    PromptKey.DATA_LEGEND to R.string.llm_data_legend,
    PromptKey.SECTION_ENTRIES to R.string.llm_section_entries,
    PromptKey.SECTION_WORKOUTS to R.string.llm_section_workouts,
    PromptKey.SECTION_BODY_WEIGHT to R.string.llm_section_body_weight,
    PromptKey.SECTION_WHO5 to R.string.llm_section_who5,
    PromptKey.SECTION_REACTIONS to R.string.llm_section_reactions,
    PromptKey.NONE to R.string.llm_none,
    PromptKey.SESSION_LINE to R.string.llm_session_line,
    PromptKey.SESSION_REF to R.string.llm_session_ref,
    PromptKey.SESSION_RPE to R.string.llm_session_rpe,
    PromptKey.NOT_FINISHED to R.string.llm_not_finished,
    PromptKey.NOTE to R.string.llm_note,
    PromptKey.TAGS to R.string.llm_tags,
    PromptKey.KIND_MORNING to R.string.llm_kind_morning,
    PromptKey.KIND_PRE to R.string.llm_kind_pre,
    PromptKey.KIND_POST to R.string.llm_kind_post,
    PromptKey.KIND_ADHOC to R.string.llm_kind_adhoc,
    PromptKey.MOOD to R.string.llm_mood,
    PromptKey.ENERGY to R.string.llm_energy,
    PromptKey.CALM to R.string.llm_calm,
    PromptKey.STRESS to R.string.llm_stress,
    PromptKey.MOTIVATION to R.string.llm_motivation,
    PromptKey.FOCUS to R.string.llm_focus,
    PromptKey.COGNITIVE_LOAD to R.string.llm_cognitive_load,
    PromptKey.SLEPT to R.string.llm_slept,
    PromptKey.SLEEP_QUALITY to R.string.llm_sleep_quality,
    PromptKey.HOOPER to R.string.llm_hooper,
    PromptKey.HOOPER_SLEEP to R.string.llm_hooper_sleep,
    PromptKey.HOOPER_STRESS to R.string.llm_hooper_stress,
    PromptKey.HOOPER_FATIGUE to R.string.llm_hooper_fatigue,
    PromptKey.HOOPER_SORENESS to R.string.llm_hooper_soreness,
    PromptKey.LOAD_LOW to R.string.llm_load_low,
    PromptKey.LOAD_MID to R.string.llm_load_mid,
    PromptKey.LOAD_HIGH to R.string.llm_load_high,
    PromptKey.SECONDS to R.string.llm_seconds,
    PromptKey.WARMUP to R.string.llm_warmup,
    PromptKey.RIR to R.string.llm_rir,
    PromptKey.TAG_LOW to R.string.llm_tag_low,
    PromptKey.TAG_APATHY to R.string.llm_tag_apathy,
    PromptKey.TAG_UPLIFTED to R.string.llm_tag_uplifted,
    PromptKey.TAG_CALM to R.string.llm_tag_calm,
    PromptKey.TAG_ANXIOUS to R.string.llm_tag_anxious,
    PromptKey.TAG_IRRITATED to R.string.llm_tag_irritated,
    PromptKey.TAG_FOCUSED to R.string.llm_tag_focused,
    PromptKey.TAG_SCATTERED to R.string.llm_tag_scattered,
    PromptKey.TAG_ENERGETIC to R.string.llm_tag_energetic,
    PromptKey.TAG_DRAINED to R.string.llm_tag_drained,
    PromptKey.PROFILE_HEADER to R.string.llm_profile_header,
    PromptKey.PROFILE_GOALS to R.string.llm_profile_goals,
    PromptKey.PROFILE_INJURIES to R.string.llm_profile_injuries,
    PromptKey.PROFILE_PREFERENCES to R.string.llm_profile_preferences,
    PromptKey.PROFILE_EQUIPMENT to R.string.llm_profile_equipment,
    PromptKey.PROFILE_NOTES to R.string.llm_profile_notes,
    PromptKey.MEMORY_HEADER to R.string.llm_memory_header,
    PromptKey.REPORTS_HEADER to R.string.llm_reports_header,
    PromptKey.REPORT_ITEM to R.string.llm_report_item,
    PromptKey.MEMORY_ANALYSIS_REQUEST to R.string.llm_memory_analysis_request,
    PromptKey.PERIOD_DAYS to R.string.llm_period_days,
    PromptKey.PERIOD_MONTHS to R.string.llm_period_months,
    PromptKey.CHAT_DATA_TRIMMED to R.string.llm_chat_data_trimmed,
    PromptKey.EXPERT_TRAUMA_FOCUS to R.string.llm_expert_trauma_focus,
    PromptKey.EXPERT_TRAUMA_ROLE to R.string.llm_expert_trauma_role,
    PromptKey.EXPERT_TRAUMA_LIMITS to R.string.llm_expert_trauma_limits,
    PromptKey.EXPERT_REHAB_FOCUS to R.string.llm_expert_rehab_focus,
    PromptKey.EXPERT_REHAB_ROLE to R.string.llm_expert_rehab_role,
    PromptKey.EXPERT_REHAB_LIMITS to R.string.llm_expert_rehab_limits,
    PromptKey.EXPERT_PSYCHOLOGY_FOCUS to R.string.llm_expert_psychology_focus,
    PromptKey.EXPERT_PSYCHOLOGY_ROLE to R.string.llm_expert_psychology_role,
    PromptKey.EXPERT_PSYCHOLOGY_LIMITS to R.string.llm_expert_psychology_limits,
    PromptKey.REMEMBER to R.string.llm_remember,
)
