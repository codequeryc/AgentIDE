package com.personal.freellm.agent

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

/** Decodes, downsizes and encodes images so they are small enough to send to a vision model. */
object ImageUtil {
    private const val MAX_SIDE = 1280

    fun decode(context: Context, uri: Uri, maxSide: Int): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 28) {
            // ImageDecoder also applies the EXIF rotation of camera photos.
            val src = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
            android.graphics.ImageDecoder.decodeBitmap(src) { dec, info, _ ->
                dec.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                val big = max(info.size.width, info.size.height)
                if (big > maxSide) {
                    val f = maxSide.toFloat() / big
                    dec.setTargetSize((info.size.width * f).toInt().coerceAtLeast(1), (info.size.height * f).toInt().coerceAtLeast(1))
                }
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }?.let { scaleDown(it, maxSide) }
        }
    }.getOrNull()

    fun decodeFile(file: File, maxSide: Int): Bitmap? = runCatching {
        BitmapFactory.decodeFile(file.path)?.let { scaleDown(it, maxSide) }
    }.getOrNull()

    private fun scaleDown(b: Bitmap, maxSide: Int): Bitmap {
        val big = max(b.width, b.height)
        if (big <= maxSide) return b
        val f = maxSide.toFloat() / big
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt().coerceAtLeast(1), (b.height * f).toInt().coerceAtLeast(1), true)
    }

    /** data:image/jpeg;base64,... for the OpenAI-style image_url content part. */
    fun toDataUrl(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun uriToDataUrl(context: Context, uri: Uri): String? = decode(context, uri, MAX_SIDE)?.let { toDataUrl(it) }

    fun fileToDataUrl(file: File): String? = decodeFile(file, MAX_SIDE)?.let { toDataUrl(it) }
}
