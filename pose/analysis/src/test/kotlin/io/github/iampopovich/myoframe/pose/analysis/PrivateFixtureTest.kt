package io.github.iampopovich.myoframe.pose.analysis

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Golden check on real recordings (spec 10). Each fixture is `<name>.pose.json` (PoseTrack exported
 * from the app) plus `<name>.expected.txt` with one expected hold per line: `startSec endSec label`.
 * Fixtures are private videos of people, so they live in .local/ and the test is skipped without them.
 *
 * A fixture passes when every expected segment overlaps at least one found hold
 * (the label is free text for the report; exercise names come with the classifier).
 */
class PrivateFixtureTest {
    @Test
    fun `holds are found in every expected segment`() {
        val dir = System.getProperty("myoframe.fixtures")?.let(::File)
        assumeTrue("no private fixtures", dir != null && dir.isDirectory)
        val tracks = dir!!.listFiles { f -> f.name.endsWith(".pose.json") }.orEmpty().sortedBy { it.name }
        assumeTrue("no *.pose.json in $dir", tracks.isNotEmpty())

        val failures = mutableListOf<String>()
        for (file in tracks) {
            val name = file.name.removeSuffix(".pose.json")
            val analysis = PoseAnalyzer().analyze(PoseTrackJson.decode(file.readText()))
            println("== $name: detection ${"%.0f".format(analysis.detectionRate * 100)} %, ${analysis.holds.size} holds")
            analysis.holds.forEach { h ->
                println("  hold %5.1f-%5.1f s  %-5s knees L%.0f R%.0f hips L%.0f R%.0f lean %.0f".format(
                    h.startMs / 1000f, h.endMs / 1000f, h.side ?: "-",
                    h.mean(Angle.LEFT_KNEE), h.mean(Angle.RIGHT_KNEE), h.mean(Angle.LEFT_HIP), h.mean(Angle.RIGHT_HIP),
                    h.mean(Angle.TORSO_LEAN)))
            }
            if (System.getenv("MYOFRAME_VERBOSE") != null) {
                // Motion profile: per 0.5 s, the max of the stillness measure (deg).
                val motion = HoldSegmenter().motion(analysis.features)
                val line = analysis.features.indices.groupBy { analysis.features[it].timeMs / 500 }
                    .entries.joinToString(" ") { (k, idx) ->
                        val m = idx.maxOf { motion[it] }
                        "%4.1f:%s".format(k / 2f, if (m.isInfinite()) "--" else "%.0f".format(m))
                    }
                println("  motion $line")
            }
            val expected = File(dir, "$name.expected.txt").takeIf { it.exists() } ?: continue
            expected.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.forEach { line ->
                val parts = line.trim().split(Regex("\\s+"), limit = 3)
                val s = (parts[0].toFloat() * 1000).toLong()
                val e = (parts[1].toFloat() * 1000).toLong()
                val hit = analysis.holds.any { it.startMs < e && it.endMs > s }
                println("  expect %5.1f-%5.1f %s -> %s".format(s / 1000f, e / 1000f, parts.getOrElse(2) { "" }, if (hit) "found" else "MISSING"))
                if (!hit) failures += "$name: ${parts.joinToString(" ")}"
            }
        }
        assertTrue("missing segments: $failures", failures.isEmpty())
    }
}
