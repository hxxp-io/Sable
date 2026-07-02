package com.hxxp.sable.ui.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Turns a picked image [Uri] into small, compressed bytes suitable for storing in the encrypted DB
 * (the profile avatar). Runs OFF the main thread; caps the longest edge at [MAX_DIM] and WebP-compresses
 * so the row stays tiny. On API 28+ [ImageDecoder] is used (it honours EXIF orientation, so photos
 * aren't sideways). Nothing here touches the network or writes any plaintext file.
 */
object AvatarImageProcessor {

    private const val MAX_DIM = 512
    private const val QUALITY = 80

    suspend fun process(context: Context, uri: Uri, io: CoroutineDispatcher = Dispatchers.IO): ByteArray? =
        withContext(io) {
            runCatching {
                val bitmap = decode(context, uri) ?: return@runCatching null
                val scaled = scaleDown(bitmap)
                // finally-recycle so a compress failure can't leak the native bitmaps.
                try {
                    ByteArrayOutputStream().use { out ->
                        scaled.compress(webpFormat(), QUALITY, out)
                        out.toByteArray()
                    }
                } finally {
                    scaled.recycle()
                    if (scaled !== bitmap && !bitmap.isRecycled) bitmap.recycle()
                }
            }.getOrNull()
        }

    private fun decode(context: Context, uri: Uri): Bitmap? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // compressible + scalable
                decoder.isMutableRequired = false
                val longest = max(info.size.width, info.size.height)
                decoder.setTargetSampleSize(max(1, longest / MAX_DIM)) // downsample during decode
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= MAX_DIM) return bitmap
        val scale = MAX_DIM.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).roundToInt().coerceAtLeast(1),
            (bitmap.height * scale).roundToInt().coerceAtLeast(1),
            true,
        )
    }

    @Suppress("DEPRECATION")
    private fun webpFormat(): Bitmap.CompressFormat =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }
}
