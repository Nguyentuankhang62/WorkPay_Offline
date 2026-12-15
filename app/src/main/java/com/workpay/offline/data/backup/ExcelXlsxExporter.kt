package com.workpay.offline.data.backup

import com.workpay.offline.domain.logic.PayrollCalculator
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.MonthlyAdjustment
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate
import com.workpay.offline.ui.common.Formatters
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max

/**
 * Bộ xuất bảng công và tính lương dạng file Excel (.xlsx) chuẩn OpenXML 1 Sheet duy nhất,
 * viết thuần Kotlin trên JDK ZipOutputStream (0 thư viện ngoài, giữ APK nhẹ dưới 10MB).
 */
object ExcelXlsxExporter {

    private val dateDisplayFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    private const val STYLE_DEFAULT = 0
    private const val STYLE_TITLE = 1
    private const val STYLE_SUBTITLE = 2
    private const val STYLE_SECTION = 3
    private const val STYLE_HEADER = 4
    private const val STYLE_TEXT_LEFT = 5
    private const val STYLE_TEXT_CENTER = 6
    private const val STYLE_CURRENCY = 7
    private const val STYLE_HOURS = 8
    private const val STYLE_MULTIPLIER = 9
    private const val STYLE_INT_CENTER = 10
    private const val STYLE_TEXT_LEFT_ZEBRA = 11
    private const val STYLE_TEXT_CENTER_ZEBRA = 12
    private const val STYLE_CURRENCY_ZEBRA = 13
    private const val STYLE_HOURS_ZEBRA = 14
    private const val STYLE_MULTIPLIER_ZEBRA = 15
    private const val STYLE_INT_CENTER_ZEBRA = 16
    private const val STYLE_TOTAL_LABEL = 17
    private const val STYLE_TOTAL_INT = 18
    private const val STYLE_TOTAL_HOURS = 19
    private const val STYLE_TOTAL_CURRENCY = 20
    private const val STYLE_GRAND_TOTAL_CURRENCY = 21

