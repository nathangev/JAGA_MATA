package com.jagamata.app.report

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.jagamata.app.R
import com.jagamata.app.data.entity.DailyStats
import java.io.File
import java.io.FileOutputStream

/**
 * Laporan mingguan (PRD US-12, DEV-23): merangkum 7 hari -> PNG 1080x1920
 * untuk dibagikan lewat share sheet (ACTION_SEND / WhatsApp).
 *
 * [summarize] murni (diuji unit test); [renderPng] bergantung Android.
 *
 * M13: isi laporan tidak boleh mengklaim status klinis / validasi medis —
 * semua teks statis diekspor sebagai konstanta/fungsi murni agar diuji unit test.
 * M12: file laporan di `cacheDir/reports` harus ikut terhapus saat
 * "Hapus Semua Data" — lihat [clearReportCache].
 */
object ReportGenerator {
    data class ReportSummary(
        val periodLabel: String,
        val totalCloseViolations: Int,
        val totalDarkMinutes: Int,
        val totalPostureViolations: Int,
        val totalCycles: Int,
        val perDay: List<DailyStats>,
    ) {
        val isEmpty: Boolean get() = totalCycles == 0 && perDay.isEmpty()
    }

    /** Merangkum data harian (urut naik) menjadi ringkasan laporan. */
    fun summarize(
        perDay: List<DailyStats>,
        periodLabel: String = "",
    ): ReportSummary {
        val sorted = perDay.sortedBy { it.dayEpoch }
        return ReportSummary(
            periodLabel = periodLabel,
            totalCloseViolations = sorted.sumOf { it.closeViolations },
            totalDarkMinutes = sorted.sumOf { it.darkMinutes },
            totalPostureViolations = sorted.sumOf { it.postureViolations },
            totalCycles = sorted.sumOf { it.totalCycles },
            perDay = sorted,
        )
    }

    /** Teks ringkasan (dipakai body share + unit test). */
    fun summaryText(summary: ReportSummary): String =
        buildString {
            appendLine("Laporan Mingguan JagaMata")
            if (summary.periodLabel.isNotEmpty()) appendLine("Periode: ${summary.periodLabel}")
            appendLine("Pelanggaran jarak: ${summary.totalCloseViolations} kali")
            appendLine("Menit gelap: ${summary.totalDarkMinutes} menit")
            appendLine("Pelanggaran postur: ${summary.totalPostureViolations} kali")
            appendLine("Total siklus pemantauan: ${summary.totalCycles}")
            appendLine()
            appendLine(DISCLAIMER)
        }

    /**
     * Disclaimer wajib di setiap laporan (M13): menegaskan laporan ini informatif,
     * bukan alat diagnosis atau pencegah miopia.
     */
    const val DISCLAIMER =
        "Bukan alat diagnosis/pencegah miopia — pengingat kebiasaan layar sehat. " +
            "Data pengukuran informatif, bukan medis."

    /**
     * Disclaimer dipecah jadi baris agar muat di lebar PNG tanpa clipping.
     * Invariant (diuji unit test): [joinToString] " " harus sama dengan [DISCLAIMER].
     */
    fun disclaimerLines(): List<String> =
        listOf(
            "Bukan alat diagnosis/pencegah miopia —",
            "pengingat kebiasaan layar sehat.",
            "Data pengukuran informatif, bukan medis.",
        )

    /** Nama folder di `cacheDir` tempat PDF/PNG laporan ditulis (M12). */
    const val REPORT_DIR_NAME = "reports"

    /**
     * Path folder laporan — fungsi murni (diuji unit test tanpa Context).
     * `clearReportCache` memakai ini lalu menghapus rekursif.
     */
    fun reportCacheDir(cacheDir: File): File = File(cacheDir, REPORT_DIR_NAME)

