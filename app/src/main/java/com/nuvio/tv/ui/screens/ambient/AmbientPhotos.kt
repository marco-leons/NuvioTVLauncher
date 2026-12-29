package com.nuvio.tv.ui.screens.ambient

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private const val MAX_PHOTOS = 200

/** A folder of pictures on this device or a USB drive it has indexed. */
data class AmbientPhotoAlbum(val id: String, val name: String, val count: Int)

/** The device's own pictures, for Ambient Mode. Everything is empty without the picture permission. */
@Singleton
class AmbientPhotos @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private class Photo(val id: Long, val albumId: String, val albumName: String)

    /** A random pick from [albumId], or from every picture when it is null. */
    suspend fun slides(albumId: String?): List<AmbientSlide> =
        query(albumId).shuffled().take(MAX_PHOTOS).map { photo ->
            val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, photo.id).toString()
            AmbientSlide(id = uri, title = "", backdropUrl = uri, logoUrl = null, genres = emptyList(), isPhoto = true)
        }

    suspend fun albums(): List<AmbientPhotoAlbum> =
        query(null)
            .filter { it.albumId.isNotEmpty() }
            .groupBy { it.albumId }
            .map { (id, photos) -> AmbientPhotoAlbum(id, photos.first().albumName, photos.size) }
            .sortedBy { it.name.lowercase() }

    private suspend fun query(albumId: String?): List<Photo> = withContext(Dispatchers.IO) {
        runCatching {
            val out = ArrayList<Photo>()
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.BUCKET_ID,
                    MediaStore.Images.Media.BUCKET_DISPLAY_NAME
                ),
                albumId?.let { "${MediaStore.Images.Media.BUCKET_ID} = ?" },
                albumId?.let { arrayOf(it) },
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val album = cursor.getString(1).orEmpty()
                    out += Photo(cursor.getLong(0), album, cursor.getString(2) ?: album)
                }
            }
            out
        }.getOrDefault(emptyList())
    }
}
