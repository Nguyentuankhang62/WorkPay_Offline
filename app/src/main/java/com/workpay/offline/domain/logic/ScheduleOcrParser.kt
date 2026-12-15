package com.workpay.offline.domain.logic

import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs

data class OcrTextBlock(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val height: Float get() = (bottom - top).coerceAtLeast(1f)
}

data class ParsedOcrShift(
    val tempId: Int,
    val date: LocalDate,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val suggestedNote: String,
    val rowLabel: String?,
    val isSchoolLike: Boolean
)

data class OcrParseResult(
    val shifts: List<ParsedOcrShift>,
    val detectedRowLabels: List<String>,
    val looksLikeSchoolSchedule: Boolean,
    val usedGridColumns: Boolean
)

private data class DetectedDayColumn(
    val dayOfWeek: DayOfWeek,
    val date: LocalDate,
    val centerX: Float,
    val headerTop: Float,
    val headerBottom: Float,
    var leftBound: Float = Float.NEGATIVE_INFINITY,
    var rightBound: Float = Float.POSITIVE_INFINITY
)

/**
 * Bộ phân tích tọa độ khối chữ OCR thuần JVM (không phụ thuộc Android SDK để kiểm thử bằng JUnit).
 * Hỗ trợ đồng thời:
 * 1) Bảng phân ca làm việc nhiều nhân viên theo cột Thứ (Mon..Sun) và hàng tên người (Khang, Hế Mì...).
 * 2) Thời khóa biểu trường học theo lưới Thứ 2..Chủ nhật kèm ngày cụ thể, tên môn và phòng học.
 * 3) Tin nhắn / danh sách dọc theo từng dòng ngày + giờ.
 */
object ScheduleOcrParser {

    private val TIME_RANGE_REGEX = Regex(
        """(?<!\d)(\d{1,2})\s*([:hg])\s*(\d{0,2})\s*(?:-|–|—|->|to|đến|den)\s*(\d{1,2})\s*([:hg])?\s*(\d{0,2})(?!\d)""",
        RegexOption.IGNORE_CASE
    )
    private val FULL_DATE_REGEX = Regex("""(?<!\d)(\d{1,2})[/.\-](\d{1,2})(?:[/.\-](\d{2,4}))?(?!\d)""")
    private val COURSE_CODE_REGEX = Regex("""^\d{6,}$""")

    fun parseScheduleBlocks(
        blocks: List<OcrTextBlock>,
        anchorWeekMonday: LocalDate
    ): OcrParseResult {
        val cleanBlocks = blocks
            .mapNotNull { b ->
                val trimmed = b.text.trim()
                if (trimmed.isEmpty()) null else b.copy(text = trimmed)
            }
            .sortedWith(compareBy<OcrTextBlock> { it.top }.thenBy { it.left })

        if (cleanBlocks.isEmpty()) {
            return OcrParseResult(
                shifts = emptyList(),
                detectedRowLabels = emptyList(),
                looksLikeSchoolSchedule = false,
                usedGridColumns = false
            )
        }

        val wholeNormalized = cleanBlocks.joinToString(" ") { foldAscii(it.text) }
        val looksLikeSchool = wholeNormalized.contains("tiet:") ||
            wholeNormalized.contains("tiet ") ||
            wholeNormalized.contains("phong:") ||
            wholeNormalized.contains("lms") ||
            wholeNormalized.contains("de cuong") ||
            wholeNormalized.contains("thoi khoa bieu")

        val columns = detectDayColumns(cleanBlocks, anchorWeekMonday)
        if (columns.size >= 2) {
            return parseGridSchedule(cleanBlocks, columns, looksLikeSchool)
        }
        return parseLinearFallback(cleanBlocks, anchorWeekMonday, looksLikeSchool)
    }

