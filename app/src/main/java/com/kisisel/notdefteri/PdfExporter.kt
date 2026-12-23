package com.kisisel.notdefteri

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfExporter {
    private const val PAGE_WIDTH = 595   // A4 points
    private const val PAGE_HEIGHT = 842  // A4 points
    private const val MARGIN = 44

    fun exportNotes(context: Context, uri: Uri, notes: List<NoteItem>): Boolean {
        val doc = PdfDocument()
        val sdf = SimpleDateFormat("d MMM yyyy HH:mm", Locale("tr", "TR"))
        val contentWidth = PAGE_WIDTH - MARGIN * 2

        val headerPaint = Paint().apply {
            color = Color.rgb(51, 53, 96)
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val titlePaint = TextPaint().apply {
            color = Color.BLACK
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val metaPaint = Paint().apply {
            color = Color.DKGRAY
            textSize = 10f
            isAntiAlias = true
        }
        val bodyPaint = TextPaint().apply {
            color = Color.rgb(30, 30, 35)
            textSize = 11.5f
            isAntiAlias = true
        }
        val linePaint = Paint().apply {
            color = Color.LTGRAY
            strokeWidth = 1f
        }

        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
        var canvas = page.canvas
        var y = MARGIN.toFloat()

        canvas.drawText("Not Defteri — Dışa Aktarılan Notlar", MARGIN.toFloat(), y + 12f, headerPaint)
        y += 28f
        canvas.drawText("Oluşturma: ${sdf.format(Date())} • Toplam ${notes.size} not", MARGIN.toFloat(), y, metaPaint)
        y += 14f
        canvas.drawLine(MARGIN.toFloat(), y, (PAGE_WIDTH - MARGIN).toFloat(), y, linePaint)
        y += 18f

        fun newPage() {
            doc.finishPage(page)
            pageNum += 1
            page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
            canvas = page.canvas
            y = MARGIN.toFloat()
        }

        for (note in notes) {
            val titleText = note.title.ifBlank {
                note.body.lineSequence().firstOrNull()?.ifBlank { "Başlıksız not" } ?: "Başlıksız not"
            }
            val metaText = buildString {
                append(sdf.format(Date(note.updatedAt)))
                if (note.starred) append("  •  Yıldızlı")
                if (note.reminderAt != null) append("  •  Alarm: ${sdf.format(Date(note.reminderAt))}")
            }

            if (y > PAGE_HEIGHT - MARGIN - 90) newPage()

            canvas.save()
            canvas.translate(MARGIN.toFloat(), y)
            val titleLayout = StaticLayout.Builder.obtain(titleText, 0, titleText.length, titlePaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
            titleLayout.draw(canvas)
            canvas.restore()
            y += titleLayout.height + 4f

            canvas.drawText(metaText, MARGIN.toFloat(), y + 8f, metaPaint)
            y += 18f

            val bodyText = note.body.ifBlank { "(İçerik yok)" }
            val bodyLines = bodyText.split("\n")
            for (paragraph in bodyLines) {
                val safe = paragraph.ifEmpty { " " }
                val layout = StaticLayout.Builder.obtain(safe, 0, safe.length, bodyPaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(2f, 1.15f)
                    .build()
                if (y + layout.height > PAGE_HEIGHT - MARGIN) {
                    newPage()
                }
                canvas.save()
                canvas.translate(MARGIN.toFloat(), y)
                layout.draw(canvas)
                canvas.restore()
                y += layout.height + 3f
            }

            y += 10f
            if (y < PAGE_HEIGHT - MARGIN - 12) {
                canvas.drawLine(MARGIN.toFloat(), y, (PAGE_WIDTH - MARGIN).toFloat(), y, linePaint)
                y += 18f
            }
        }

        doc.finishPage(page)

        return try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                doc.writeTo(out)
            }
            doc.close()
            true
        } catch (_: Exception) {
            doc.close()
            false
        }
    }
}
