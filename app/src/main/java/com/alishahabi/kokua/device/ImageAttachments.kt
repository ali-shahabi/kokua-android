package com.alishahabi.kokua.device

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import kotlin.random.Random

/** Pure helpers for turning attached photos into OpenAI-compatible data URLs. */
object AttachmentCodec {
    const val MIME_JPEG = "image/jpeg"
    const val MAX_EDGE = 1280

    /** Base64 data URL understood by OpenAI-compatible vision models. */
    fun dataUrl(bytes: ByteArray, mime: String = MIME_JPEG): String =
        "data:$mime;base64," + Base64.getEncoder().encodeToString(bytes)

    /** Fit (width, height) inside a maxEdge box while preserving aspect ratio. */
    fun scaledDimensions(width: Int, height: Int, maxEdge: Int = MAX_EDGE): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 0 to 0
        val longest = maxOf(width, height)
        if (longest <= maxEdge) return width to height
        val ratio = maxEdge.toDouble() / longest
        return maxOf(1, (width * ratio).toInt()) to maxOf(1, (height * ratio).toInt())
    }
}

/**
 * Stores photos the user attaches to a chat message in app-private storage as compressed JPEGs
 * (longest edge <= 1280 px) so messages can be reopened later without holding on to a content URI.
 */
class AttachmentStore(context: Context) {
    private val appContext = context.applicationContext
    private val dir: File
        get() = File(appContext.filesDir, "attachments").apply { mkdirs() }

    suspend fun importImage(uri: Uri): String = withContext(Dispatchers.IO) {
        val source = ImageDecoder.createSource(appContext.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val (w, h) = AttachmentCodec.scaledDimensions(info.size.width, info.size.height)
            if (w > 0 && h > 0) decoder.setTargetSize(w, h)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val out = ByteArrayOutputStream()
        try {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)) {
                throw IllegalStateException("Couldn't encode the photo.")
            }
        } finally {
            bitmap.recycle()
        }
        val file = File(dir, "att_${System.currentTimeMillis()}_${Random.nextInt(1000, 9999)}.jpg")
        file.writeBytes(out.toByteArray())
        file.absolutePath
    }

    /** Reads a stored photo as a data URL for the vision request; null if the file is gone. */
    fun dataUrl(path: String): String? = runCatching {
        val file = File(path)
        if (!file.isFile) return null
        val bytes = file.readBytes()
        if (bytes.isEmpty()) return null
        AttachmentCodec.dataUrl(bytes)
    }.getOrNull()

    /** Small in-memory decode for chat bubbles (downsampled by 2^n). */
    fun loadThumbnail(path: String, targetPx: Int = 520): Bitmap? = runCatching {
        val file = File(path)
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetPx && bounds.outHeight / (sample * 2) >= targetPx) {
            sample *= 2
        }
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    fun delete(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    fun deleteAll(paths: Collection<String>) {
        paths.forEach { delete(it) }
    }

    fun clearAll() {
        runCatching { dir.listFiles()?.forEach { it.delete() } }
    }
}
