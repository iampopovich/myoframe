package io.github.iampopovich.myoframe.pose

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log

/**
 * The file name of an imported video as the user knows it. Resolved once at import (the read grant of a
 * picked or shared video can end with the process) and stored with the pose track.
 */
object VideoName {
    private const val TAG = "MyoVideoName"

    /** The system photo picker may hide file names behind the media id ("125.mp4"). */
    private val mediaId = Regex("\\d+(\\.[A-Za-z0-9]+)?")

    fun isPickerUri(uri: Uri): Boolean = uri.authority == MediaStore.AUTHORITY && uri.pathSegments.firstOrNull()?.startsWith("picker") == true

    /** True when [name] is only the media id of a picker [uri], not a real file name. */
    fun isSynthetic(uri: Uri, name: String): Boolean = isPickerUri(uri) && mediaId.matches(name)

    /** OpenableColumns.DISPLAY_NAME of [uri], or null when the provider exposes no real name. */
    fun resolve(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
            }
        }.getOrNull()
        if (name == null || isSynthetic(uri, name)) {
            Log.d(TAG, "no real name for $uri (provider gave '$name')")
            return null
        }
        return name
    }
}
