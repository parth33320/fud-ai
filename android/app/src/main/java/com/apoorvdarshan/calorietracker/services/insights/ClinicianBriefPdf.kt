package com.apoorvdarshan.calorietracker.services.insights

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.apoorvdarshan.calorietracker.models.Promis29
import java.io.File
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Draws a [ClinicianBrief] as one A4 page. Text that would run past the page is cut, never pushed to a second page. */
object ClinicianBriefPdf {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 40f
    private const val DIRECTORY = "brief"

    fun write(context: Context, brief: ClinicianBrief, zone: ZoneId = ZoneId.systemDefault()): File {
        val dir = File(context.cacheDir, DIRECTORY).apply { mkdirs() }
        val file = File(dir, "clinician-brief.pdf")
        val document = PdfDocument()
        try {
            val page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create())
            draw(page.canvas, brief, zone)
            document.finishPage(page)
            file.outputStream().use { document.writeTo(it) }
        } finally {
            document.close()
        }
        return file
    }

    /** The share/view intent for [file], granted through the app's FileProvider. */
    fun viewIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Clinician brief")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Clinician brief").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private class Cursor(val canvas: Canvas) {
        var y = MARGIN
        val width = PAGE_WIDTH - 2 * MARGIN
        val limit = PAGE_HEIGHT - MARGIN

        fun text(value: String, size: Float, bold: Boolean = false, color: Int = Color.BLACK, gap: Float = 4f) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size
                this.color = color
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, width.toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
            if (y + layout.height > limit) return
            canvas.save()
            canvas.translate(MARGIN, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + gap
        }

        fun heading(value: String) {
            y += 8f
            text(value, 13f, bold = true, color = Color.rgb(30, 60, 110), gap = 3f)
            val paint = Paint().apply { color = Color.rgb(200, 205, 215); strokeWidth = 1f }
            canvas.drawLine(MARGIN, y, MARGIN + width, y, paint)
            y += 5f
        }
    }

    private fun draw(canvas: Canvas, brief: ClinicianBrief, zone: ZoneId) {
        val day = DateTimeFormatter.ISO_LOCAL_DATE.withZone(zone)
        val c = Cursor(canvas)
        c.text("Clinician Visit Brief", 22f, bold = true)
        c.text(
            "Generated ${day.format(brief.generatedAt)}. Patient-reported and device data, de-identified.",
            9.5f, color = Color.DKGRAY, gap = 6f
        )

        c.heading("Condition")
        c.text(brief.condition?.label ?: "Not selected", 11f)
        c.text("Period: ${brief.periodText}", 10f, color = Color.DKGRAY)

        c.heading("Top dietary triggers (food eaten 24-72 hours before flare days)")
        if (brief.triggers.isEmpty()) {
            c.text("No food stands out in the data so far.", 11f)
        } else {
            brief.triggers.forEachIndexed { index, t ->
                val ratio = when {
                    t.riskRatio == null -> "n/a"
                    t.riskRatio.isInfinite() -> "only before flares"
                    else -> String.format(Locale.US, "%.1fx", t.riskRatio)
                }
                val adjusted = if (t.adjusted) "  [Confounder adjusted]" else ""
                c.text(
                    "${index + 1}. ${t.name}: ${t.confidence.toInt()}% confidence, risk ratio $ratio (${t.verdict})$adjusted",
                    11f
                )
            }
        }

        c.heading("Sleep and HRV confounders")
        if (brief.confounderNotes.isEmpty()) {
            c.text("No flare day was explained by poor sleep or an unexplained HRV drop.", 11f)
        } else {
            brief.confounderNotes.forEach { c.text("- $it", 10.5f) }
        }

        c.heading("Validated scores")
        val rapid = brief.rapid3
        c.text(
            if (rapid == null) "RAPID3 (LOINC ${ClinicalCodes.RAPID3}): no result"
            else "RAPID3 (LOINC ${ClinicalCodes.RAPID3}): ${rapid.score} / 30, ${rapid.category.label}, ${day.format(rapid.timestamp)}",
            11f
        )
        val promis = brief.promis
        if (promis == null) {
            c.text("PROMIS-29 (LOINC ${ClinicalCodes.PROMIS_PANEL}): no result", 11f)
        } else {
            c.text("PROMIS-29 (LOINC ${ClinicalCodes.PROMIS_PANEL}, ${ClinicalCodes.PROMIS_PANEL_NAME}), ${day.format(promis.timestamp)}", 11f)
            Promis29.Domain.entries.forEach { domain ->
                val t = promis.tScores[domain.name] ?: return@forEach
                val flag = if (domain in brief.promisWorsened) "  (worse by 5 or more)" else ""
                c.text("   ${domain.label}: T ${t}$flag", 10f, gap = 1f)
            }
            c.text("   Pain intensity: ${promis.painIntensity} / 10", 10f)
            c.text("T-scores are an app estimate, not the official lookup tables. 50 is the population average.", 8.5f, color = Color.DKGRAY)
        }

        c.heading("Biomarkers")
        c.text(
            brief.latestCrp?.let { "CRP ${it.first} mg/L on ${day.format(it.second)}" } ?: "CRP: none logged",
            11f
        )
        c.text(
            brief.latestEsr?.let { "ESR ${it.first.toInt()} mm/hr on ${day.format(it.second)}" } ?: "ESR: none logged",
            11f
        )
        c.text(
            "Correlation in one person's data is not proof of cause. Decisions about diet and treatment belong to the patient and clinician.",
            8.5f, color = Color.DKGRAY
        )
    }
}
