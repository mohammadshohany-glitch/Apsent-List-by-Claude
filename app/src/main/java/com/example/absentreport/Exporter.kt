package com.example.absentreport

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

object Exporter {
    /** 3 JPG files (one per grade, in order 10/11/12), ONE PDF with all three grades, and previews. */
    data class Result(val jpgs: List<File>, val pdf: File, val previews: List<Bitmap>)

    fun export(ctx: Context, report: Report): Result {
        val dir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "reports").apply { mkdirs() }
        val tag = report.date.replace("/", "-").ifEmpty { "report" }

        val previews = ArrayList<Bitmap>()
        val jpgs = (1..3).map { g ->
            val bmp = ReportRenderer.toBitmap(report, g)
            previews.add(bmp)
            val f = File(dir, "absent_grade${ReportRenderer.gradeNumber(g)}_$tag.jpg")
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            f
        }
        val pdf = File(dir, "absent_all_grades_$tag.pdf")
        FileOutputStream(pdf).use { ReportRenderer.writePdf(report, it) }
        return Result(jpgs, pdf, previews)
    }

    /** Copies the files into Downloads/AbsentReports (no storage permission needed on Android 10+). */
    fun saveToDownloads(ctx: Context, files: List<File>): Int {
        var n = 0
        for (f in files) {
            val mime = if (f.extension == "pdf") "application/pdf" else "image/jpeg"
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, f.name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/AbsentReports")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: continue
            ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
            n++
        }
        return n
    }

    fun share(ctx: Context, files: List<File>) {
        val uris = ArrayList<Uri>(files.map {
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", it)
        })
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "اشتراک‌گذاری گزارش"))
    }
}
