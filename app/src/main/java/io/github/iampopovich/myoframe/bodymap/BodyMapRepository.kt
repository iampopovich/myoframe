package io.github.iampopovich.myoframe.bodymap

import android.content.Context
import android.graphics.Region as AndroidRegion
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.myoframe.catalog.model.BodyView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** One artwork region with its geometry in view-box coordinates and a hit-test region. */
class BodyPart(val slug: String, val path: Path, private val hit: AndroidRegion) {
    fun contains(x: Float, y: Float): Boolean = hit.contains(x.toInt(), y.toInt())
}

class BodyMapData(val width: Float, val height: Float, val parts: List<BodyPart>)

/** Loads the MuscleMap artwork (assets/bodymap, MIT) and parses it once. */
@Singleton
class BodyMapRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val mutex = Mutex()
    private val cache = mutableMapOf<BodyView, BodyMapData>()

    suspend fun load(view: BodyView): BodyMapData = mutex.withLock {
        cache[view] ?: withContext(Dispatchers.Default) {
            val name = if (view == BodyView.FRONT) "male_front" else "male_back"
            val text = context.assets.open("bodymap/$name.json").bufferedReader().use { it.readText() }
            parse(text)
        }.also { cache[view] = it }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        const val MARGIN = 8f

        @Serializable
        data class PartDto(val slug: String, val common: List<String>, val left: List<String>, val right: List<String>)

        @Serializable
        data class MapDto(val width: Int, val height: Int, val parts: List<PartDto>)

        fun parse(text: String): BodyMapData {
            val dto = json.decodeFromString(MapDto.serializer(), text)
            val paths = dto.parts.map { p ->
                Path().apply { (p.common + p.left + p.right).forEach { d -> addPath(PathParser().parsePathString(d).toPath()) } }
            }
            // The artwork is not placed at the origin of its declared view box (the back view is
            // shifted right), so the real view box is the union of the path bounds plus a margin.
            val bounds = paths.map { it.getBounds() }.reduce { a, b ->
                Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))
            }
            val origin = Offset(bounds.left - MARGIN, bounds.top - MARGIN)
            val w = bounds.width + 2 * MARGIN
            val h = bounds.height + 2 * MARGIN
            val clip = AndroidRegion(0, 0, w.toInt() + 1, h.toInt() + 1)
            val parts = dto.parts.zip(paths) { p, path ->
                path.translate(-origin)
                BodyPart(p.slug, path, AndroidRegion().apply { setPath(path.asAndroidPath(), clip) })
            }
            return BodyMapData(w, h, parts)
        }
    }
}
