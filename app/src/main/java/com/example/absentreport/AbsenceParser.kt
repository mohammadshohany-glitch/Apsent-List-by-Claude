package com.example.absentreport

data class Absence(val first: String, val last: String, val classNo: Int) {
    val fullName: String get() = "$first $last".trim()
}

data class Report(
    val date: String,
    val absences: List<Absence>,
    val skipped: Int,
    val fields: Map<Int, String>,   // class number -> field of study, e.g. 101 -> "شبکه و نرم افزار رایانه"
) {
    fun count(grade: Int): Int = absences.count { it.classNo / 100 == grade }
}

/** Digits: Persian/Arabic -> Latin. */
fun toLatinDigits(s: String): String = buildString {
    for (ch in s) append(
        when (ch) {
            in '۰'..'۹' -> '0' + (ch - '۰')
            in '٠'..'٩' -> '0' + (ch - '٠')
            else -> ch
        }
    )
}

/** Digits: Latin -> Persian. */
fun toPersianDigits(s: String): String = buildString {
    for (ch in toLatinDigits(s)) append(if (ch in '0'..'9') '۰' + (ch - '0') else ch)
}

/**
 * Reads the school's "absent" export. The file is named .xls but is really an HTML table,
 * so it is parsed as HTML (no extra libraries needed).
 */
object AbsenceParser {
    private val opts = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    private val rowRe = Regex("<tr[^>]*>(.*?)</tr>", opts)
    private val cellRe = Regex("<t[dh][^>]*>(.*?)</t[dh]>", opts)
    private val tagRe = Regex("<[^>]*>")
    private val spaceRe = Regex("\\s+")
    private val dateRe = Regex("تاریخ\\s*:\\s*([0-9۰-۹٠-٩]+/[0-9۰-۹٠-٩]+/[0-9۰-۹٠-٩]+)")
    private val fileDateRe = Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})")
    private val classRe = Regex("\\d{3}")
    private val fieldRe = Regex("\\(([^)]*)\\)")

    private fun clean(html: String): String = tagRe.replace(html, "")
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
        .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
        .replace('ي', 'ی').replace('ك', 'ک')   // Arabic yeh/kaf -> Persian
        .replace(spaceRe, " ").trim()

    fun parse(bytes: ByteArray, fileName: String?): Report {
        val text = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")

        val rows = rowRe.findAll(text)
            .map { r -> cellRe.findAll(r.groupValues[1]).map { clean(it.groupValues[1]) }.toList() }
            .filter { it.isNotEmpty() }
            .toList()

        val headerIdx = rows.indexOfFirst { "کلاس" in it }
        require(headerIdx >= 0) { "ستون «کلاس» در فایل پیدا نشد" }
        val header = rows[headerIdx]
        val iFirst = header.indexOf("نام")
        val iLast = header.indexOf("نام خانوادگی")
        val iClass = header.indexOf("کلاس")
        val iStatus = header.indexOf("وضعیت")
        require(iFirst >= 0 && iLast >= 0) { "ستون‌های «نام» و «نام خانوادگی» پیدا نشدند" }

        val date = dateRe.find(text)?.groupValues?.get(1)?.let { toLatinDigits(it) }
            ?: fileDateRe.find(fileName ?: "")?.let { "${it.groupValues[1]}/${it.groupValues[2]}/${it.groupValues[3]}" }
            ?: ""

        val fields = HashMap<Int, String>()
        val seen = HashSet<String>()
        val list = ArrayList<Absence>()
        var skipped = 0
        for (row in rows.drop(headerIdx + 1)) {
            if (row.size <= maxOf(iFirst, iLast, iClass)) continue
            // Only absent students (ignore e.g. "late" rows if the export ever has them).
            if (iStatus >= 0) {
                val st = row.getOrNull(iStatus) ?: ""
                if (!st.contains("غایب") && !st.contains("غائب")) continue
            }
            val classNo = classRe.find(toLatinDigits(row[iClass]))?.value?.toIntOrNull()
            if (classNo == null || classNo / 100 !in 1..3 || classNo % 100 !in 1..8) {
                skipped++; continue
            }
            fieldRe.find(row[iClass])?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { fields.putIfAbsent(classNo, it) }
            val a = Absence(row[iFirst], row[iLast], classNo)
            // A student absent in several periods/subjects is listed once per class.
            if (seen.add("$classNo|${a.fullName}")) list.add(a)
        }
        return Report(date, list, skipped, fields)
    }
}