    /**
     * Hapus seluruh folder laporan di cache (M12). Murni terhadap [cacheRoot]
     * agar bisa diuji unit test; versi Context ada di [clearReportCache].
     *
     * @return true bila folder sudah tidak ada setelah dipanggil.
     */
    fun deleteReportCache(cacheRoot: File): Boolean {
        val dir = reportCacheDir(cacheRoot)
        return !dir.exists() || dir.deleteRecursively()
    }

    /**
     * Hapus berkas laporan anak (PDF/PNG berisi nama, usia, statistik) dari cache.
     * Dipanggil pada urutan "Hapus Semua Data" agar tidak ada file tertinggal.
     */
    fun clearReportCache(context: Context) {
        deleteReportCache(context.cacheDir)
    }

    /**
     * Format angka ambang untuk tampilan laporan (M13): nilai bulat tanpa desimal,
     * nilai desimal dipertahankan. Contoh: 30f -> "30", 30.5f -> "30.5".
     */
    fun formatThreshold(value: Float): String = if (value % 1f == 0f) value.toInt().toString() else value.toString()

    /**
     * Baris ambang pada PDF — diformat dari nilai AKTIF yang diteruskan caller
     * (bukan hardcoded). Tipe Thresholds milik wave lain belum tersedia, jadi
     * renderPdf menerima param Float biasa; default mengikuti SettingsRepository
     * (DEFAULT_CLOSE_CM = 30f, DEFAULT_LUX = 150f).
     */
    fun thresholdLine(
        closeThresholdCm: Float,
        luxThreshold: Float,
    ): String = "Jarak >= ${formatThreshold(closeThresholdCm)} cm | Cahaya >= ${formatThreshold(luxThreshold)} lux"

    const val PNG_WIDTH = 1080
    const val PNG_HEIGHT = 1920

