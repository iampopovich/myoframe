package io.github.iampopovich.myoframe.bodymap

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import io.github.iampopovich.myoframe.catalog.model.ExerciseMuscle
import io.github.iampopovich.myoframe.catalog.model.Muscle
import io.github.iampopovich.myoframe.catalog.model.MuscleRole

/** Colours of the muscle roles on the body map; the legend uses the same values. */
object RoleColors {
    val Working = Color(0xFFFF6B57)
    val Stabilizer = Color(0xFFFFC857)
    val Stretched = Color(0xFF4FC3F7)
    /** Works and lengthens at once (RDL hamstrings, fly chest). */
    val WorkingStretched = Color(0xFFB388FF)

    /**
     * One colour per muscle. Weight fades the colour towards [idle]: a synergist at 0.5 reads
     * weaker than the prime mover.
     */
    fun of(muscles: List<ExerciseMuscle>, idle: Color): Map<Muscle, Color> =
        muscles.groupBy { it.muscle }.mapValues { (_, list) ->
            val working = list.filter { it.role == MuscleRole.PRIME || it.role == MuscleRole.SYNERGIST }.maxOfOrNull { it.weight }
            val stretched = list.filter { it.role == MuscleRole.STRETCHED }.maxOfOrNull { it.weight }
            val stab = list.filter { it.role == MuscleRole.STABILIZER }.maxOfOrNull { it.weight }
            val (base, w) = when {
                working != null && stretched != null -> WorkingStretched to maxOf(working, stretched)
                working != null -> Working to working
                stretched != null -> Stretched to stretched
                else -> Stabilizer to (stab ?: 0.3f)
            }
            lerp(idle, base, 0.35f + 0.65f * w)
        }
}
