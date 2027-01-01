package com.note.journal.nativeapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.InputStream

object NativeImageAttachments {
    private const val MAX_IMAGES = 8
    private const val MAX_ENCODED_CHARS = 7_200_000

    suspend fun fromUri(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "تعذّر فتح الصورة." }
            BitmapFactory.decodeStream(input, null, bounds)
        }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "ملف الصورة غير صالح." }
        var sample = 1
        while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        var bitmap = context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "تعذّر قراءة الصورة." }
            BitmapFactory.decodeStream(input, null, options)
        } ?: error("تعذّر فك ترميز الصورة.")

        try {
            val orientation = runCatching {
                context.contentResolver.openInputStream(uri).use { input ->
                    input?.let { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
                }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
            val rotation = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (rotation != 0f) {
                val matrix = Matrix().apply { postRotate(rotation) }
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated !== bitmap) {
                    bitmap.recycle()
                    bitmap = rotated
                }
            }

            val output = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, output)
            if (output.size() > 2_800_000) {
                output.reset()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 64, output)
            }
            require(output.size() <= 2_800_000) { "حجم الصورة كبير. اختر صورة أصغر." }
            val encoded = "data:image/jpeg;base64," +
                Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            require(encoded.length <= MAX_ENCODED_CHARS) { "الصورة أكبر من الحد المسموح." }
            encoded
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    suspend fun thumbnail(context: Context, dataUrl: String, maxSide: Int = 240): Bitmap? =
        withContext(Dispatchers.IO) {
            val marker = dataUrl.indexOf(',')
            if (marker < 0 || !dataUrl.startsWith("data:image/")) return@withContext null
            val bytes = runCatching { Base64.decode(dataUrl.substring(marker + 1), Base64.DEFAULT) }.getOrNull()
                ?: return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > maxSide * 2 || bounds.outHeight / sample > maxSide * 2) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }

    fun parse(raw: String): List<String> = runCatching {
        val array = JSONArray(raw)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optString(index)
                if (item.startsWith("data:image/") && item.length <= MAX_ENCODED_CHARS) add(item)
            }
        }.take(MAX_IMAGES)
    }.getOrDefault(emptyList())

    fun encode(images: List<String>): String =
        JSONArray().apply {
            images.take(MAX_IMAGES).forEach { value ->
                if (value.startsWith("data:image/") && value.length <= MAX_ENCODED_CHARS) put(value)
            }
        }.toString()
}
