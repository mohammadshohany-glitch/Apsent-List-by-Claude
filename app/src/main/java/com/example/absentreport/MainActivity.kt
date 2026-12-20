package com.example.absentreport

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var status: TextView
    private lateinit var previews: LinearLayout
    private lateinit var actions: LinearLayout
    private var files: List<File> = emptyList()

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) load(uri)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(16), dp(24), dp(16), dp(24))
        }

        root.addView(TextView(this).apply {
            text = "گزارش غائبین"
            textSize = 24f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })

        root.addView(Button(this).apply {
            text = "انتخاب فایل اکسل غائبین"
            setOnClickListener { picker.launch(arrayOf("*/*")) }
        })

        status = TextView(this).apply {
            text = "فایل خروجی غائبین روزانه را انتخاب کنید."
            setPadding(0, dp(12), 0, dp(12))
        }
        root.addView(status)

        actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
        }
        val weight = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        actions.addView(Button(this).apply {
            text = "اشتراک‌گذاری"
            setOnClickListener { Exporter.share(this@MainActivity, files) }
        }, weight)
        actions.addView(Button(this).apply {
            text = "ذخیره در دانلودها"
            setOnClickListener {
                val n = Exporter.saveToDownloads(this@MainActivity, files)
                Toast.makeText(this@MainActivity, "$n فایل در Downloads/AbsentReports ذخیره شد", Toast.LENGTH_LONG).show()
            }
        }, weight)
        root.addView(actions)

        previews = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(previews)

        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun load(uri: Uri) {
        status.text = "در حال ساخت گزارش…"
        actions.visibility = View.GONE
        previews.removeAllViews()
        Thread {
            try {
                val name = contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (i >= 0 && c.moveToFirst()) c.getString(i) else null
                }
                val bytes = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                val report = AbsenceParser.parse(bytes, name)
                val outs = Exporter.export(this, report)
                runOnUiThread { show(report, outs) }
            } catch (e: Exception) {
                runOnUiThread { status.text = "خطا: ${e.message}" }
            }
        }.start()
    }

    private fun show(report: Report, outs: Exporter.Result) {
        val perGrade = (1..3).joinToString("، ") {
            "${ReportRenderer.gradeName(it)}: ${toPersianDigits(report.count(it).toString())}"
        }
        var msg = "تاریخ: ${toPersianDigits(report.date)}\n" +
            "جمع غائبین: ${toPersianDigits(report.absences.size.toString())} ($perGrade)"
        if (report.skipped > 0) {
            msg += "\n${toPersianDigits(report.skipped.toString())} ردیف با کلاس نامعتبر نادیده گرفته شد."
        }
        status.text = msg

        files = outs.jpgs + outs.pdf   // 3 JPGs + 1 PDF (all grades)
        actions.visibility = View.VISIBLE

        for ((i, bmp) in outs.previews.withIndex()) {
            previews.addView(TextView(this).apply {
                text = "پایه ${ReportRenderer.gradeName(i + 1)}"
                textSize = 18f
                setPadding(0, dp(16), 0, dp(6))
            })
            previews.addView(ImageView(this).apply {
                adjustViewBounds = true
                setImageBitmap(bmp)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            })
        }
    }
}
