package com.bacojaco.galleryscroll

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns
import android.util.Size
import kotlin.math.min
import kotlin.math.roundToInt

val Media.uri: Uri
    get() = ContentUris.withAppendedId(
        if (kind == Kind.VIDEO) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        id,
    )

/** Reads photos and videos from the phone's media library. */
class Gallery(private val context: Context) {
    private val screen = context.resources.displayMetrics.let { Size(it.widthPixels, it.heightPixels) }

    /** Everything that isn't in the trash. */
    fun all(): List<Media> {
        val columns = arrayOf(
            FileColumns._ID, FileColumns.MEDIA_TYPE, FileColumns.SIZE, FileColumns.DATE_TAKEN,
            FileColumns.DATE_MODIFIED, FileColumns.RELATIVE_PATH, FileColumns.DURATION,
            FileColumns.DISPLAY_NAME,
        )
        val types = "${FileColumns.MEDIA_TYPE} IN (${FileColumns.MEDIA_TYPE_IMAGE}, ${FileColumns.MEDIA_TYPE_VIDEO})"
        val uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        return buildList {
            context.contentResolver.query(uri, columns, types, null, null)?.use {
                while (it.moveToNext()) {
                    val folder = it.getString(5).orEmpty()
                    val taken = it.getLong(3)
                    val named = if (taken > 0) null else dateFromName(it.getString(7).orEmpty())
                    add(Media(
                        id = it.getLong(0),
                        kind = when {
                            it.getInt(1) == FileColumns.MEDIA_TYPE_VIDEO -> Kind.VIDEO
                            folder.contains("screenshots", ignoreCase = true) -> Kind.SCREENSHOT
                            else -> Kind.PHOTO
                        },
                        size = it.getLong(2),
                        date = if (taken > 0) taken else named?.first ?: (it.getLong(4) * 1000),
                        dateIsExact = taken > 0 || named?.second == true,
                        folder = folder,
                        duration = it.getLong(6),
                    ))
                }
            }
        }
    }

    /** A photo sized for the screen, or a still from a video. Null if it can't be read. */
    fun picture(media: Media): Bitmap? {
        if (media.kind != Kind.VIDEO) decode(media, screen, ImageDecoder.ALLOCATOR_DEFAULT)?.let { return it }
        return runCatching { context.contentResolver.loadThumbnail(media.uri, screen, null) }.getOrNull()
    }

    fun smallPicture(media: Media): Bitmap? = decode(media, Size(512, 512), ImageDecoder.ALLOCATOR_SOFTWARE)

    private fun decode(media: Media, fit: Size, memory: Int): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, media.uri)) { decoder, info, _ ->
            val scale = min(fit.width / info.size.width.toFloat(), fit.height / info.size.height.toFloat())
            if (scale < 1) {
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1),
                )
            }
            decoder.allocator = memory
        }
    }.getOrNull()
}

/** Higher means sharper. Compares each pixel with its neighbours; blur evens them out. */
fun sharpness(bitmap: Bitmap): Double {
    val w = bitmap.width
    val h = bitmap.height
    if (w < 3 || h < 3) return 0.0
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    val grey = IntArray(pixels.size) {
        val p = pixels[it]
        ((p shr 16 and 255) * 3 + (p shr 8 and 255) * 6 + (p and 255)) / 10
    }
    var sum = 0.0
    var squares = 0.0
    for (y in 1 until h - 1) {
        for (x in 1 until w - 1) {
            val i = y * w + x
            val edge = 4 * grey[i] - grey[i - 1] - grey[i + 1] - grey[i - w] - grey[i + w]
            sum += edge
            squares += edge.toDouble() * edge
        }
    }
    val count = (w - 2.0) * (h - 2)
    return squares / count - (sum / count) * (sum / count)
}