    private fun parseGridSchedule(
        blocks: List<OcrTextBlock>,
        columns: List<DetectedDayColumn>,
        looksLikeSchool: Boolean
    ): OcrParseResult {
        val avgColSpacing = if (columns.size >= 2) {
            (columns.last().centerX - columns.first().centerX) /
                (columns.last().dayOfWeek.value - columns.first().dayOfWeek.value).coerceAtLeast(1)
        } else {
            140f
        }.coerceAtLeast(60f)

        columns.forEachIndexed { idx, col ->
            col.leftBound = if (idx == 0) {
                col.centerX - avgColSpacing * 0.52f
            } else {
                (columns[idx - 1].centerX + col.centerX) / 2f
            }
            col.rightBound = if (idx == columns.lastIndex) {
                col.centerX + avgColSpacing * 0.52f
            } else {
                (col.centerX + columns[idx + 1].centerX) / 2f
            }
        }

        val gridLeftBoundary = columns.first().leftBound
        val headerBottomCutoff = columns.maxOf { it.headerBottom }

        // Chia các dòng khối chữ thành vùng nội dung (dưới header)
        val bodyBlocks = blocks.filter { it.bottom > headerBottomCutoff }
        val leftMarginBlocks = bodyBlocks.filter { it.right <= gridLeftBoundary + 18f }

        val timeBlocks = mutableListOf<Pair<OcrTextBlock, List<Pair<Int, Int>>>>()
        bodyBlocks.forEach { b ->
            if (b.centerX < gridLeftBoundary - 10f) return@forEach
            val ranges = extractTimeRanges(b.text)
            if (ranges.isNotEmpty()) {
                timeBlocks.add(b to ranges)
            }
        }

        val results = mutableListOf<ParsedOcrShift>()
        val rowLabelsOrder = linkedSetOf<String>()
        var nextId = 1

        timeBlocks.forEach { (timeBlock, ranges) ->
            val matchedCol = columns.minByOrNull { abs(it.centerX - timeBlock.centerX) } ?: return@forEach
            if (abs(matchedCol.centerX - timeBlock.centerX) > avgColSpacing * 0.72f) return@forEach

            val rowLabel = resolveStaffRowLabel(timeBlock, leftMarginBlocks)
            if (rowLabel != null) rowLabelsOrder.add(rowLabel)

            val cardNote = if (looksLikeSchool) {
                extractSchoolCardNote(timeBlock, matchedCol, bodyBlocks, timeBlocks.map { it.first })
            } else {
                extractInlineCellNote(timeBlock.text)
            }

            ranges.forEach { (startMin, endMin) ->
                results.add(
                    ParsedOcrShift(
                        tempId = nextId++,
                        date = matchedCol.date,
                        startMinuteOfDay = startMin,
                        endMinuteOfDay = endMin,
                        suggestedNote = cardNote,
                        rowLabel = rowLabel,
                        isSchoolLike = looksLikeSchool
                    )
                )
            }
        }

        val sortedShifts = results.sortedWith(
            compareBy<ParsedOcrShift> { it.rowLabel ?: "" }
                .thenBy { it.date }
                .thenBy { it.startMinuteOfDay }
        )

        return OcrParseResult(
            shifts = sortedShifts,
            detectedRowLabels = rowLabelsOrder.toList(),
            looksLikeSchoolSchedule = looksLikeSchool,
            usedGridColumns = true
        )
    }

