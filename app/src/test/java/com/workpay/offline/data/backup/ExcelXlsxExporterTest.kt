package com.workpay.offline.data.backup

import com.workpay.offline.domain.logic.PayrollCalculator
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.MonthlyAdjustment
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.StringReader
import java.time.LocalDate
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource

class ExcelXlsxExporterTest {

    private fun unzipEntries(bytes: ByteArray): Map<String, String> {
        val entries = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
            }
        }
        return entries
    }

    @Test
    fun generateMonthlyWorkbookBytes_buildsValidSingleSheetOfficeXlsx_withFormulasAndTotals() {
        val jobs = listOf(
            Job(id = 1L, name = "Phục vụ & Cafe", hourlyRate = 25_000L, colorHex = "#0A6B4C", isPaid = true),
            Job(id = 2L, name = "Lịch học ĐH", hourlyRate = 0L, colorHex = "#475569", isPaid = false)
        )
        val templates = listOf(
            ShiftTemplate(id = 1L, jobId = 1L, name = "Ca sáng", startMinuteOfDay = 480, endMinuteOfDay = 720)
        )
        val shifts = listOf(
            Shift(
                id = 1L, jobId = 1L, date = "2026-12-10",
                startMinuteOfDay = 480, endMinuteOfDay = 720,
                hourlyRateSnapshot = 25_000L, multiplier = 1.5, bonusAmount = 10_000L,
                status = ShiftStatus.COMPLETED, note = "Khách đông"
            ),
            Shift(
                id = 2L, jobId = 1L, date = "2026-12-18",
                startMinuteOfDay = 480, endMinuteOfDay = 720,
                hourlyRateSnapshot = 25_000L, multiplier = 1.0, bonusAmount = 0L,
                status = ShiftStatus.PLANNED, note = "Ca chưa chốt"
            ),
            Shift(
                id = 3L, jobId = 2L, date = "2026-12-10",
                startMinuteOfDay = 780, endMinuteOfDay = 960,
                hourlyRateSnapshot = 0L, status = ShiftStatus.COMPLETED, note = "Không lương"
            )
        )
        val adjustments = listOf(
            MonthlyAdjustment(id = 1L, jobId = 1L, yearMonth = "2026-12", title = "Phạt đi trễ", amount = -20_000L)
        )

        val expectedReport = PayrollCalculator.calculateMonthlyReport("2026-12", jobs, shifts, adjustments, templates)
        assertEquals(140_000L, expectedReport.totalGrossIncome)

        val bytes = ExcelXlsxExporter.generateMonthlyWorkbookBytes(
            yearMonth = "2026-12",
            jobs = jobs,
            shifts = shifts,
            adjustments = adjustments,
            shiftTemplates = templates,
            exportedDate = LocalDate.of(2026, 12, 15)
        )
        val entries = unzipEntries(bytes)

        assertEquals(
            setOf(
                "[Content_Types].xml",
                "_rels/.rels",
                "xl/workbook.xml",
                "xl/_rels/workbook.xml.rels",
                "xl/styles.xml",
                "xl/worksheets/sheet1.xml"
            ),
            entries.keys
        )

        val workbookXml = entries.getValue("xl/workbook.xml")
        assertEquals(1, Regex("<sheet ").findAll(workbookXml).count())
        assertTrue(workbookXml.contains("BangLuong"))

        val sheetXml = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheetXml.contains("BẢNG CHẤM CÔNG VÀ LƯƠNG THÁNG 12/2026"))
        assertTrue(sheetXml.contains("I. TỔNG HỢP THU NHẬP THEO CÔNG VIỆC"))
        assertTrue(sheetXml.contains("II. CHI TIẾT CA LÀM VÀ KHOẢN ĐIỀU CHỈNH"))
        assertTrue(sheetXml.contains("<f>SUM("))
        assertTrue(sheetXml.contains("<v>150000</v>"))
        assertTrue(sheetXml.contains("<v>-20000</v>"))
        assertTrue(sheetXml.contains("15/12/2026"))
        assertTrue(sheetXml.contains("10/12/2026"))
        assertFalse(sheetXml.contains("Ca chưa chốt"))
        assertFalse(sheetXml.contains("Không lương"))
        assertTrue(sheetXml.contains("<pageSetup orientation=\"landscape\""))
    }

    @Test
    fun generateMonthlyWorkbookBytes_handlesEmptyMonthWithoutInvalidSumRanges() {
        val bytes = ExcelXlsxExporter.generateMonthlyWorkbookBytes(
            yearMonth = "2026-11",
            jobs = emptyList(),
            shifts = emptyList(),
            adjustments = emptyList(),
            shiftTemplates = emptyList(),
            exportedDate = LocalDate.of(2026, 12, 15)
        )
        val sheetXml = unzipEntries(bytes).getValue("xl/worksheets/sheet1.xml")

        assertTrue(sheetXml.contains("BẢNG CHẤM CÔNG VÀ LƯƠNG THÁNG 11/2026"))
        assertFalse(sheetXml.contains("<f>SUM("))
        assertTrue(sheetXml.contains("<v>0</v>"))
    }

    @Test
    fun generateMonthlyWorkbookBytes_escapesXmlCharsStripsControlCharsAndNeutralizesFormulas() {
        val jobs = listOf(
            Job(id = 1L, name = "A & B <Cafe>", hourlyRate = 30_000L, colorHex = "#0A6B4C", isPaid = true)
        )
        val shifts = listOf(
            Shift(
                id = 1L, jobId = 1L, date = "2026-12-05",
                startMinuteOfDay = 480, endMinuteOfDay = 600,
                hourlyRateSnapshot = 30_000L, multiplier = 1.0, bonusAmount = 0L,
                status = ShiftStatus.COMPLETED,
                note = "=HYPERLINK(\"x\")\u0001 & +tip - @note"
            )
        )
        val adjustments = listOf(
            MonthlyAdjustment(id = 2L, jobId = 1L, yearMonth = "2026-12", title = "@Phụ cấp + thêm", amount = 10_000L)
        )

        val bytes = ExcelXlsxExporter.generateMonthlyWorkbookBytes(
            yearMonth = "2026-12",
            jobs = jobs,
            shifts = shifts,
            adjustments = adjustments,
            exportedDate = LocalDate.of(2026, 12, 15)
        )
        val sheetXml = unzipEntries(bytes).getValue("xl/worksheets/sheet1.xml")

        assertTrue(sheetXml.contains("A &amp; B &lt;Cafe&gt;"))
        assertTrue(sheetXml.contains("'=HYPERLINK(\"x\") &amp; +tip - @note"))
        assertTrue(sheetXml.contains("'@Phụ cấp + thêm"))
        assertFalse(sheetXml.contains("\u0001"))
    }

    @Test
    fun generateMonthlyWorkbookBytes_producesWellFormedXmlWithNoLeadingWhitespaceInProlog() {
        val jobs = listOf(
            Job(id = 1L, name = "Cafe", hourlyRate = 25_000L, colorHex = "#0A6B4C", isPaid = true)
        )
        val shifts = listOf(
            Shift(
                id = 1L, jobId = 1L, date = "2026-12-10",
                startMinuteOfDay = 480, endMinuteOfDay = 720,
                hourlyRateSnapshot = 25_000L, status = ShiftStatus.COMPLETED
            )
        )

        val bytes = ExcelXlsxExporter.generateMonthlyWorkbookBytes(
            yearMonth = "2026-12",
            jobs = jobs,
            shifts = shifts,
            adjustments = emptyList(),
            exportedDate = LocalDate.of(2026, 12, 15)
        )
        val entries = unzipEntries(bytes)
        val dbf = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        entries.forEach { (name, xml) ->
            assertTrue("$name must start directly with <?xml without leading whitespace", xml.startsWith("<?xml"))
            dbf.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        }
    }
}
