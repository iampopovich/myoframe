package io.github.iampopovich.myoframe.pose.analysis

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/**
 * Compact JSON for a PoseTrack: used for test fixtures and the debug export. Each detected frame
 * stores 33 x (x, y, z, visibility) as a flat list rounded to 4 decimals.
 * The packed binary format for Room (spec 6) comes later; this one is for humans and tests.
 */
object PoseTrackJson {
    const val VERSION = 1

    @Serializable
    private data class FrameDto(val t: Long, val lm: List<Float>? = null)

    @Serializable
    private data class TrackDto(
        val version: Int,
        val model: String,
        val fps: Float,
        val width: Int,
        val height: Int,
        val frames: List<FrameDto>,
    )

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    fun encode(track: PoseTrack): String = json.encodeToString(
        TrackDto.serializer(),
        TrackDto(
            version = VERSION,
            model = track.model,
            fps = track.fps,
            width = track.width,
            height = track.height,
            frames = track.frames.map { f ->
                FrameDto(f.timeMs, f.landmarks?.flatMap { listOf(r(it.x), r(it.y), r(it.z), r(it.visibility)) })
            },
        ),
    )

    fun decode(text: String): PoseTrack {
        val dto = json.decodeFromString(TrackDto.serializer(), text)
        require(dto.version == VERSION) { "Unsupported PoseTrack JSON version ${dto.version}" }
        return PoseTrack(
            model = dto.model,
            fps = dto.fps,
            width = dto.width,
            height = dto.height,
            frames = dto.frames.map { f ->
                PoseFrame(f.t, f.lm?.chunked(4) { Landmark(it[0], it[1], it[2], it[3]) })
            },
        )
    }

    private fun r(v: Float): Float = (v * 10000f).roundToInt() / 10000f
}