    fun generateMonthlyWorkbookBytes(
        yearMonth: String,
        jobs: List<Job>,
        shifts: List<Shift>,
        adjustments: List<MonthlyAdjustment>,
        shiftTemplates: List<ShiftTemplate> = emptyList(),
        exportedDate: LocalDate = LocalDate.now()
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            writeZipEntry(zos, "[Content_Types].xml", buildContentTypesXml())
            writeZipEntry(zos, "_rels/.rels", buildRootRelsXml())
            writeZipEntry(zos, "xl/workbook.xml", buildWorkbookXml())
            writeZipEntry(zos, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml())
            writeZipEntry(zos, "xl/styles.xml", buildStylesXml())
            writeZipEntry(
                zos,
                "xl/worksheets/sheet1.xml",
                buildSheetXml(yearMonth, jobs, shifts, adjustments, shiftTemplates, exportedDate)
            )
        }
        return baos.toByteArray()
    }

    private fun writeZipEntry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun buildSheetXml(
        yearMonth: String,
        jobs: List<Job>,
        shifts: List<Shift>,
        adjustments: List<MonthlyAdjustment>,
        shiftTemplates: List<ShiftTemplate>,
        exportedDate: LocalDate
    ): String {
        val ym = runCatching { YearMonth.parse(yearMonth) }.getOrNull() ?: YearMonth.now()
        val monthTitle = "%02d/%04d".format(ym.monthValue, ym.year)
        val cyclePeriod = "01/%02d/%04d - %02d/%02d/%04d".format(
            ym.monthValue, ym.year,
            ym.lengthOfMonth(), ym.monthValue, ym.year
        )

        val paidJobsById = jobs.filter { it.isPaid }.associateBy { it.id }
        val monthPrefix = "$yearMonth-"
        val completedPaidShifts = shifts
            .filter {
                it.status == ShiftStatus.COMPLETED &&
                    it.date.startsWith(monthPrefix) &&
                    it.jobId in paidJobsById
            }
            .sortedWith(compareBy<Shift> { it.date }.thenBy { it.startMinuteOfDay })
        val monthPaidAdjustments = adjustments
            .filter { it.yearMonth == yearMonth && it.jobId in paidJobsById }

        val report = PayrollCalculator.calculateMonthlyReport(
            yearMonth = yearMonth,
            jobs = jobs,
            shifts = shifts,
            adjustments = adjustments,
            shiftTemplates = shiftTemplates
        )

        val colWidths = DoubleArray(12) { idx ->
            when (idx) {
                0 -> 6.0   // STT
                1 -> 13.0  // Ngày
                2 -> 22.0  // Công việc
                3 -> 10.0  // Giờ vào
                4 -> 10.0  // Giờ ra
                5 -> 11.0  // Số giờ
                6 -> 15.0  // Đơn giá
                7 -> 11.0  // Hệ số
                8 -> 16.0  // Lương ca & OT
                9 -> 16.0  // Thưởng / Điều chỉnh
                10 -> 17.0 // Thành tiền
                else -> 26.0 // Ghi chú
            }
        }

        val rowsXml = StringBuilder()
        val mergeRefs = mutableListOf<String>()
        var rowIndex = 1

        // Row 1: Tiêu đề trang trọng
        mergeRefs.add("A$rowIndex:L$rowIndex")
        rowsXml.appendMergedRow(
            rowIdx = rowIndex++,
            height = 30.0,
            startCol = 0,
            endCol = 11,
            valueCell = textCell(col = 0, row = rowIndex - 1, style = STYLE_TITLE, rawText = "BẢNG CHẤM CÔNG VÀ LƯƠNG THÁNG $monthTitle", sanitizeFormula = false),
            fillStyle = STYLE_TITLE
        )

        // Row 2: Phụ đề kỳ lương và ngày xuất
        mergeRefs.add("A$rowIndex:L$rowIndex")
        val subtitleText = "Kỳ lương: $cyclePeriod • Ngày xuất: ${exportedDate.format(dateDisplayFormatter)} • Danh mục tính lương: ${report.jobSummaries.size}"
        rowsXml.appendMergedRow(
            rowIdx = rowIndex++,
            height = 20.0,
            startCol = 0,
            endCol = 11,
            valueCell = textCell(col = 0, row = rowIndex - 1, style = STYLE_SUBTITLE, rawText = subtitleText, sanitizeFormula = false),
            fillStyle = STYLE_SUBTITLE
        )

        // Row 3: Dòng trống phân tách
        rowsXml.append("<row r=\"${rowIndex++}\" ht=\"10\" customHeight=\"1\"/>\n")

        // KHỐI I: TỔNG HỢP THU NHẬP THEO CÔNG VIỆC
        mergeRefs.add("A$rowIndex:L$rowIndex")
        rowsXml.appendMergedRow(
            rowIdx = rowIndex++,
            height = 24.0,
            startCol = 0,
            endCol = 11,
            valueCell = textCell(col = 0, row = rowIndex - 1, style = STYLE_SECTION, rawText = "I. TỔNG HỢP THU NHẬP THEO CÔNG VIỆC", sanitizeFormula = false),
            fillStyle = STYLE_SECTION
        )

        val sumHeaderRow = rowIndex++
        mergeRefs.add("B$sumHeaderRow:C$sumHeaderRow")
        mergeRefs.add("K$sumHeaderRow:L$sumHeaderRow")
        rowsXml.append("<row r=\"$sumHeaderRow\" ht=\"28\" customHeight=\"1\">")
        rowsXml.append(textCell(0, sumHeaderRow, STYLE_HEADER, "STT", false))
        rowsXml.append(textCell(1, sumHeaderRow, STYLE_HEADER, "Công việc", false))
        rowsXml.append(blankCell(2, sumHeaderRow, STYLE_HEADER))
        rowsXml.append(textCell(3, sumHeaderRow, STYLE_HEADER, "Số ca", false))
        rowsXml.append(textCell(4, sumHeaderRow, STYLE_HEADER, "Tổng giờ", false))
        rowsXml.append(textCell(5, sumHeaderRow, STYLE_HEADER, "Đơn giá/h\n(VNĐ)", false))
        rowsXml.append(textCell(6, sumHeaderRow, STYLE_HEADER, "Lương ca và OT\n(VNĐ)", false))
        rowsXml.append(textCell(7, sumHeaderRow, STYLE_HEADER, "Phụ cấp / Tip\n(VNĐ)", false))
        rowsXml.append(textCell(8, sumHeaderRow, STYLE_HEADER, "Thưởng / Trừ tháng\n(VNĐ)", false))
        rowsXml.append(textCell(9, sumHeaderRow, STYLE_HEADER, "Thực nhận\n(VNĐ)", false))
        rowsXml.append(textCell(10, sumHeaderRow, STYLE_HEADER, "Thống kê ca mẫu", false))
        rowsXml.append(blankCell(11, sumHeaderRow, STYLE_HEADER))
        rowsXml.append("</row>\n")

        val sumStartRow = rowIndex
        if (report.jobSummaries.isEmpty()) {
            mergeRefs.add("A$rowIndex:L$rowIndex")
            rowsXml.appendMergedRow(
                rowIdx = rowIndex++,
                height = 20.0,
                startCol = 0,
                endCol = 11,
                valueCell = textCell(0, rowIndex - 1, STYLE_TEXT_CENTER, "Chưa có công việc tính lương hoạt động trong tháng này", false),
                fillStyle = STYLE_TEXT_CENTER
            )
        } else {
            report.jobSummaries.forEachIndexed { idx, summary ->
                val r = rowIndex++
                val isZebra = idx % 2 == 1
                val sText = if (isZebra) STYLE_TEXT_LEFT_ZEBRA else STYLE_TEXT_LEFT
                val sInt = if (isZebra) STYLE_INT_CENTER_ZEBRA else STYLE_INT_CENTER
                val sHours = if (isZebra) STYLE_HOURS_ZEBRA else STYLE_HOURS
                val sCur = if (isZebra) STYLE_CURRENCY_ZEBRA else STYLE_CURRENCY

                val breakdownNote = buildTemplateSummaryText(summary.templateCountsByName, summary.customShiftCount)
                colWidths[2] = max(colWidths[2], (summary.job.name.length + 3).coerceAtMost(34).toDouble())
                colWidths[11] = max(colWidths[11], (breakdownNote.length * 0.55).coerceAtMost(32.0))

                mergeRefs.add("B$r:C$r")
                mergeRefs.add("K$r:L$r")
                rowsXml.append("<row r=\"$r\" ht=\"22\" customHeight=\"1\">")
                rowsXml.append(numberCell(0, r, sInt, (idx + 1).toString()))
                rowsXml.append(textCell(1, r, sText, summary.job.name, true))
                rowsXml.append(blankCell(2, r, sText))
                rowsXml.append(numberCell(3, r, sInt, summary.completedShiftCount.toString()))
                rowsXml.append(numberCell(4, r, sHours, formatDecimalHours(summary.totalMinutes)))
                rowsXml.append(numberCell(5, r, sCur, summary.job.hourlyRate.toString()))
                rowsXml.append(numberCell(6, r, sCur, summary.baseAndOtPay.toString()))
                rowsXml.append(numberCell(7, r, sCur, summary.totalShiftBonus.toString()))
                rowsXml.append(numberCell(8, r, sCur, summary.totalAdjustments.toString()))
                rowsXml.append(formulaCell(9, r, sCur, "G$r+H$r+I$r", summary.netPay.toString()))
                rowsXml.append(textCell(10, r, sText, breakdownNote, true))
                rowsXml.append(blankCell(11, r, sText))
                rowsXml.append("</row>\n")
            }
        }
        val sumEndRow = rowIndex - 1

        // Dòng TỔNG CỘNG Khối I
        val sumTotalRow = rowIndex++
        mergeRefs.add("A$sumTotalRow:C$sumTotalRow")
        mergeRefs.add("K$sumTotalRow:L$sumTotalRow")
        rowsXml.append("<row r=\"$sumTotalRow\" ht=\"24\" customHeight=\"1\">")
        rowsXml.append(textCell(0, sumTotalRow, STYLE_TOTAL_LABEL, "TỔNG CỘNG BẢNG TỔNG HỢP", false))
        rowsXml.append(blankCell(1, sumTotalRow, STYLE_TOTAL_LABEL))
        rowsXml.append(blankCell(2, sumTotalRow, STYLE_TOTAL_LABEL))
        if (report.jobSummaries.isNotEmpty()) {
            val totalBaseOt = report.jobSummaries.sumOf { it.baseAndOtPay }
            val totalShiftBonus = report.jobSummaries.sumOf { it.totalShiftBonus }
            val totalAdj = report.jobSummaries.sumOf { it.totalAdjustments }
            rowsXml.append(formulaCell(3, sumTotalRow, STYLE_TOTAL_INT, "SUM(D$sumStartRow:D$sumEndRow)", report.totalCompletedShifts.toString()))
            rowsXml.append(formulaCell(4, sumTotalRow, STYLE_TOTAL_HOURS, "SUM(E$sumStartRow:E$sumEndRow)", formatDecimalHours(report.totalMinutes)))
            rowsXml.append(blankCell(5, sumTotalRow, STYLE_TOTAL_LABEL))
            rowsXml.append(formulaCell(6, sumTotalRow, STYLE_TOTAL_CURRENCY, "SUM(G$sumStartRow:G$sumEndRow)", totalBaseOt.toString()))
            rowsXml.append(formulaCell(7, sumTotalRow, STYLE_TOTAL_CURRENCY, "SUM(H$sumStartRow:H$sumEndRow)", totalShiftBonus.toString()))
            rowsXml.append(formulaCell(8, sumTotalRow, STYLE_TOTAL_CURRENCY, "SUM(I$sumStartRow:I$sumEndRow)", totalAdj.toString()))
            rowsXml.append(formulaCell(9, sumTotalRow, STYLE_GRAND_TOTAL_CURRENCY, "SUM(J$sumStartRow:J$sumEndRow)", report.totalGrossIncome.toString()))
        } else {
            rowsXml.append(numberCell(3, sumTotalRow, STYLE_TOTAL_INT, "0"))
            rowsXml.append(numberCell(4, sumTotalRow, STYLE_TOTAL_HOURS, "0.00"))
            rowsXml.append(blankCell(5, sumTotalRow, STYLE_TOTAL_LABEL))
            rowsXml.append(numberCell(6, sumTotalRow, STYLE_TOTAL_CURRENCY, "0"))
            rowsXml.append(numberCell(7, sumTotalRow, STYLE_TOTAL_CURRENCY, "0"))
            rowsXml.append(numberCell(8, sumTotalRow, STYLE_TOTAL_CURRENCY, "0"))
            rowsXml.append(numberCell(9, sumTotalRow, STYLE_GRAND_TOTAL_CURRENCY, "0"))
        }
        rowsXml.append(blankCell(10, sumTotalRow, STYLE_TOTAL_LABEL))
        rowsXml.append(blankCell(11, sumTotalRow, STYLE_TOTAL_LABEL))
        rowsXml.append("</row>\n")

        // Dòng trống giữa Khối I và Khối II
        rowsXml.append("<row r=\"${rowIndex++}\" ht=\"12\" customHeight=\"1\"/>\n")

        // KHỐI II: CHI TIẾT CA LÀM VÀ KHOẢN ĐIỀU CHỈNH
        mergeRefs.add("A$rowIndex:L$rowIndex")
        rowsXml.appendMergedRow(
            rowIdx = rowIndex++,
            height = 24.0,
            startCol = 0,
            endCol = 11,
            valueCell = textCell(0, rowIndex - 1, STYLE_SECTION, "II. CHI TIẾT CA LÀM VÀ KHOẢN ĐIỀU CHỈNH", false),
            fillStyle = STYLE_SECTION
        )

        val detHeaderRow = rowIndex++
        rowsXml.append("<row r=\"$detHeaderRow\" ht=\"28\" customHeight=\"1\">")
        listOf(
            "STT", "Ngày", "Công việc", "Giờ vào", "Giờ ra", "Số giờ",
            "Đơn giá\n(VNĐ/h)", "Hệ số", "Lương ca và OT\n(VNĐ)",
            "Thưởng / Điều chỉnh\n(VNĐ)", "Thành tiền\n(VNĐ)", "Ghi chú / Nội dung"
        ).forEachIndexed { c, label ->
            rowsXml.append(textCell(c, detHeaderRow, STYLE_HEADER, label, false))
        }
        rowsXml.append("</row>\n")

        val detStartRow = rowIndex
        var detailCounter = 0
        var totalDetailBaseOt = 0L
        var totalDetailAdjustments = 0L

        completedPaidShifts.forEach { shift ->
            detailCounter++
            val r = rowIndex++
            val isZebra = detailCounter % 2 == 0
            val sCenter = if (isZebra) STYLE_TEXT_CENTER_ZEBRA else STYLE_TEXT_CENTER
            val sLeft = if (isZebra) STYLE_TEXT_LEFT_ZEBRA else STYLE_TEXT_LEFT
            val sInt = if (isZebra) STYLE_INT_CENTER_ZEBRA else STYLE_INT_CENTER
            val sHours = if (isZebra) STYLE_HOURS_ZEBRA else STYLE_HOURS
            val sMult = if (isZebra) STYLE_MULTIPLIER_ZEBRA else STYLE_MULTIPLIER
            val sCur = if (isZebra) STYLE_CURRENCY_ZEBRA else STYLE_CURRENCY

            val jobName = paidJobsById[shift.jobId]?.name ?: ""
            val dateFormatted = formatIsoDateDisplay(shift.date)
            val baseOt = PayrollCalculator.calculateBaseAndOtPay(
                startMinuteOfDay = shift.startMinuteOfDay,
                endMinuteOfDay = shift.endMinuteOfDay,
                hourlyRateSnapshot = shift.hourlyRateSnapshot,
                multiplier = shift.multiplier
            )
            val lineTotal = baseOt + shift.bonusAmount
            totalDetailBaseOt += baseOt
            totalDetailAdjustments += shift.bonusAmount

            colWidths[2] = max(colWidths[2], (jobName.length + 3).coerceAtMost(34).toDouble())
            colWidths[11] = max(colWidths[11], (shift.note.length + 3).coerceAtMost(40).toDouble())

            rowsXml.append("<row r=\"$r\" ht=\"21\" customHeight=\"1\">")
            rowsXml.append(numberCell(0, r, sInt, detailCounter.toString()))
            rowsXml.append(textCell(1, r, sCenter, dateFormatted, false))
            rowsXml.append(textCell(2, r, sLeft, jobName, true))
            rowsXml.append(textCell(3, r, sCenter, Formatters.formatMinuteOfDay(shift.startMinuteOfDay), false))
            rowsXml.append(textCell(4, r, sCenter, Formatters.formatMinuteOfDay(shift.endMinuteOfDay), false))
            rowsXml.append(numberCell(5, r, sHours, formatDecimalHours(shift.durationMinutes)))
            rowsXml.append(numberCell(6, r, sCur, shift.hourlyRateSnapshot.toString()))
            rowsXml.append(numberCell(7, r, sMult, String.format(Locale.US, "%.1f", shift.multiplier)))
            rowsXml.append(numberCell(8, r, sCur, baseOt.toString()))
            rowsXml.append(numberCell(9, r, sCur, shift.bonusAmount.toString()))
            rowsXml.append(formulaCell(10, r, sCur, "I$r+J$r", lineTotal.toString()))
            rowsXml.append(textCell(11, r, sLeft, shift.note, true))
            rowsXml.append("</row>\n")
        }

        monthPaidAdjustments.forEach { adj ->
            detailCounter++
            val r = rowIndex++
            val isZebra = detailCounter % 2 == 0
            val sCenter = if (isZebra) STYLE_TEXT_CENTER_ZEBRA else STYLE_TEXT_CENTER
            val sLeft = if (isZebra) STYLE_TEXT_LEFT_ZEBRA else STYLE_TEXT_LEFT
            val sInt = if (isZebra) STYLE_INT_CENTER_ZEBRA else STYLE_INT_CENTER
            val sHours = if (isZebra) STYLE_HOURS_ZEBRA else STYLE_HOURS
            val sMult = if (isZebra) STYLE_MULTIPLIER_ZEBRA else STYLE_MULTIPLIER
            val sCur = if (isZebra) STYLE_CURRENCY_ZEBRA else STYLE_CURRENCY

            val jobName = paidJobsById[adj.jobId]?.name ?: ""
            totalDetailAdjustments += adj.amount
            colWidths[11] = max(colWidths[11], (adj.title.length + 3).coerceAtMost(40).toDouble())

            rowsXml.append("<row r=\"$r\" ht=\"21\" customHeight=\"1\">")
            rowsXml.append(numberCell(0, r, sInt, detailCounter.toString()))
            rowsXml.append(textCell(1, r, sCenter, "Tháng $monthTitle", false))
            rowsXml.append(textCell(2, r, sLeft, jobName, true))
            rowsXml.append(textCell(3, r, sCenter, "-", false))
            rowsXml.append(textCell(4, r, sCenter, "-", false))
            rowsXml.append(numberCell(5, r, sHours, "0.00"))
            rowsXml.append(numberCell(6, r, sCur, "0"))
            rowsXml.append(numberCell(7, r, sMult, "1.0"))
            rowsXml.append(numberCell(8, r, sCur, "0"))
            rowsXml.append(numberCell(9, r, sCur, adj.amount.toString()))
            rowsXml.append(formulaCell(10, r, sCur, "I$r+J$r", adj.amount.toString()))
            rowsXml.append(textCell(11, r, sLeft, adj.title, true))
            rowsXml.append("</row>\n")
        }

        if (detailCounter == 0) {
            mergeRefs.add("A$rowIndex:L$rowIndex")
            rowsXml.appendMergedRow(
                rowIdx = rowIndex++,
                height = 22.0,
                startCol = 0,
                endCol = 11,
                valueCell = textCell(0, rowIndex - 1, STYLE_TEXT_CENTER, "Chưa có ca đã chốt hoặc khoản điều chỉnh nào trong tháng này", false),
                fillStyle = STYLE_TEXT_CENTER
            )
        }
        val detEndRow = rowIndex - 1

        // Dòng TỔNG THU NHẬP GỘP cuối bảng chi tiết
        val detTotalRow = rowIndex
        mergeRefs.add("A$detTotalRow:E$detTotalRow")
        rowsXml.append("<row r=\"$detTotalRow\" ht=\"25\" customHeight=\"1\">")
        rowsXml.append(textCell(0, detTotalRow, STYLE_TOTAL_LABEL, "TỔNG THU NHẬP GỘP", false))
        for (c in 1..4) rowsXml.append(blankCell(c, detTotalRow, STYLE_TOTAL_LABEL))
        if (detailCounter > 0) {
            rowsXml.append(formulaCell(5, detTotalRow, STYLE_TOTAL_HOURS, "SUM(F$detStartRow:F$detEndRow)", formatDecimalHours(report.totalMinutes)))
            rowsXml.append(blankCell(6, detTotalRow, STYLE_TOTAL_LABEL))
            rowsXml.append(blankCell(7, detTotalRow, STYLE_TOTAL_LABEL))
            rowsXml.append(formulaCell(8, detTotalRow, STYLE_TOTAL_CURRENCY, "SUM(I$detStartRow:I$detEndRow)", totalDetailBaseOt.toString()))
            rowsXml.append(formulaCell(9, detTotalRow, STYLE_TOTAL_CURRENCY, "SUM(J$detStartRow:J$detEndRow)", totalDetailAdjustments.toString()))
            rowsXml.append(formulaCell(10, detTotalRow, STYLE_GRAND_TOTAL_CURRENCY, "SUM(K$detStartRow:K$detEndRow)", report.totalGrossIncome.toString()))
        } else {
            rowsXml.append(numberCell(5, detTotalRow, STYLE_TOTAL_HOURS, "0.00"))
            rowsXml.append(blankCell(6, detTotalRow, STYLE_TOTAL_LABEL))
            rowsXml.append(blankCell(7, detTotalRow, STYLE_TOTAL_LABEL))
            rowsXml.append(numberCell(8, detTotalRow, STYLE_TOTAL_CURRENCY, "0"))
            rowsXml.append(numberCell(9, detTotalRow, STYLE_TOTAL_CURRENCY, "0"))
            rowsXml.append(numberCell(10, detTotalRow, STYLE_GRAND_TOTAL_CURRENCY, "0"))
        }
        rowsXml.append(textCell(11, detTotalRow, STYLE_TOTAL_LABEL, "${report.totalCompletedShifts} ca đã chốt", false))
        rowsXml.append("</row>\n")

        val colsXml = buildString {
            append("<cols>\n")
            colWidths.forEachIndexed { idx, w ->
                val oneBased = idx + 1
                val formattedW = String.format(Locale.US, "%.1f", w.coerceIn(6.0, 42.0))
                append("<col min=\"$oneBased\" max=\"$oneBased\" width=\"$formattedW\" customWidth=\"1\"/>\n")
            }
            append("</cols>\n")
        }

        val mergesXml = if (mergeRefs.isEmpty()) "" else buildString {
            append("<mergeCells count=\"${mergeRefs.size}\">\n")
            mergeRefs.forEach { ref -> append("<mergeCell ref=\"$ref\"/>\n") }
            append("</mergeCells>\n")
        }

        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
            append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">\n")
            append("<sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr>\n")
            append("<dimension ref=\"A1:L$detTotalRow\"/>\n")
            append("<sheetViews><sheetView tabSelected=\"1\" workbookViewId=\"0\"/></sheetViews>\n")
            append("<sheetFormatPr defaultRowHeight=\"20\"/>\n")
            append(colsXml)
            append("<sheetData>\n")
            append(rowsXml)
            append("</sheetData>\n")
            append(mergesXml)
            append("<pageMargins left=\"0.4\" right=\"0.4\" top=\"0.5\" bottom=\"0.5\" header=\"0.3\" footer=\"0.3\"/>\n")
            append("<pageSetup orientation=\"landscape\" paperSize=\"9\" fitToWidth=\"1\" fitToHeight=\"0\"/>\n")
            append("</worksheet>")
        }
    }

    private fun StringBuilder.appendMergedRow(
        rowIdx: Int,
        height: Double,
        startCol: Int,
        endCol: Int,
        valueCell: String,
        fillStyle: Int
    ) {
        append("<row r=\"$rowIdx\" ht=\"$height\" customHeight=\"1\">")
        append(valueCell)
        for (c in (startCol + 1)..endCol) {
            append(blankCell(c, rowIdx, fillStyle))
        }
        append("</row>\n")
    }

    private fun textCell(
        col: Int,
        row: Int,
        style: Int,
        rawText: String,
        sanitizeFormula: Boolean
    ): String {
        val cleaned = stripInvalidXmlControlChars(rawText)
        val safeText = if (sanitizeFormula) neutralizeFormulaPrefix(cleaned) else cleaned
        val escaped = escapeXmlText(safeText)
        val ref = "${colLetter(col)}$row"
        return "<c r=\"$ref\" s=\"$style\" t=\"inlineStr\"><is><t xml:space=\"preserve\">$escaped</t></is></c>"
    }

    private fun numberCell(col: Int, row: Int, style: Int, numericValue: String): String {
        val ref = "${colLetter(col)}$row"
        return "<c r=\"$ref\" s=\"$style\"><v>$numericValue</v></c>"
    }

    private fun formulaCell(col: Int, row: Int, style: Int, formula: String, cachedValue: String): String {
        val ref = "${colLetter(col)}$row"
        return "<c r=\"$ref\" s=\"$style\"><f>$formula</f><v>$cachedValue</v></c>"
    }

    private fun blankCell(col: Int, row: Int, style: Int): String {
        val ref = "${colLetter(col)}$row"
        return "<c r=\"$ref\" s=\"$style\"/>"
    }

    private fun colLetter(colIndex: Int): String = ('A'.code + colIndex).toChar().toString()

    private fun formatDecimalHours(minutes: Int): String {
        return String.format(Locale.US, "%.2f", minutes / 60.0)
    }

    private fun formatIsoDateDisplay(isoDate: String): String {
        return runCatching { LocalDate.parse(isoDate).format(dateDisplayFormatter) }.getOrDefault(isoDate)
    }

    private fun buildTemplateSummaryText(countsByTemplateName: Map<String, Int>, customShiftCount: Int): String {
        val parts = mutableListOf<String>()
        countsByTemplateName.forEach { (name, count) ->
            parts.add("$name: $count")
        }
        if (customShiftCount > 0) {
            parts.add("Ca khác: $customShiftCount")
        }
        return if (parts.isEmpty()) "Chưa có ca chốt" else parts.joinToString(", ")
    }

    private fun neutralizeFormulaPrefix(raw: String): String {
        return if (raw.isNotEmpty() && raw.first() in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
            "'$raw"
        } else {
            raw
        }
    }

    private fun stripInvalidXmlControlChars(input: String): String {
        return buildString(input.length) {
            for (ch in input) {
                val code = ch.code
                val validXml = code == 0x9 || code == 0xA || code == 0xD || code >= 0x20
                if (validXml) append(ch)
            }
        }
    }

    private fun escapeXmlText(input: String): String {
        return buildString(input.length) {
            for (ch in input) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    else -> append(ch)
                }
            }
        }
    }

    private fun buildContentTypesXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
            <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
            <Default Extension="xml" ContentType="application/xml"/>
            <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
            <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
            <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
        </Types>
    """.trimIndent()

    private fun buildRootRelsXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
        </Relationships>
    """.trimIndent()

    private fun buildWorkbookXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
            <sheets>
                <sheet name="BangLuong" sheetId="1" r:id="rId1"/>
            </sheets>
        </workbook>
    """.trimIndent()

    private fun buildWorkbookRelsXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
            <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
            <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
        </Relationships>
    """.trimIndent()

    private fun buildStylesXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
            <numFmts count="3">
                <numFmt numFmtId="164" formatCode="#,##0;-#,##0;&quot;-&quot;"/>
                <numFmt numFmtId="165" formatCode="0.00"/>
                <numFmt numFmtId="166" formatCode="0.0"/>
            </numFmts>
            <fonts count="6">
                <font><sz val="11"/><color rgb="FF111827"/><name val="Calibri"/></font>
                <font><b/><sz val="14"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
                <font><i/><sz val="10"/><color rgb="FF475569"/><name val="Calibri"/></font>
                <font><b/><sz val="11"/><color rgb="FF065F46"/><name val="Calibri"/></font>
                <font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
                <font><b/><sz val="11"/><color rgb="FF111827"/><name val="Calibri"/></font>
            </fonts>
            <fills count="8">
                <fill><patternFill patternType="none"/></fill>
                <fill><patternFill patternType="gray125"/></fill>
                <fill><patternFill patternType="solid"><fgColor rgb="FF0A6B4C"/></patternFill></fill>
                <fill><patternFill patternType="solid"><fgColor rgb="FFF1F5F9"/></patternFill></fill>
                <fill><patternFill patternType="solid"><fgColor rgb="FFE8F3EE"/></patternFill></fill>
                <fill><patternFill patternType="solid"><fgColor rgb="FF145A43"/></patternFill></fill>
                <fill><patternFill patternType="solid"><fgColor rgb="FFF8FAFC"/></patternFill></fill>
                <fill><patternFill patternType="solid"><fgColor rgb="FFEEF6F2"/></patternFill></fill>
            </fills>
            <borders count="3">
                <border><left/><right/><top/><bottom/><diagonal/></border>
                <border>
                    <left style="thin"><color rgb="FFCBD5E1"/></left>
                    <right style="thin"><color rgb="FFCBD5E1"/></right>
                    <top style="thin"><color rgb="FFCBD5E1"/></top>
                    <bottom style="thin"><color rgb="FFCBD5E1"/></bottom>
                    <diagonal/>
                </border>
                <border>
                    <left style="thin"><color rgb="FFCBD5E1"/></left>
                    <right style="thin"><color rgb="FFCBD5E1"/></right>
                    <top style="thin"><color rgb="FF0A6B4C"/></top>
                    <bottom style="double"><color rgb="FF0A6B4C"/></bottom>
                    <diagonal/>
                </border>
            </borders>
            <cellStyleXfs count="1">
                <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
            </cellStyleXfs>
            <cellXfs count="22">
                <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>
                <xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                <xf numFmtId="0" fontId="3" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                <xf numFmtId="0" fontId="4" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>
                <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
                <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                <xf numFmtId="166" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                <xf numFmtId="1" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                <xf numFmtId="0" fontId="0" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
                <xf numFmtId="0" fontId="0" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                <xf numFmtId="164" fontId="0" fillId="6" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                <xf numFmtId="165" fontId="0" fillId="6" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                <xf numFmtId="166" fontId="0" fillId="6" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                <xf numFmtId="1" fontId="0" fillId="6" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                <xf numFmtId="0" fontId="5" fillId="7" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
                <xf numFmtId="1" fontId="5" fillId="7" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                <xf numFmtId="165" fontId="5" fillId="7" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                <xf numFmtId="164" fontId="5" fillId="7" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
                <xf numFmtId="164" fontId="5" fillId="4" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
            </cellXfs>
        </styleSheet>
    """.trimIndent()
}