    private fun parseLinearFallback(
        blocks: List<OcrTextBlock>,
        anchorWeekMonday: LocalDate,
        looksLikeSchool: Boolean
    ): OcrParseResult {
        val results = mutableListOf<ParsedOcrShift>()
        var activeDate = anchorWeekMonday
        var nextId = 1

        blocks.forEach { b ->
            val explicitDate = parseExplicitDate(b.text, anchorWeekMonday)
            val dow = detectSingleDayOfWeek(b.text)
            if (explicitDate != null) {
                activeDate = explicitDate
            } else if (dow != null) {
                activeDate = anchorWeekMonday.plusDays((dow.value - 1).toLong())
            }

            val ranges = extractTimeRanges(b.text)
            if (ranges.isNotEmpty()) {
                val cleanNote = cleanLinearLineNote(b.text)
                ranges.forEach { (startMin, endMin) ->
                    results.add(
                        ParsedOcrShift(
                            tempId = nextId++,
                            date = activeDate,
                            startMinuteOfDay = startMin,
                            endMinuteOfDay = endMin,
                            suggestedNote = cleanNote,
                            rowLabel = null,
                            isSchoolLike = looksLikeSchool
                        )
                    )
                }
            }
        }

        return OcrParseResult(
            shifts = results.sortedWith(compareBy<ParsedOcrShift> { it.date }.thenBy { it.startMinuteOfDay }),
            detectedRowLabels = emptyList(),
            looksLikeSchoolSchedule = looksLikeSchool,
            usedGridColumns = false
        )
    }

    private fun detectDayColumns(
        blocks: List<OcrTextBlock>,
        anchorWeekMonday: LocalDate
    ): List<DetectedDayColumn> {
        val rawCandidates = mutableListOf<Pair<DayOfWeek, OcrTextBlock>>()
        blocks.forEach { b ->
            // Tiêu đề cột bảng không chứa khung giờ ca làm và phải nhận diện được thứ
            if (extractTimeRanges(b.text).isNotEmpty()) return@forEach
            val dow = detectSingleDayOfWeek(b.text) ?: return@forEach
            rawCandidates.add(dow to b)
        }
        if (rawCandidates.size < 2) return emptyList()

        // Chọn cụm Y cùng một hàng tiêu đề ngang (tâm Y lệch ít và các cột tách biệt theo chiều ngang X)
        val headerClusters = mutableListOf<MutableList<Pair<DayOfWeek, OcrTextBlock>>>()
        rawCandidates.sortedBy { it.second.centerY }.forEach { cand ->
            val tol = cand.second.height * 1.15f
            val targetCluster = headerClusters.firstOrNull { cluster ->
                abs(cluster.first().second.centerY - cand.second.centerY) <= tol &&
                    cluster.none { abs(it.second.centerX - cand.second.centerX) < 35f }
            }
            if (targetCluster != null) {
                targetCluster.add(cand)
            } else {
                headerClusters.add(mutableListOf(cand))
            }
        }

        val bestCluster = headerClusters.maxByOrNull { cluster ->
            cluster.map { it.first }.distinct().size
        } ?: return emptyList()

        val uniqueByDow = bestCluster
            .groupBy { it.first }
            .mapValues { (_, list) -> list.minByOrNull { it.second.top }!!.second }

        if (uniqueByDow.size < 2) return emptyList()

        val sortedCols = uniqueByDow.entries
            .sortedBy { it.value.centerX }
            .map { (dow, block) ->
                val dateMatch = findDateNearHeaderBlock(block, blocks, anchorWeekMonday)
                val resolvedDate = dateMatch?.first
                    ?: anchorWeekMonday.plusDays((dow.value - 1).toLong())
                val effectiveHeaderBottom = maxOf(block.bottom, dateMatch?.second ?: block.bottom)
                DetectedDayColumn(
                    dayOfWeek = dow,
                    date = resolvedDate,
                    centerX = block.centerX,
                    headerTop = block.top,
                    headerBottom = effectiveHeaderBottom
                )
            }

        return sortedCols
    }

