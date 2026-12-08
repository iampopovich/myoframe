package io.github.iampopovich.myoframe.catalog.model

/** How a muscle takes part in an exercise (spec 4.1). */
enum class MuscleRole { PRIME, SYNERGIST, STABILIZER, STRETCHED }

data class ExerciseMuscle(val muscle: Muscle, val role: MuscleRole, val weight: Float) {
    val stretchFrom: Joint get() = muscle.stretchFrom
    val stretchTo: Joint get() = muscle.stretchTo
}

/** Text in several languages; [get] falls back to English. */
data class LocalizedText<T>(val values: Map<String, T>) {
    operator fun get(language: String): T = values[language] ?: values.getValue("en")
    fun has(language: String): Boolean = language in values
}

data class Exercise(
    val id: String,
    val name: LocalizedText<String>,
    /** strength, stretching, plyometrics, powerlifting, olympic weightlifting, strongman, cardio */
    val category: String,
    val equipment: String,
    val level: String,
    val force: String?,
    val mechanic: String?,
    /** Static hold (stretch, plank) instead of reps. */
    val hold: Boolean,
    val instructions: LocalizedText<List<String>>,
    val muscles: List<ExerciseMuscle>,
    val source: String,
) {
    fun musclesWith(role: MuscleRole) = muscles.filter { it.role == role }
    fun involves(muscle: Muscle) = muscles.any { it.muscle == muscle }
}
