package io.github.iampopovich.myoframe.catalog.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.catalog.model.Joint
import io.github.iampopovich.myoframe.catalog.model.Muscle
import io.github.iampopovich.myoframe.catalog.model.MuscleRole

/** Localized names of catalog values; the model itself stays free of Android resources. */
object CatalogLabels {
    @StringRes
    fun muscle(m: Muscle): Int = when (m) {
        Muscle.CHEST -> R.string.muscle_chest
        Muscle.FRONT_DELTS -> R.string.muscle_front_delts
        Muscle.SIDE_DELTS -> R.string.muscle_side_delts
        Muscle.REAR_DELTS -> R.string.muscle_rear_delts
        Muscle.BICEPS -> R.string.muscle_biceps
        Muscle.TRICEPS -> R.string.muscle_triceps
        Muscle.FOREARMS -> R.string.muscle_forearms
        Muscle.ABS -> R.string.muscle_abs
        Muscle.OBLIQUES -> R.string.muscle_obliques
        Muscle.SERRATUS -> R.string.muscle_serratus
        Muscle.TRAPS -> R.string.muscle_traps
        Muscle.MIDDLE_BACK -> R.string.muscle_middle_back
        Muscle.LATS -> R.string.muscle_lats
        Muscle.ROTATOR_CUFF -> R.string.muscle_rotator_cuff
        Muscle.LOWER_BACK -> R.string.muscle_lower_back
        Muscle.GLUTES -> R.string.muscle_glutes
        Muscle.ABDUCTORS -> R.string.muscle_abductors
        Muscle.HIP_FLEXORS -> R.string.muscle_hip_flexors
        Muscle.QUADS -> R.string.muscle_quads
        Muscle.ADDUCTORS -> R.string.muscle_adductors
        Muscle.HAMSTRINGS -> R.string.muscle_hamstrings
        Muscle.CALVES -> R.string.muscle_calves
        Muscle.TIBIALIS -> R.string.muscle_tibialis
        Muscle.NECK -> R.string.muscle_neck
    }

    fun musclesAll(): List<Muscle> = Muscle.entries

    @StringRes
    fun role(r: MuscleRole): Int = when (r) {
        MuscleRole.PRIME -> R.string.role_prime
        MuscleRole.SYNERGIST -> R.string.role_synergist
        MuscleRole.STABILIZER -> R.string.role_stabilizer
        MuscleRole.STRETCHED -> R.string.role_stretched
    }

    @StringRes
    fun joint(j: Joint): Int = when (j) {
        Joint.NECK -> R.string.joint_neck
        Joint.SHOULDER -> R.string.joint_shoulder
        Joint.ELBOW -> R.string.joint_elbow
        Joint.WRIST -> R.string.joint_wrist
        Joint.SPINE -> R.string.joint_spine
        Joint.HIP -> R.string.joint_hip
        Joint.KNEE -> R.string.joint_knee
        Joint.ANKLE -> R.string.joint_ankle
    }

    val CATEGORIES = listOf("strength", "stretching", "plyometrics", "powerlifting", "olympic weightlifting", "strongman", "cardio")

    @StringRes
    fun category(c: String): Int = when (c) {
        "strength" -> R.string.cat_strength
        "stretching" -> R.string.cat_stretching
        "plyometrics" -> R.string.cat_plyometrics
        "powerlifting" -> R.string.cat_powerlifting
        "olympic weightlifting" -> R.string.cat_olympic
        "strongman" -> R.string.cat_strongman
        "cardio" -> R.string.cat_cardio
        else -> R.string.unknown
    }

    val EQUIPMENT = listOf(
        "body only", "dumbbell", "barbell", "kettlebells", "cable", "machine", "bands",
        "e-z curl bar", "medicine ball", "exercise ball", "foam roll", "other",
    )

    @StringRes
    fun equipment(e: String): Int = when (e) {
        "body only" -> R.string.eq_body
        "dumbbell" -> R.string.eq_dumbbell
        "barbell" -> R.string.eq_barbell
        "kettlebells" -> R.string.eq_kettlebell
        "cable" -> R.string.eq_cable
        "machine" -> R.string.eq_machine
        "bands" -> R.string.eq_bands
        "e-z curl bar" -> R.string.eq_ez
        "medicine ball" -> R.string.eq_medball
        "exercise ball" -> R.string.eq_fitball
        "foam roll" -> R.string.eq_foam
        else -> R.string.eq_other
    }

    @StringRes
    fun level(l: String): Int = when (l) {
        "beginner" -> R.string.level_beginner
        "intermediate" -> R.string.level_intermediate
        "expert" -> R.string.level_expert
        else -> R.string.unknown
    }
}

/** Language code used to pick catalog texts ("ru" or fallback "en"). */
@Composable
fun catalogLanguage(): String =
    LocalConfiguration.current.locales[0].language.let { if (it == "ru") "ru" else "en" }

@Composable
fun muscleName(m: Muscle): String = stringResource(CatalogLabels.muscle(m))
