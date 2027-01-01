package com.note.journal.nativeapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.text.Html
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

data class LedgerSubscriberCandidate(
    val fullName: String,
    val phone: String,
    val address: String,
    val amount: String,
    val accumulated: String,
    val required: String,
    val confidence: Int,
    val selectedByDefault: Boolean,
    val printedText: String
)

data class LedgerScanResult(
    val rows: List<LedgerSubscriberCandidate>,
    val pageConfidence: Int
)

class LedgerOcrEngine(private val context: Context) {
    suspend fun scan(uri: Uri): LedgerScanResult = withContext(Dispatchers.IO) {
        var bitmap: Bitmap? = null
        var tess: TessBaseAPI? = null
        try {
            val preparedBitmap = decodeAndPrepare(uri)
            bitmap = preparedBitmap
            val dataRoot = File(context.filesDir, "note-native-tesseract")
            val tessdata = File(dataRoot, "tessdata")
            if (!tessdata.exists() && !tessdata.mkdirs()) {
                error("تعذّر تجهيز ملفات قراءة الكشف.")
            }
            listOf("ara", "eng").forEach { language ->
                val model = File(tessdata, "$language.traineddata")
                if (!model.exists() || model.length() < 500_000L) {
                    context.assets.open("tessdata/$language.traineddata").use { input ->
                        model.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
            tess = TessBaseAPI()
            check(tess.init(dataRoot.absolutePath, "ara+eng")) {
                "تعذّر تشغيل محرك قراءة العربية والإنجليزية."
            }
            tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
            tess.setVariable("preserve_interword_spaces", "1")
            tess.setImage(preparedBitmap)
            val html = tess.getHOCRText(0).orEmpty()
            if (!html.contains("ocrx_word")) error("لم يتم التعرف على كلمات واضحة من الصفحة.")
            val pageConfidence = tess.meanConfidence().coerceIn(0, 100)
            val rows = parseLedgerTable(html)
            if (rows.isEmpty()) {
                error("لم يتم التعرف على عناوين أعمدة الكشف. تأكد من ظهور رأس الجدول كاملاً.")
            }
            LedgerScanResult(rows, pageConfidence)
        } finally {
            tess?.recycle()
            bitmap?.takeUnless { it.isRecycled }?.recycle()
        }
    }

    private fun decodeAndPrepare(uri: Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "تعذّر فتح الصورة." }
            BitmapFactory.decodeStream(input, null, bounds)
        }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "ملف الصورة غير صالح." }
        var sample = 1
        while (bounds.outWidth / sample > 2200 || bounds.outHeight / sample > 2200) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        var bitmap = context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "تعذّر قراءة الصورة." }
            BitmapFactory.decodeStream(input, null, options)
        } ?: error("تعذّر فك ترميز الصورة.")

        val orientation = runCatching {
            context.contentResolver.openInputStream(uri).use { input ->
                input?.let { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        var rotation = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (rotation == 0f && bitmap.height > bitmap.width * 1.08f) rotation = 90f
        if (rotation != 0f) {
            val matrix = Matrix().apply { postRotate(rotation) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) {
                bitmap.recycle()
                bitmap = rotated
            }
        }

        removeBluePenInk(bitmap)
        val prepared = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(prepared)
        val gray = ColorMatrix().apply { setSaturation(0f) }
        val contrast = ColorMatrix(floatArrayOf(
            1.18f, 0f, 0f, 0f, -23f,
            0f, 1.18f, 0f, 0f, -23f,
            0f, 0f, 1.18f, 0f, -23f,
            0f, 0f, 0f, 1f, 0f
        ))
        gray.postConcat(contrast)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(gray)
        }
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
        bitmap.recycle()
        return prepared
    }

    private fun removeBluePenInk(bitmap: Bitmap) {
        val width = bitmap.width
        val row = IntArray(width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            for (x in 0 until width) {
                val pixel = row[x]
                val red = Color.red(pixel)
                val green = Color.green(pixel)
                val blue = Color.blue(pixel)
                if (blue > red + 18 && blue > green + 10 && blue - red > 18) {
                    row[x] = Color.WHITE
                }
            }
            bitmap.setPixels(row, 0, width, 0, y, width, 1)
        }
    }

    private data class Word(
        val text: String,
        val confidence: Int,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    ) {
        val centerX: Double get() = (left + right) / 2.0
        val centerY: Double get() = (top + bottom) / 2.0
        val height: Int get() = bottom - top
    }

    private data class Row(val words: MutableList<Word>) {
        val centerY: Double get() = words.map { it.centerY }.average()
        val text: String get() = words.joinToString(" ") { it.text }
    }

    private fun parseLedgerTable(hocr: String): List<LedgerSubscriberCandidate> {
        val words = parseWords(hocr)
        if (words.size < 12) return emptyList()
        val heights = words.map { it.height }.sorted()
        val medianHeight = heights[heights.size / 2].coerceAtLeast(8)
        val rowTolerance = max(10.0, medianHeight * 1.55)
        val rows = mutableListOf<Row>()
        words.sortedWith(compareBy<Word> { it.centerY }.thenByDescending { it.centerX }).forEach { word ->
            val current = rows.lastOrNull()
            if (current == null || abs(current.centerY - word.centerY) > rowTolerance) {
                rows += Row(mutableListOf(word))
            } else {
                current.words += word
            }
        }

        val headerRules = linkedMapOf(
            "name" to Regex("الاسم|اسم"),
            "phone" to Regex("الجوال|الهاتف"),
            "address" to Regex("المنطقة|المنطقه"),
            "accumulated" to Regex("المتأخرات|المتاخرات"),
            "amount" to Regex("المبلغ"),
            "required" to Regex("المطلوب"),
            "notes" to Regex("الملاحظات|ملاحظات|ملاحظ")
        )
        val header = rows.take(24).maxByOrNull { row ->
            val normalized = normalizeArabic(row.text)
            headerRules.values.count { it.containsMatchIn(normalized) }
        } ?: return emptyList()
        val headerText = normalizeArabic(header.text)
        val score = headerRules.values.count { it.containsMatchIn(headerText) }
        if (score < 3 || !headerRules.getValue("name").containsMatchIn(headerText) ||
            !headerRules.getValue("phone").containsMatchIn(headerText)
        ) return emptyList()

        val centers = headerRules.mapNotNull { (key, rule) ->
            val matching = header.words.filter { rule.containsMatchIn(normalizeArabic(it.text)) }
            if (matching.isEmpty()) null else key to matching.map { it.centerX }.average()
        }.toMap()
        val order = centers.keys.sortedBy { centers.getValue(it) }
        if (order.size < 3) return emptyList()
        val maxRight = words.maxOf { it.right }.toDouble() + medianHeight * 3
        val bounds = mutableMapOf<String, Pair<Double, Double>>()
        val inferredLeft = (centers.getValue(order[0]) -
            (centers.getValue(order[1]) - centers.getValue(order[0])) / 2.0).coerceAtLeast(0.0)
        order.forEachIndexed { index, key ->
            val center = centers.getValue(key)
            val left = if (index == 0) inferredLeft else {
                (centers.getValue(order[index - 1]) + center) / 2.0
            }
            val right = if (index == order.lastIndex) maxRight else {
                (center + centers.getValue(order[index + 1])) / 2.0
            }
            bounds[key] = left to right
        }
        fun cell(row: Row, key: String): List<Word> {
            val interval = bounds[key] ?: return emptyList()
            return row.words.filter { it.centerX >= interval.first && it.centerX < interval.second }
        }
        fun text(wordsInCell: List<Word>, minConfidence: Int, rtl: Boolean = false): String =
            wordsInCell.filter { it.confidence >= minConfidence }
                .sortedBy { if (rtl) -it.centerX else it.centerX }
                .joinToString(" ") { it.text }.trim()
        fun numeric(wordsInCell: List<Word>): String {
            val raw = normalizeDigits(text(wordsInCell, 45))
                .replace('٫', '.').replace('٬', '.').replace('،', '.')
                .replace(Regex("[^0-9.\\-]"), "")
            val match = Regex("-?[0-9]{1,10}(?:\\.[0-9]{1,2})?").find(raw) ?: return ""
            val number = match.value.toDoubleOrNull() ?: return ""
            return if (number.isFinite() && abs(number) <= 1_000_000_000_000.0) {
                DecimalValue.format(number)
            } else ""
        }

        val output = mutableListOf<LedgerSubscriberCandidate>()
        rows.filter { it !== header && it.centerY > header.centerY + medianHeight * 1.2 }.forEach { row ->
            val nameWords = cell(row, "name").filter {
                it.confidence >= 55 && Regex("[\\u0600-\\u06FF]").containsMatchIn(it.text)
            }
            val fullName = nameWords.sortedByDescending { it.centerX }
                .joinToString(" ") { it.text.replace(Regex("[^\\u0600-\\u06FFA-Za-z'()-]"), "") }
                .replace(Regex("\\s+"), " ").trim()
            val phoneDigits = normalizeDigits(text(cell(row, "phone"), 40))
                .filter { it.isDigit() }
            val phoneMatch = Regex("(?:970)?0?5[69][0-9]{7}").find(phoneDigits)?.value.orEmpty()
            val phone = normalizePhone(phoneMatch)
            val regionWords = cell(row, "address").filter { it.confidence >= 50 }
            val address = text(regionWords, 50, rtl = true)
                .replace(Regex("[^\\u0600-\\u06FFA-Za-z0-9\\s.-]"), " ")
                .replace(Regex("\\s+"), " ").trim().take(80)
            val accumulated = numeric(cell(row, "accumulated"))
            val amount = numeric(cell(row, "amount"))
            val required = numeric(cell(row, "required"))
            val used = nameWords +
                cell(row, "phone").filter { it.confidence >= 40 } +
                regionWords +
                cell(row, "accumulated").filter { it.confidence >= 40 } +
                cell(row, "amount").filter { it.confidence >= 40 } +
                cell(row, "required").filter { it.confidence >= 40 }
            val confidence = if (used.isEmpty()) 0 else used.map { it.confidence }.average().toInt()
            val hasAnyData = fullName.length >= 2 || phone.isNotBlank() || address.isNotBlank() ||
                accumulated.isNotBlank() || amount.isNotBlank() || required.isNotBlank()
            if (hasAnyData) {
                output += LedgerSubscriberCandidate(
                    fullName = fullName,
                    phone = phone,
                    address = address,
                    amount = amount,
                    accumulated = accumulated,
                    required = required,
                    confidence = confidence,
                    selectedByDefault = fullName.length >= 3 && phone.length >= 9 && confidence >= 60,
                    printedText = listOf(fullName, phone, address, accumulated, amount, required)
                        .filter { it.isNotBlank() }.joinToString(" | ")
                )
            }
        }
        return output
    }

    private fun parseWords(hocr: String): List<Word> {
        val pattern = Regex(
            """<span\b(?=[^>]*class=['"][^'"]*\bocrx_word\b[^'"]*['"])[^>]*>([\s\S]*?)</span>""",
            RegexOption.IGNORE_CASE
        )
        val words = mutableListOf<Word>()
        pattern.findAll(hocr).forEach { match ->
            val element = match.value
            val title = Regex("""\btitle=['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
                .find(element)?.groupValues?.getOrNull(1).orEmpty()
            val box = Regex("""bbox\s+(-?\d+)\s+(-?\d+)\s+(-?\d+)\s+(-?\d+)""")
                .find(title) ?: return@forEach
            val confidence = Regex("""x_wconf\s+(\d+)""").find(title)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val decoded = Html.fromHtml(match.groupValues[1], Html.FROM_HTML_MODE_LEGACY)
                .toString().replace(Regex("\\s+"), " ").trim()
            val values = box.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
            if (decoded.isBlank() || values.size != 4 || values[2] <= values[0] || values[3] <= values[1]) return@forEach
            words += Word(decoded, confidence, values[0], values[1], values[2], values[3])
        }
        return words
    }

    private fun normalizeArabic(value: String): String =
        value.lowercase(Locale.ROOT)
            .replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "")
            .replace(Regex("[^\\u0600-\\u06FFa-z0-9]"), "")

    private fun normalizeDigits(value: String): String {
        val arabic = "٠١٢٣٤٥٦٧٨٩"
        val persian = "۰۱۲۳۴۵۶۷۸۹"
        return value.map { char ->
            val index = arabic.indexOf(char)
            when {
                index >= 0 -> ('0'.code + index).toChar()
                persian.indexOf(char) >= 0 -> ('0'.code + persian.indexOf(char)).toChar()
                else -> char
            }
        }.joinToString("")
    }

    private fun normalizePhone(raw: String): String {
        var digits = raw
        if (digits.startsWith("970")) digits = digits.removePrefix("970")
        if (digits.length == 9 && (digits.startsWith("59") || digits.startsWith("56"))) digits = "0$digits"
        return digits
    }

    private object DecimalValue {
        fun format(value: Double): String {
            val rounded = kotlin.math.round(value * 100.0) / 100.0
            return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
        }
    }
}