    private fun findDateNearHeaderBlock(
        headerBlock: OcrTextBlock,
        allBlocks: List<OcrTextBlock>,
        anchorWeekMonday: LocalDate
    ): Pair<LocalDate, Float>? {
        parseExplicitDate(headerBlock.text, anchorWeekMonday)?.let {
            return it to headerBlock.bottom
        }

        val maxDy = headerBlock.height * 2.8f
        val maxDx = (headerBlock.right - headerBlock.left).coerceAtLeast(80f) * 0.85f
        val nearbyBelow = allBlocks
            .filter { b ->
                b !== headerBlock &&
                    b.top >= headerBlock.top - headerBlock.height * 0.5f &&
                    b.top <= headerBlock.bottom + maxDy &&
                    abs(b.centerX - headerBlock.centerX) <= maxDx
            }
            .sortedBy { abs(it.centerX - headerBlock.centerX) }

        nearbyBelow.forEach { b ->
            parseExplicitDate(b.text, anchorWeekMonday)?.let {
                return it to b.bottom
            }
        }
        return null
    }

    private fun resolveStaffRowLabel(
        timeBlock: OcrTextBlock,
        leftMarginBlocks: List<OcrTextBlock>
    ): String? {
        val tol = (timeBlock.height * 1.4f).coerceAtLeast(24f)
        val candidates = leftMarginBlocks
            .filter { b ->
                abs(b.centerY - timeBlock.centerY) <= tol &&
                    !isTableChromeLabel(b.text) &&
                    extractTimeRanges(b.text).isEmpty()
            }
        if (candidates.isEmpty()) return null

        val minDy = candidates.minOf { abs(it.centerY - timeBlock.centerY) }
        val sameRowMargin = (timeBlock.height * 0.45f).coerceAtLeast(8f)
        val bestCandidate = candidates
            .filter { abs(it.centerY - timeBlock.centerY) <= minDy + sameRowMargin }
            .maxByOrNull { it.right }

        return bestCandidate?.text?.trim()?.takeIf { it.length in 2..28 }
    }

    private fun isTableChromeLabel(raw: String): Boolean {
        val clean = foldAscii(raw).replace(":", "").trim()
        if (clean.isEmpty()) return true
        if (clean.all { it.isDigit() || it == '.' }) return true
        if (clean.matches(Regex("""ca\s*\d*"""))) return true
        return clean in setOf(
            "stt", "ca", "sang", "chieu", "toi", "ca sang", "ca chieu", "ca toi",
            "time", "staff", "ca hoc", "gio", "tiet", "nhiem vu"
        )
    }

    private fun extractSchoolCardNote(
        timeBlock: OcrTextBlock,
        column: DetectedDayColumn,
        bodyBlocks: List<OcrTextBlock>,
        allTimeBlocks: List<OcrTextBlock>
    ): String {
        val sameColBlocks = bodyBlocks.filter { b ->
            b !== timeBlock &&
                b.centerX >= column.leftBound &&
                b.centerX <= column.rightBound
        }

        // Tìm thẻ trên và dưới không băng qua khối giờ của ca khác
        val maxAbove = timeBlock.height * 4.5f
        val maxBelow = timeBlock.height * 2.5f

        val nearestTimeAboveY = allTimeBlocks
            .filter { it !== timeBlock && it.centerX in column.leftBound..column.rightBound && it.bottom <= timeBlock.top }
            .maxOfOrNull { it.bottom } ?: Float.NEGATIVE_INFINITY

        val nearestTimeBelowY = allTimeBlocks
            .filter { it !== timeBlock && it.centerX in column.leftBound..column.rightBound && it.top >= timeBlock.bottom }
            .minOfOrNull { it.top } ?: Float.POSITIVE_INFINITY

        val aboveLines = sameColBlocks
            .filter { b ->
                b.bottom <= timeBlock.top + 4f &&
                    (timeBlock.top - b.top) <= maxAbove &&
                    b.top > nearestTimeAboveY &&
                    !isSchoolNoiseLine(b.text)
            }
            .sortedBy { it.top }
            .map { it.text.trim() }

        val belowLines = sameColBlocks
            .filter { b ->
                b.top >= timeBlock.bottom - 4f &&
                    (b.bottom - timeBlock.bottom) <= maxBelow &&
                    b.bottom < nearestTimeBelowY &&
                    !isSchoolNoiseLine(b.text)
            }
            .sortedBy { it.top }
            .mapNotNull { block ->
                val txt = block.text.trim()
                val norm = foldAscii(txt)
                if (norm.contains("phong") || norm.startsWith("p.")) txt else null
            }

        val combined = buildList {
            aboveLines.firstOrNull()?.let { add(it) }
            belowLines.firstOrNull()?.let { add(it) }
        }
        return combined.joinToString(" • ").take(120)
    }

