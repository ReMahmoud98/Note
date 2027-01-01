package com.note.journal.nativeapp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object NativePdfExporter {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val LEFT = 44f
    private const val RIGHT = PAGE_WIDTH - 44f
    private const val TOP = 54f
    private const val BOTTOM = PAGE_HEIGHT - 54f

    suspend fun exportText(
        context: Context,
        destination: Uri,
        title: String,
        body: String,
        subtitle: String = ""
    ) = withContext(Dispatchers.IO) {
        val document = PdfDocument()
        var pageNumber = 0
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var y = TOP

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 80, 62)
            textSize = 23f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 11f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(35, 42, 39)
            textSize = 13f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = 9f
        }

        fun startPage() {
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            page = document.startPage(info)
            canvas = page!!.canvas
            canvas!!.drawColor(Color.WHITE)
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(220, 228, 223)
                strokeWidth = 1f
            }
            canvas!!.drawLine(LEFT, 34f, RIGHT, 34f, linePaint)
            y = TOP
        }

        fun finishPage() {
            val currentCanvas = canvas ?: return
            currentCanvas.drawText("Note", LEFT, PAGE_HEIGHT - 24f, footerPaint)
            currentCanvas.drawText(pageNumber.toString(), RIGHT - 10f, PAGE_HEIGHT - 24f, footerPaint)
            page?.let(document::finishPage)
            page = null
            canvas = null
        }

        fun drawLayout(layout: StaticLayout, paint: TextPaint) {
            for (line in 0 until layout.lineCount) {
                val lineHeight = (layout.getLineBottom(line) - layout.getLineTop(line)).toFloat()
                if (y + lineHeight > BOTTOM) {
                    finishPage()
                    startPage()
                }
                val currentCanvas = canvas ?: error("PDF page is not available")
                val lineTop = layout.getLineTop(line).toFloat()
                currentCanvas.save()
                currentCanvas.translate(LEFT, y)
                currentCanvas.clipRect(0f, 0f, RIGHT - LEFT, lineHeight)
                currentCanvas.translate(0f, -lineTop)
                layout.draw(currentCanvas)
                currentCanvas.restore()
                y += lineHeight
            }
        }

        fun layoutFor(text: String, paint: TextPaint, width: Int): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                .setLineSpacing(2f, 1.2f)
                .setIncludePad(false)
                .build()

        try {
            startPage()
            drawLayout(layoutFor(title.ifBlank { "ملاحظة" }, titlePaint, (RIGHT - LEFT).toInt()), titlePaint)
            if (subtitle.isNotBlank()) {
                y += 5f
                drawLayout(layoutFor(subtitle, subtitlePaint, (RIGHT - LEFT).toInt()), subtitlePaint)
            }
            y += 14f
            val separator = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(220, 228, 223)
                strokeWidth = 1f
            }
            canvas!!.drawLine(LEFT, y, RIGHT, y, separator)
            y += 14f

            val paragraphs = body.replace("\r", "").split("\n")
            paragraphs.forEach { paragraph ->
                if (paragraph.isBlank()) {
                    y += 10f
                } else {
                    val layout = layoutFor(paragraph, bodyPaint, (RIGHT - LEFT).toInt())
                    drawLayout(layout, bodyPaint)
                    y += 7f
                }
            }
            finishPage()
            val output = context.contentResolver.openOutputStream(destination)
                ?: error("تعذّر فتح ملف PDF للحفظ.")
            output.use { document.writeTo(it) }
        } finally {
            if (page != null) runCatching { finishPage() }
            document.close()
        }
    }
}
