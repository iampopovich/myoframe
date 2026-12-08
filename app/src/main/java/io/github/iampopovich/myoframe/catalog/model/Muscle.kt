package io.github.iampopovich.myoframe.catalog.model

/** Which drawing of the body map a region belongs to. */
enum class BodyView { FRONT, BACK }

/** One region of the body map artwork (MuscleMap slug) on one view. */
data class Region(val view: BodyView, val slug: String)

/** Joints used to describe stretch directions; they match pose landmarks (spec 4.1). */
enum class Joint { NECK, SHOULDER, ELBOW, WRIST, SPINE, HIP, KNEE, ANKLE }

/**
 * Our muscle groups. [regions] tie a group to the body map artwork; [stretchFrom] and
 * [stretchTo] are the default stretch direction (from which joint towards which joint the
 * muscle lengthens), used for stretch vectors on video later (M6).
 */
enum class Muscle(
    val id: String,
    val regions: List<Region>,
    val stretchFrom: Joint,
    val stretchTo: Joint,
) {
    CHEST("chest", front("chest"), Joint.SHOULDER, Joint.ELBOW),
    FRONT_DELTS("front_delts", front("frontDeltoid"), Joint.SHOULDER, Joint.ELBOW),
    SIDE_DELTS("side_delts", front("deltoids") + back("deltoids"), Joint.SHOULDER, Joint.ELBOW),
    REAR_DELTS("rear_delts", back("rearDeltoid"), Joint.SHOULDER, Joint.ELBOW),
    BICEPS("biceps", front("biceps"), Joint.SHOULDER, Joint.WRIST),
    TRICEPS("triceps", front("triceps") + back("triceps"), Joint.SHOULDER, Joint.WRIST),
    FOREARMS("forearms", front("forearm") + back("forearm"), Joint.ELBOW, Joint.WRIST),
    ABS("abs", front("abs"), Joint.HIP, Joint.SHOULDER),
    OBLIQUES("obliques", front("obliques"), Joint.HIP, Joint.SHOULDER),
    SERRATUS("serratus", front("serratus"), Joint.SHOULDER, Joint.ELBOW),
    TRAPS("traps", front("trapezius") + back("trapezius"), Joint.NECK, Joint.SHOULDER),
    MIDDLE_BACK("middle_back", back("rhomboids") + back("lowerTrapezius"), Joint.SPINE, Joint.SHOULDER),
    LATS("lats", back("upperBack"), Joint.HIP, Joint.ELBOW),
    ROTATOR_CUFF("rotator_cuff", back("rotatorCuff"), Joint.SHOULDER, Joint.ELBOW),
    LOWER_BACK("lower_back", back("lowerBack"), Joint.HIP, Joint.SPINE),
    GLUTES("glutes", back("gluteal"), Joint.HIP, Joint.KNEE),
    ABDUCTORS("abductors", front("outerQuad"), Joint.HIP, Joint.KNEE),
    HIP_FLEXORS("hip_flexors", front("hipFlexors"), Joint.SPINE, Joint.KNEE),
    QUADS("quads", front("quadriceps"), Joint.HIP, Joint.KNEE),
    ADDUCTORS("adductors", front("adductors") + back("adductors"), Joint.HIP, Joint.KNEE),
    HAMSTRINGS("hamstrings", back("hamstring"), Joint.HIP, Joint.KNEE),
    CALVES("calves", front("calves") + back("calves"), Joint.KNEE, Joint.ANKLE),
    TIBIALIS("tibialis", front("tibialis"), Joint.KNEE, Joint.ANKLE),
    NECK("neck", front("neck") + back("neck"), Joint.NECK, Joint.SHOULDER);

    companion object {
        private val byId = entries.associateBy { it.id }
        fun fromId(id: String): Muscle? = byId[id]

        /** The muscle drawn by [slug] on [view], if the region is a muscle at all. */
        fun atRegion(view: BodyView, slug: String): Muscle? =
            entries.firstOrNull { m -> m.regions.any { it.view == view && it.slug == slug } }
    }
}

private fun front(slug: String) = listOf(Region(BodyView.FRONT, slug))
private fun back(slug: String) = listOf(Region(BodyView.BACK, slug))
