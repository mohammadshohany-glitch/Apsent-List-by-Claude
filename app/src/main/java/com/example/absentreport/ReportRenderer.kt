package com.example.absentreport

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import java.io.OutputStream
import kotlin.math.max

/**
 * Draws the report page for one grade, modelled on the PC program's output:
 * coloured header bar (title on the right, date pill on the left), a row of class
 * headers (class number + field of study), then 8 columns of absent names with
 * alternating row stripes and "×" in empty cells. Class 01 is the right-most column.
 *
 * The page is drawn on a fixed 1500 x 1060 canvas (A4-landscape ratio) and scaled
 * for the JPG (2x) and the PDF (A4 landscape, one page per grade).
 */
object ReportRenderer {
    const val PAGE_W = 1500f
    const val PAGE_H = 1060f
    private const val M = 40f
    private const val HEAD_H = 73f
    private const val COLHEAD_H = 67f
    private const val BODY_BOTTOM = 958f
    private const val COLUMNS = 8
    private const val MIN_ROWS = 20

    private class Theme(val dark: Int, val tint: Int, val stripe: Int)

    private val themes = listOf(
        Theme(Color.parseColor("#2E7D32"), Color.parseColor("#E8F5E9"), Color.parseColor("#F1F8F2")), // 10th green
        Theme(Color.parseColor("#215FA8"), Color.parseColor("#E3F0FB"), Color.parseColor("#EEF5FC")), // 11th blue
        Theme(Color.parseColor("#C0521F"), Color.parseColor("#FDEBE1"), Color.parseColor("#FEF3EC")), // 12th orange
    )
    private val INK = Color.parseColor("#1F2933")
    private val MUTED = Color.parseColor("#6B7280")
    private val GRID = Color.parseColor("#D5DBE1")
    private val EMPTY = Color.parseColor("#B8BEC6")

    fun gradeName(grade: Int) = when (grade) { 1 -> "دهم"; 2 -> "یازدهم"; else -> "دوازدهم" }
    fun gradeNumber(grade: Int) = 9 + grade   // 1->10, 2->11, 3->12

    private fun paint(size: Float, bold: Boolean, color: Int, align: Paint.Align = Paint.Align.CENTER) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            this.color = color
            textAlign = align
        }

    /** Draws text on one line, shrinking the font if it would not fit maxW. */
    private fun fitText(c: Canvas, text: String, x: Float, y: Float, p: Paint, maxW: Float, size: Float, minSize: Float = 7f) {
        p.textSize = size
        val w = p.measureText(text)
        if (w > maxW) p.textSize = max(minSize, size * maxW / w)
        c.drawText(text, x, y, p)
    }

    fun drawPage(c: Canvas, report: Report, grade: Int) {
        val th = themes[grade - 1]
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f; color = GRID }

        val left = M
        val right = PAGE_W - M
        val top = M
        val bottom = BODY_BOTTOM
        val colW = (right - left) / COLUMNS
        val frame = RectF(left, top, right, bottom)

        val perClass = (1..COLUMNS).map { s -> report.absences.filter { it.classNo == grade * 100 + s } }
        val rows = max(MIN_ROWS, perClass.maxOf { it.size })
        val bodyTop = top + HEAD_H + COLHEAD_H
        val rowH = (bottom - bodyTop) / rows

        // Everything inside the rounded frame is clipped to it.
        c.save()
        c.clipPath(Path().apply { addRoundRect(frame, 22f, 22f, Path.Direction.CW) })

        // Header bar
        fill.color = th.dark
        c.drawRect(left, top, right, top + HEAD_H, fill)
        val title = paint(28f, true, Color.WHITE, Paint.Align.RIGHT)
        c.drawText("غایبین پایه ${toPersianDigits(gradeNumber(grade).toString())}", right - 36f, top + HEAD_H / 2 + 10f, title)

        // Date pill (left) with "تاریخ:" label next to it
        fill.color = Color.argb(60, 255, 255, 255)
        c.drawRoundRect(RectF(left + 38f, top + 18f, left + 141f, top + 58f), 12f, 12f, fill)
        c.drawText(toPersianDigits(report.date), left + 89.5f, top + 44f, paint(17f, true, Color.WHITE))
        c.drawText("تاریخ:", left + 192f, top + 43f, paint(18f, false, Color.argb(220, 255, 255, 255), Paint.Align.RIGHT))

        // Class header band
        fill.color = th.tint
        c.drawRect(left, top + HEAD_H, right, bodyTop, fill)

        // Row stripes
        fill.color = th.stripe
        for (r in 0 until rows step 2) c.drawRect(left, bodyTop + r * rowH, right, bodyTop + (r + 1) * rowH, fill)

        // Grid lines
        for (r in 1 until rows) c.drawLine(left, bodyTop + r * rowH, right, bodyTop + r * rowH, grid)
        for (s in 1 until COLUMNS) c.drawLine(right - s * colW, top + HEAD_H, right - s * colW, bottom, grid)
        fill.color = th.dark
        c.drawRect(left, bodyTop - 1.5f, right, bodyTop + 1.5f, fill)

        // Column headers and names
        val headP = paint(16.5f, true, INK)
        val fieldP = paint(9.5f, false, MUTED)
        val nameP = paint(13.5f, false, INK)
        val emptyP = paint(12f, false, EMPTY)
        val nameSize = if (rowH < 32f) rowH * 0.42f else 13.5f

        for (s in 0 until COLUMNS) {
            val cx = right - (s + 0.5f) * colW
            val classNo = grade * 100 + s + 1
            fitText(c, "کلاس ${toPersianDigits(classNo.toString())}", cx, top + HEAD_H + 27f, headP, colW - 10f, 16.5f)
            report.fields[classNo]?.let { fitText(c, it, cx, top + HEAD_H + 46f, fieldP, colW - 10f, 9.5f, 6f) }

            for (r in 0 until rows) {
                val base = bodyTop + r * rowH + rowH / 2
                val a = perClass[s].getOrNull(r)
                if (a == null) c.drawText("×", cx, base + 4f, emptyP)
                else fitText(c, a.fullName, cx, base + nameSize * 0.35f, nameP, colW - 12f, nameSize)
            }
        }
        c.restore()

        // Outer border
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = th.dark }
        c.drawRoundRect(frame, 22f, 22f, border)
    }

    /** JPG source image for one grade: 3000 x 2120 px. */
    fun toBitmap(report: Report, grade: Int): Bitmap {
        val bmp = Bitmap.createBitmap((PAGE_W * 2).toInt(), (PAGE_H * 2).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        c.scale(2f, 2f)
        drawPage(c, report, grade)
        return bmp
    }

    /** One PDF for all three grades: A4 landscape, page 1 = 10th, 2 = 11th, 3 = 12th. Text stays vector. */
    fun writePdf(report: Report, out: OutputStream) {
        val pw = 842
        val ph = 595
        val doc = PdfDocument()
        for (g in 1..3) {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, g).create())
            val c = page.canvas
            c.drawColor(Color.WHITE)
            c.scale(pw / PAGE_W, ph / PAGE_H)
            drawPage(c, report, g)
            doc.finishPage(page)
        }
        doc.writeTo(out)
        doc.close()
    }
}
