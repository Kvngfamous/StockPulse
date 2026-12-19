package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object ImageUtils {
    private const val MAX_DIM_PX = 180
    private const val MAX_BASE64_LEN = 42000

    fun compressBitmapToBase64(raw: Bitmap, rotationDegrees: Int = 0): String? = runCatching {
        val oriented = if (rotationDegrees != 0) {
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                if (it != raw) raw.recycle()
            }
        } else {
            raw
        }

        val scale = MAX_DIM_PX.toFloat() / max(oriented.width, oriented.height).toFloat()
        val resized = if (scale < 1f) {
            val w = max(1, (oriented.width * scale).roundToInt())
            val h = max(1, (oriented.height * scale).roundToInt())
            Bitmap.createScaledBitmap(oriented, w, h, true).also {
                if (it != oriented) oriented.recycle()
            }
        } else {
            oriented
        }

        var encoded = ""
        for (quality in listOf(72, 55, 40, 28)) {
            val baos = ByteArrayOutputStream()
            resized.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            val candidate = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            encoded = candidate
            if (candidate.length <= MAX_BASE64_LEN) break
        }
        resized.recycle()
        if (encoded.length <= MAX_BASE64_LEN) encoded else null
    }.getOrNull()

    fun compressUriToBase64(context: Context, uri: Uri): String? = runCatching {
        val resolver = context.contentResolver
        // First pass: measure image bounds
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        var sample = 1
        while (srcW / (sample * 2) >= MAX_DIM_PX && srcH / (sample * 2) >= MAX_DIM_PX) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        compressBitmapToBase64(raw)
    }.getOrNull()

    fun decodeBase64ToImageBitmap(base64: String): ImageBitmap? {
        if (base64.isBlank()) return null
        return runCatching {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
}