    /** Render PNG 1080x1920: ringkasan + grafik batang sederhana. */
    fun renderPng(summary: ReportSummary): Bitmap {
        val bitmap = Bitmap.createBitmap(PNG_WIDTH, PNG_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor("#F2F7FF"))

        val inkPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#12263A")
                textSize = 56f
                isFakeBoldText = true
            }
        val bodyPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#12263A")
                textSize = 42f
            }

        var y = 160f
        canvas.drawText("Laporan Mingguan JagaMata", 60f, y, inkPaint)
        y += 120f
        for (line in summaryText(summary).lines().drop(1)) {
            if (line.isBlank() || line == DISCLAIMER) continue
            canvas.drawText(line, 60f, y, bodyPaint)
            y += 80f
        }

        y += 120f
        canvas.drawText("Grafik 7 hari", 60f, y, inkPaint)
        y += 120f

        val maxClose = (summary.perDay.maxOfOrNull { it.closeViolations } ?: 1).coerceAtLeast(1)
        val maxPosture = (summary.perDay.maxOfOrNull { it.postureViolations } ?: 1).coerceAtLeast(1)
        val barWidth = (PNG_WIDTH - 160f) / 7f
        summary.perDay.take(7).forEachIndexed { index, day ->
            val left = 80f + index * barWidth
            val closeHeight = 600f * day.closeViolations / maxClose
            val postureHeight = 600f * day.postureViolations / maxPosture

            val closePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF7B6B") }
            val posturePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFD166") }

            canvas.drawRect(left, y + 600f - closeHeight, left + barWidth * 0.4f, y + 600f, closePaint)
            canvas.drawRect(
                left + barWidth * 0.45f,
                y + 600f - postureHeight,
                left + barWidth * 0.85f,
                y + 600f,
                posturePaint,
            )
        }

        // Disclaimer wajib (M13): laporan informatif, bukan alat medis.
        val disclaimerPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#64748B")
                textSize = 30f
                textAlign = Paint.Align.CENTER
            }
        var dy = PNG_HEIGHT - 140f
        for (line in disclaimerLines()) {
            canvas.drawText(line, PNG_WIDTH / 2f, dy, disclaimerPaint)
            dy += 40f
        }
        return bitmap
    }

    /**
     * Render dokumen PDF format standar A4 (595 x 842 pt) sebagai arsip ortu /
     * bahan diskusi dengan tenaga kesehatan (bukan dokumen medis).
     * Menggunakan native Android android.graphics.pdf.PdfDocument tanpa pustaka pihak ketiga.
     *
     * M13: [closeThresholdCm] & [luxThreshold] adalah nilai AKTIF dari
     * SettingsRepository yang diteruskan caller (WeeklyReportScreen) — jangan
     * hardcode ambang di sini. Tipe Thresholds milik wave lain belum tersedia.
     */
    fun renderPdf(
        context: Context,
        summary: ReportSummary,
        childName: String = "Sahabat",
        childAge: Int = 8,
        closeThresholdCm: Float = 30f,
        luxThreshold: Float = 150f,
    ): File {
        val dir = reportCacheDir(context.cacheDir).apply { mkdirs() }
        val pdfFile = File(dir, "Laporan_JagaMata_Mingguan.pdf")

        val document = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas

        // Background
        canvas.drawColor(Color.WHITE)

        val headerPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#4A86E8")
                style = Paint.Style.FILL
            }
        // Header banner
        canvas.drawRect(0f, 0f, 595f, 90f, headerPaint)

        val titlePaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 20f
                isFakeBoldText = true
            }
        canvas.drawText(context.getString(R.string.hc_pdf_title), 30f, 45f, titlePaint)

        val subtitlePaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E1EFFF")
                textSize = 11f
            }
        canvas.drawText(context.getString(R.string.hc_pdf_subtitle), 30f, 68f, subtitlePaint)

        // Info Anak Card
        val cardPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F2F7FF")
                style = Paint.Style.FILL
            }
        val cardBorder =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#D6E6FF")
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
            }
        canvas.drawRoundRect(30f, 110f, 565f, 185f, 8f, 8f, cardPaint)
        canvas.drawRoundRect(30f, 110f, 565f, 185f, 8f, 8f, cardBorder)

        val textBold =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#12263A")
                textSize = 12f
                isFakeBoldText = true
            }
        val textBody =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#12263A")
                textSize = 11f
            }

        canvas.drawText(context.getString(R.string.hc_pdf_child_name_label), 45f, 135f, textBold)
        canvas.drawText(context.getString(R.string.hc_pdf_child_name_value, childName, childAge), 130f, 135f, textBody)

        canvas.drawText(context.getString(R.string.hc_pdf_period_label), 45f, 155f, textBold)
        val periodText = summary.periodLabel.ifEmpty { context.getString(R.string.hc_report_period_last_7_days) }
        canvas.drawText(periodText, 130f, 155f, textBody)

        canvas.drawText(context.getString(R.string.hc_pdf_method_label), 320f, 135f, textBold)
        canvas.drawText(context.getString(R.string.hc_pdf_method_value), 400f, 135f, textBody)

        canvas.drawText(context.getString(R.string.hc_pdf_threshold_label), 320f, 155f, textBold)
        canvas.drawText(thresholdLine(closeThresholdCm, luxThreshold), 400f, 155f, textBody)

        // Ringkasan Metrik
        var y = 220f
        canvas.drawText(context.getString(R.string.hc_pdf_summary_heading), 30f, y, textBold)
        y += 15f
        val dividerPaint =
            Paint().apply {
                color = Color.parseColor("#4A86E8")
                strokeWidth = 2f
            }
        canvas.drawLine(30f, y, 565f, y, dividerPaint)
        y += 25f

        // 4 Kotak Metrik (KPI) — M13: label harus sesuai isi; "Pelanggaran Postur"
        // menampilkan JUMLAH pelanggaran (bukan "Kepatuhan" yang maknanya terbalik).
        val kpiWidth = 125f
        val kpis =
            listOf(
                Triple(context.getString(R.string.hc_pdf_kpi_total_cycles), "${summary.totalCycles}", "#4A86E8"),
                Triple(
                    context.getString(R.string.hc_pdf_kpi_close),
                    context.getString(R.string.weekly_times_value, summary.totalCloseViolations),
                    if (summary.totalCloseViolations > 10) "#FF7B6B" else "#50C878",
                ),
                Triple(
                    context.getString(R.string.hc_pdf_kpi_dark),
                    context.getString(R.string.weekly_minutes_value, summary.totalDarkMinutes),
                    if (summary.totalDarkMinutes > 30) "#FFD166" else "#50C878",
                ),
                Triple(
                    context.getString(R.string.hc_pdf_kpi_posture),
                    context.getString(R.string.weekly_times_value, summary.totalPostureViolations),
                    "#4A86E8",
                ),
            )
        for (i in kpis.indices) {
            val kpiLeft = 30f + i * (kpiWidth + 8f)
            val (kpiTitle, kpiVal, kpiColor) = kpis[i]
            val bg =
                Paint().apply {
                    color = Color.parseColor("#F8FAFC")
                    style = Paint.Style.FILL
                }
            val border =
                Paint().apply {
                    color = Color.parseColor(kpiColor)
                    style = Paint.Style.STROKE
                    strokeWidth = 1f
                }
            canvas.drawRoundRect(kpiLeft, y, kpiLeft + kpiWidth, y + 55f, 6f, 6f, bg)
            canvas.drawRoundRect(kpiLeft, y, kpiLeft + kpiWidth, y + 55f, 6f, 6f, border)

            val valPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor(kpiColor)
                    textSize = 16f
                    isFakeBoldText = true
                    textAlign = Paint.Align.CENTER
                }
            val lblPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#64748B")
                    textSize = 9f
                    textAlign = Paint.Align.CENTER
                }
            canvas.drawText(kpiVal, kpiLeft + kpiWidth / 2f, y + 26f, valPaint)
            canvas.drawText(kpiTitle, kpiLeft + kpiWidth / 2f, y + 44f, lblPaint)
        }

        y += 85f
        canvas.drawText(context.getString(R.string.hc_pdf_daily_heading), 30f, y, textBold)
        y += 15f
        canvas.drawLine(30f, y, 565f, y, dividerPaint)
        y += 20f

        // Header Tabel
        val thPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#F1F5F9")
                style = Paint.Style.FILL
            }
        canvas.drawRect(30f, y, 565f, y + 22f, thPaint)
        val thText =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#334155")
                textSize = 10f
                isFakeBoldText = true
            }
        canvas.drawText(context.getString(R.string.hc_pdf_th_day), 40f, y + 15f, thText)
        canvas.drawText(context.getString(R.string.hc_pdf_th_sessions), 170f, y + 15f, thText)
        canvas.drawText(context.getString(R.string.hc_pdf_th_close, formatThreshold(closeThresholdCm)), 270f, y + 15f, thText)
        canvas.drawText(context.getString(R.string.hc_pdf_th_dark), 380f, y + 15f, thText)
        canvas.drawText(context.getString(R.string.hc_pdf_th_status), 480f, y + 15f, thText)

        y += 25f
        val days = summary.perDay.take(7)
        val dayNames = context.resources.getStringArray(R.array.hc_pdf_day_names).toList()
        for (idx in 0 until 7) {
            val d = days.getOrNull(idx)
            val dName = dayNames.getOrElse(idx) { context.getString(R.string.hc_pdf_day_fallback, idx + 1) }
            val rowBg = if (idx % 2 == 0) Color.WHITE else Color.parseColor("#F8FAFC")
            canvas.drawRect(30f, y, 565f, y + 20f, Paint().apply { color = rowBg })

            val rowText =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1E293B")
                    textSize = 10f
                }
            canvas.drawText(dName, 40f, y + 14f, rowText)
            canvas.drawText(context.getString(R.string.hc_pdf_cycles_value, d?.totalCycles ?: 0), 170f, y + 14f, rowText)
            canvas.drawText(context.getString(R.string.hc_pdf_times_value, d?.closeViolations ?: 0), 270f, y + 14f, rowText)
            canvas.drawText(context.getString(R.string.hc_minutes_int, d?.darkMinutes ?: 0), 380f, y + 14f, rowText)

            val needsAttention = (d?.closeViolations ?: 0) > 5
            val status = context.getString(if (needsAttention) R.string.hc_pdf_status_attention else R.string.zone_safe)
            val statusColor = if (needsAttention) "#FF7B6B" else "#50C878"
            val statusPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor(statusColor)
                    textSize = 10f
                    isFakeBoldText = true
                }
            canvas.drawText(status, 480f, y + 14f, statusPaint)
            y += 20f
        }

        // Tips kebiasaan layar sehat — M13: tanpa klaim klinis, tanpa "p < 0.001",
        // tanpa tanda tangan dokter (laporan bukan dokumen medis).
        y += 30f
        canvas.drawText(context.getString(R.string.hc_pdf_tips_heading), 30f, y, textBold)
        y += 15f
        canvas.drawLine(30f, y, 565f, y, dividerPaint)
        y += 20f

        val recoBox =
            Paint().apply {
                color = Color.parseColor("#FFFBEB")
                style = Paint.Style.FILL
            }
        val recoBorder =
            Paint().apply {
                color = Color.parseColor("#FDE68A")
                style = Paint.Style.STROKE
                strokeWidth = 1f
            }
        canvas.drawRoundRect(30f, y, 565f, y + 115f, 6f, 6f, recoBox)
        canvas.drawRoundRect(30f, y, 565f, y + 115f, 6f, 6f, recoBorder)

        val recoText =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#92400E")
                textSize = 9.5f
            }
        var ry = y + 18f
        val recoLines =
            listOf(
                context.getString(R.string.hc_pdf_tip_1),
                context.getString(R.string.hc_pdf_tip_2a),
                context.getString(R.string.hc_pdf_tip_2b),
                context.getString(R.string.hc_pdf_tip_3a, formatThreshold(luxThreshold)),
                context.getString(R.string.hc_pdf_tip_3b),
                context.getString(R.string.hc_pdf_tip_4),
            )
        for (line in recoLines) {
            canvas.drawText(line, 42f, ry, recoText)
            ry += 16f
        }

        // Tanda tangan ortu saja — laporan bukan dokumen medis, tidak ada
        // kolom "Dokter Spesialis Mata / Pemeriksa" (M13).
        y += 135f
        canvas.drawText(context.getString(R.string.hc_pdf_parent_signature), 60f, y, textBody)
        y += 45f
        canvas.drawLine(
            60f,
            y,
            240f,
            y,
            Paint().apply {
                color = Color.parseColor("#94A3B8")
                strokeWidth = 1f
            },
        )
        y += 14f
        canvas.drawText(
            "(..........................................)",
            60f,
            y,
            Paint().apply {
                color = Color.parseColor("#94A3B8")
                textSize = 9f
            },
        )

        // Footer — M13: disclaimer medis wajib tampil di setiap halaman laporan.
        val footerPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#64748B")
                textSize = 8.5f
                textAlign = Paint.Align.CENTER
            }
        var fy = 792f
        for (line in disclaimerLines()) {
            canvas.drawText(line, 595f / 2f, fy, footerPaint)
            fy += 13f
        }
        canvas.drawText(
            context.getString(R.string.hc_pdf_footer),
            595f / 2f,
            fy + 2f,
            footerPaint,
        )

        document.finishPage(page)
        FileOutputStream(pdfFile).use { out ->
            document.writeTo(out)
        }
        document.close()
        return pdfFile
    }
}