    private fun isSchoolNoiseLine(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return true
        if (COURSE_CODE_REGEX.matches(trimmed)) return true
        if (FULL_DATE_REGEX.matches(trimmed.trim('(', ')'))) return true
        val norm = foldAscii(trimmed)
        return norm.startsWith("tiet:") ||
            norm.startsWith("tiet ") ||
            norm.startsWith("de cuong") ||
            norm == "lms" ||
            norm.contains("xem chi tiet")
    }

    private fun extractInlineCellNote(raw: String): String {
        val withoutRange = TIME_RANGE_REGEX.replace(raw, " ").trim()
        return withoutRange.replace(Regex("""\s+"""), " ").trim(' ', '-', ':', '•')
    }

    private fun cleanLinearLineNote(raw: String): String {
        var text = TIME_RANGE_REGEX.replace(raw, " ")
        text = FULL_DATE_REGEX.replace(text, " ")
        text = text.replace(
            Regex("""(?i)\b(thứ|thu)\s*[2-7]\b|\bt\.?[2-7]\b|\b(chủ nhật|chu nhat|cn|mon|tue|wed|thur|thu|fri|sat|sun)\b"""),
            " "
        )
        return text.replace(Regex("""[():•\-]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    internal fun extractTimeRanges(rawText: String): List<Pair<Int, Int>> {
        val norm = foldAscii(rawText)
        if (norm.startsWith("tiet:") || norm.startsWith("tiet ")) return emptyList()

        // Chuẩn hóa nhẹ các nhầm lẫn OCR phổ biến chỉ trên chuỗi ứng viên chứa dấu hiệu giờ
        val sanitized = sanitizeOcrTimeText(rawText)
        val found = mutableListOf<Pair<Int, Int>>()

        TIME_RANGE_REGEX.findAll(sanitized).forEach { match ->
            val sh = match.groupValues[1].toIntOrNull() ?: return@forEach
            val sSep = match.groupValues[2].lowercase()
            val sm = if (match.groupValues[3].isEmpty()) {
                0
            } else {
                match.groupValues[3].toIntOrNull() ?: return@forEach
            }
            val eh = match.groupValues[4].toIntOrNull() ?: return@forEach
            val eSep = match.groupValues[5].lowercase()
            val em = if (match.groupValues[6].isEmpty()) {
                0
            } else {
                match.groupValues[6].toIntOrNull() ?: return@forEach
            }

            // Nếu một đầu không có bất kỳ ký hiệu giờ nào và không có phút (VD: "1 - 3"), bỏ qua để không bắt nhầm tiết học
            val startHasTimeCue = sSep in listOf(":", "h", "g")
            val endHasTimeCue = eSep in listOf(":", "h", "g")
            if (!startHasTimeCue || (!endHasTimeCue && match.groupValues[6].isEmpty())) {
                return@forEach
            }
            if (sSep == ":" && match.groupValues[3].length != 2) return@forEach
            if (eSep == ":" && match.groupValues[6].length != 2) return@forEach

            if (sh !in 0..23 || sm !in 0..59) return@forEach
            if (eh !in 0..24 || em !in 0..59 || (eh == 24 && em > 0)) return@forEach

            val startTotal = sh * 60 + sm
            var endTotal = eh * 60 + em
            if (endTotal <= startTotal) {
                val overnightEnd = endTotal + 1440
                if (overnightEnd - startTotal <= 16 * 60 && overnightEnd <= 2879) {
                    endTotal = overnightEnd
                } else {
                    return@forEach
                }
            }
            found.add(startTotal to endTotal)
        }
        return found
    }

    private fun sanitizeOcrTimeText(raw: String): String {
        // Thay chữ g giữa số và khoảng trắng/- (VD: "14g-21g") thành h, và sửa l/I/O nằm kề chữ số/h/:
        val chars = raw.toCharArray()
        for (i in chars.indices) {
            val prevDigitOrCue = i > 0 && (chars[i - 1].isDigit() || chars[i - 1].lowercaseChar() in listOf('h', ':'))
            val nextDigitOrCue = i + 1 < chars.size && (chars[i + 1].isDigit() || chars[i + 1].lowercaseChar() in listOf('h', ':'))
            when (chars[i]) {
                'l', 'I', '|' -> if (prevDigitOrCue || nextDigitOrCue) chars[i] = '1'
                'O', 'o' -> if (prevDigitOrCue || nextDigitOrCue) chars[i] = '0'
                'g', 'G' -> if (i > 0 && chars[i - 1].isDigit()) chars[i] = 'h'
            }
        }
        return String(chars)
    }

    internal fun detectSingleDayOfWeek(raw: String): DayOfWeek? {
        val norm = foldAscii(raw)
        return when {
            Regex("""\b(thu\s*2|t\.?\s*2|mon|monday)\b""").containsMatchIn(norm) -> DayOfWeek.MONDAY
            Regex("""\b(thu\s*3|t\.?\s*3|tue|tues|tuesday)\b""").containsMatchIn(norm) -> DayOfWeek.TUESDAY
            Regex("""\b(thu\s*4|t\.?\s*4|wed|wednesday)\b""").containsMatchIn(norm) -> DayOfWeek.WEDNESDAY
            Regex("""\b(thu\s*5|t\.?\s*5|thur|thurs|thursday)\b""").containsMatchIn(norm) -> DayOfWeek.THURSDAY
            Regex("""\b(thu\s*6|t\.?\s*6|fri|friday)\b""").containsMatchIn(norm) -> DayOfWeek.FRIDAY
            Regex("""\b(thu\s*7|t\.?\s*7|sat|saturday)\b""").containsMatchIn(norm) -> DayOfWeek.SATURDAY
            Regex("""\b(chu\s*nhat|c\.?\s*n|cn|sun|sunday)\b""").containsMatchIn(norm) -> DayOfWeek.SUNDAY
            Regex("""\bthu\b""").containsMatchIn(norm) -> DayOfWeek.THURSDAY
            else -> null
        }
    }

    private fun parseExplicitDate(raw: String, anchorWeekMonday: LocalDate): LocalDate? {
        val m = FULL_DATE_REGEX.find(raw) ?: return null
        val day = m.groupValues[1].toIntOrNull() ?: return null
        val month = m.groupValues[2].toIntOrNull() ?: return null
        if (day !in 1..31 || month !in 1..12) return null

        val rawYear = m.groupValues[3]
        val year = when {
            rawYear.length == 4 -> rawYear.toIntOrNull() ?: anchorWeekMonday.year
            rawYear.length == 2 -> 2000 + (rawYear.toIntOrNull() ?: (anchorWeekMonday.year % 100))
            else -> {
                if (anchorWeekMonday.monthValue == 12 && month == 1) anchorWeekMonday.year + 1
                else if (anchorWeekMonday.monthValue == 1 && month == 12) anchorWeekMonday.year - 1
                else anchorWeekMonday.year
            }
        }
        return runCatching { LocalDate.of(year, month, day) }.getOrNull()
    }

    private fun foldAscii(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val noMarks = Regex("\\p{InCombiningDiacriticalMarks}+").replace(decomposed, "")
        return noMarks
            .replace('đ', 'd')
            .replace('Đ', 'D')
            .lowercase()
    }
}
