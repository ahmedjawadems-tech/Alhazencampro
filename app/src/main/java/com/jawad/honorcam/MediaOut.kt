package com.jawad.honorcam

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import java.io.File

/** Saves finished files into the shared gallery folders using MediaStore. */
object MediaOut {
    const val FOLDER = "AlhazenCam"

    private fun insert(
        ctx: Context, collection: Uri, name: String, mime: String, relPath: String, src: File
    ): Uri? {
        val cr = ctx.contentResolver
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = cr.insert(collection, v) ?: return null
        try {
            cr.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out) } }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            cr.update(uri, done, null, null)
        } catch (t: Throwable) {
            cr.delete(uri, null, null)
            return null
        }
        return uri
    }

    fun savePhoto(ctx: Context, src: File, name: String): Uri? =
        insert(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, name, "image/jpeg", "Pictures/$FOLDER", src)

    fun saveVideo(ctx: Context, src: File, name: String): Uri? =
        insert(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, name, "video/mp4", "Movies/$FOLDER", src)

    fun savePdf(ctx: Context, src: File, name: String): Uri? {
        val coll = if (Build.VERSION.SDK_INT >= 29) MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Files.getContentUri("external")
        return insert(ctx, coll, name, "application/pdf", "Documents/$FOLDER", src)
    }

    /** Small preview image for the thumbnail button. */
    fun loadThumbnail(ctx: Context, uri: Uri, isVideo: Boolean): Bitmap? = try {
        val cr: ContentResolver = ctx.contentResolver
        if (Build.VERSION.SDK_INT >= 29) cr.loadThumbnail(uri, Size(256, 256), null)
        else null
    } catch (t: Throwable) {
        null
    }
}
