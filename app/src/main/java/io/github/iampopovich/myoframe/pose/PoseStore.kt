package io.github.iampopovich.myoframe.pose

import io.github.iampopovich.myoframe.pose.analysis.PoseTrack
import io.github.iampopovich.myoframe.pose.analysis.PoseTrackJson
import io.github.iampopovich.myoframe.tracker.data.PoseDao
import io.github.iampopovich.myoframe.tracker.data.PoseTrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Saved pose tracks: analyse once, reopen instantly (spec 4.4: pose data is kept forever). */
@Singleton
class PoseStore @Inject constructor(private val dao: PoseDao) {
    class Stored(val track: PoseTrack, val analysisMs: Long)

    suspend fun save(uri: String, track: PoseTrack, analysisMs: Long) = withContext(Dispatchers.Default) {
        val bytes = ByteArrayOutputStream().also { out ->
            DeflaterOutputStream(out).use { it.write(PoseTrackJson.encode(track).toByteArray()) }
        }.toByteArray()
        dao.put(PoseTrackEntity(uri, track.model, track.frames.size, analysisMs, System.currentTimeMillis(), bytes))
    }

    suspend fun load(uri: String): Stored? = withContext(Dispatchers.Default) {
        val e = dao.get(uri) ?: return@withContext null
        val text = InflaterInputStream(e.blob.inputStream()).use { it.readBytes().decodeToString() }
        Stored(PoseTrackJson.decode(text), e.analysisMs)
    }
}
