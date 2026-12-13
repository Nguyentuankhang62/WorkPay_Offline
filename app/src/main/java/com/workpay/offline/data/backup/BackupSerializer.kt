package com.workpay.offline.data.backup

import com.workpay.offline.domain.logic.ShiftAlarmCalculator
import com.workpay.offline.domain.model.Job
import com.workpay.offline.domain.model.MonthlyAdjustment
import com.workpay.offline.domain.model.Shift
import com.workpay.offline.domain.model.ShiftStatus
import com.workpay.offline.domain.model.ShiftTemplate
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

data class BackupPayload(
    val schemaVersion: Int = BackupSerializer.CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMillis: Long,
    val jobs: List<Job>,
    val shifts: List<Shift>,
    val monthlyAdjustments: List<MonthlyAdjustment>,
    val shiftTemplates: List<ShiftTemplate> = emptyList()
)

/**
 * Đóng gói và khôi phục bản sao lưu JSON bằng org.json tích hợp sẵn trong Android SDK.
 * Hỗ trợ tương thích ngược cả bản sao lưu v1.0, v1.1-v1.3 (schemaVersion = 2) và v1.4 (schemaVersion = 3).
 */
object BackupSerializer {

    const val CURRENT_SCHEMA_VERSION = 3

    fun serialize(payload: BackupPayload): String {
        val root = JSONObject()
        root.put("schemaVersion", payload.schemaVersion)
        root.put("exportedAtEpochMillis", payload.exportedAtEpochMillis)

        val jobsArray = JSONArray()
        payload.jobs.forEach { job ->
            jobsArray.put(
                JSONObject().apply {
                    put("id", job.id)
                    put("name", job.name)
                    put("hourlyRate", job.hourlyRate)
                    put("colorHex", job.colorHex)
                    put("isPaid", job.isPaid)
                    put("isActive", job.isActive)
                    put("allowanceAmount", job.allowanceAmount)
                    put("allowanceStartMinute", job.allowanceStartMinute)
                    put("allowanceEndMinute", job.allowanceEndMinute)
                    ShiftAlarmCalculator.sanitizeLeadMinutes(job.defaultAlarmLeadMinutes)?.let {
                        put("defaultAlarmLeadMinutes", it)
                    }
                }
            )
        }
        root.put("jobs", jobsArray)

        val shiftsArray = JSONArray()
        payload.shifts.forEach { shift ->
            shiftsArray.put(
                JSONObject().apply {
                    put("id", shift.id)
                    put("jobId", shift.jobId)
                    put("date", shift.date)
                    put("startMinuteOfDay", shift.startMinuteOfDay)
                    put("endMinuteOfDay", shift.endMinuteOfDay)
                    put("hourlyRateSnapshot", shift.hourlyRateSnapshot)
                    put("multiplier", shift.multiplier)
                    put("bonusAmount", shift.bonusAmount)
                    put("status", shift.status.name)
                    put("note", shift.note)
                    shift.alarmMinuteOfDay?.let {
                        put("alarmMinuteOfDay", it.coerceIn(0, 1439))
                    }
                }
            )
        }
        root.put("shifts", shiftsArray)

        val adjArray = JSONArray()
        payload.monthlyAdjustments.forEach { adj ->
            adjArray.put(
                JSONObject().apply {
                    put("id", adj.id)
                    put("jobId", adj.jobId)
                    put("yearMonth", adj.yearMonth)
                    put("title", adj.title)
                    put("amount", adj.amount)
                }
            )
        }
        root.put("monthlyAdjustments", adjArray)

        if (payload.shiftTemplates.isNotEmpty() || payload.schemaVersion >= 2) {
            val tplArray = JSONArray()
            payload.shiftTemplates.forEach { tpl ->
                tplArray.put(
                    JSONObject().apply {
                        put("id", tpl.id)
                        put("jobId", tpl.jobId)
                        put("name", tpl.name)
                        put("startMinuteOfDay", tpl.startMinuteOfDay)
                        put("endMinuteOfDay", tpl.endMinuteOfDay)
                        put("defaultAllowance", tpl.defaultAllowance)
                        ShiftAlarmCalculator.sanitizeLeadMinutes(tpl.alarmLeadMinutes)?.let {
                            put("alarmLeadMinutes", it)
                        }
                        if (tpl.disableAlarm) {
                            put("disableAlarm", true)
                        }
                    }
                )
            }
            root.put("shiftTemplates", tplArray)
        }

        return root.toString(2)
    }

    fun deserialize(jsonString: String): BackupPayload {
        val root = try {
            JSONObject(jsonString)
        } catch (e: Exception) {
            throw IllegalArgumentException("File JSON không hợp lệ: ${e.message}", e)
        }

        val version = root.optInt("schemaVersion", -1)
        require(version in 1..CURRENT_SCHEMA_VERSION) {
            "Phiên bản file sao lưu không tương thích (schemaVersion=$version)."
        }
        val exportedAt = root.optLong("exportedAtEpochMillis", 0L)

        val jobsJson = root.optJSONArray("jobs")
            ?: throw IllegalArgumentException("Thiếu danh sách 'jobs' trong file sao lưu.")
        val jobs = ArrayList<Job>(jobsJson.length())
        val jobIds = HashSet<Long>(jobsJson.length())

        for (i in 0 until jobsJson.length()) {
            val obj = jobsJson.getJSONObject(i)
            val id = obj.getLong("id")
            require(id > 0L && jobIds.add(id)) { "ID công việc không hợp lệ hoặc bị trùng: $id" }
            val name = obj.getString("name").trim()
            require(name.isNotEmpty()) { "Tên công việc không được để trống (id=$id)." }
            val isPaid = obj.optBoolean("isPaid", true)
            val rate = if (isPaid) obj.getLong("hourlyRate") else 0L
            require(rate >= 0L) { "Mức lương giờ không được âm (id=$id)." }

            val allowanceAmount = if (isPaid) obj.optLong("allowanceAmount", 0L).coerceAtLeast(0L) else 0L
            val allowanceStart = obj.optInt("allowanceStartMinute", 300).coerceIn(0, 1439)
            val allowanceEnd = obj.optInt("allowanceEndMinute", 720).coerceIn(0, 1440)

            jobs.add(
                Job(
                    id = id,
                    name = name,
                    hourlyRate = rate,
                    colorHex = obj.optString("colorHex", "#0A6B4C"),
                    isPaid = isPaid,
                    isActive = obj.optBoolean("isActive", true),
                    allowanceAmount = allowanceAmount,
                    allowanceStartMinute = allowanceStart,
                    allowanceEndMinute = allowanceEnd,
                    defaultAlarmLeadMinutes = optNullableInt(obj, "defaultAlarmLeadMinutes")
                        ?.let { ShiftAlarmCalculator.sanitizeLeadMinutes(it) }
                )
            )
        }

        val shiftsJson = root.optJSONArray("shifts")
            ?: throw IllegalArgumentException("Thiếu danh sách 'shifts' trong file sao lưu.")
        val shifts = ArrayList<Shift>(shiftsJson.length())

        for (i in 0 until shiftsJson.length()) {
            val obj = shiftsJson.getJSONObject(i)
            val id = obj.getLong("id")
            val jobId = obj.getLong("jobId")
            require(jobId in jobIds) { "Ca làm (id=$id) tham chiếu tới jobId=$jobId không tồn tại." }

            val dateStr = obj.getString("date")
            runCatching { LocalDate.parse(dateStr) }.getOrElse {
                throw IllegalArgumentException("Ngày ca làm không đúng định dạng YYYY-MM-DD: $dateStr")
            }

            val startMin = obj.getInt("startMinuteOfDay")
            val endMin = obj.getInt("endMinuteOfDay")
            require(startMin in 0..1439 && endMin in (startMin + 1)..2879) {
                "Khung phút ca làm không hợp lệ ($startMin..$endMin)."
            }

            val multiplier = obj.optDouble("multiplier", 1.0)
            require(multiplier.isFinite() && multiplier > 0.0) { "Hệ số lương không hợp lệ." }

            val statusStr = obj.getString("status")
            val status = runCatching { ShiftStatus.valueOf(statusStr) }.getOrElse {
                throw IllegalArgumentException("Trạng thái ca không hợp lệ: $statusStr")
            }

            shifts.add(
                Shift(
                    id = id,
                    jobId = jobId,
                    date = dateStr,
                    startMinuteOfDay = startMin,
                    endMinuteOfDay = endMin,
                    hourlyRateSnapshot = obj.getLong("hourlyRateSnapshot").coerceAtLeast(0L),
                    multiplier = multiplier,
                    bonusAmount = obj.optLong("bonusAmount", 0L).coerceAtLeast(0L),
                    status = status,
                    note = obj.optString("note", ""),
                    alarmMinuteOfDay = optNullableInt(obj, "alarmMinuteOfDay")?.coerceIn(0, 1439)
                )
            )
        }

        val adjJson = root.optJSONArray("monthlyAdjustments") ?: JSONArray()
        val adjustments = ArrayList<MonthlyAdjustment>(adjJson.length())
        for (i in 0 until adjJson.length()) {
            val obj = adjJson.getJSONObject(i)
            val id = obj.getLong("id")
            val jobId = obj.getLong("jobId")
            require(jobId in jobIds) { "Khoản thưởng/trừ tháng (id=$id) tham chiếu jobId=$jobId không tồn tại." }
            val ym = obj.getString("yearMonth")
            runCatching { YearMonth.parse(ym) }.getOrElse {
                throw IllegalArgumentException("Chu kỳ tháng không đúng định dạng YYYY-MM: $ym")
            }
            adjustments.add(
                MonthlyAdjustment(
                    id = id,
                    jobId = jobId,
                    yearMonth = ym,
                    title = obj.getString("title").trim(),
                    amount = obj.getLong("amount")
                )
            )
        }

        val tplJson = root.optJSONArray("shiftTemplates") ?: JSONArray()
        val templates = ArrayList<ShiftTemplate>(tplJson.length())
        for (i in 0 until tplJson.length()) {
            val obj = tplJson.getJSONObject(i)
            val id = obj.getLong("id")
            val jobId = obj.getLong("jobId")
            require(jobId in jobIds) { "Ca mẫu (id=$id) tham chiếu jobId=$jobId không tồn tại." }
            val startMin = obj.getInt("startMinuteOfDay")
            val endMin = obj.getInt("endMinuteOfDay")
            require(startMin in 0..1439 && endMin in (startMin + 1)..2879) {
                "Khung giờ ca mẫu không hợp lệ ($startMin..$endMin)."
            }
            templates.add(
                ShiftTemplate(
                    id = id,
                    jobId = jobId,
                    name = obj.getString("name").trim(),
                    startMinuteOfDay = startMin,
                    endMinuteOfDay = endMin,
                    defaultAllowance = obj.optLong("defaultAllowance", 0L).coerceAtLeast(0L),
                    alarmLeadMinutes = optNullableInt(obj, "alarmLeadMinutes")
                        ?.let { ShiftAlarmCalculator.sanitizeLeadMinutes(it) },
                    disableAlarm = obj.optBoolean("disableAlarm", false)
                )
            )
        }

        return BackupPayload(
            schemaVersion = version,
            exportedAtEpochMillis = exportedAt,
            jobs = jobs,
            shifts = shifts,
            monthlyAdjustments = adjustments,
            shiftTemplates = templates
        )
    }

    private fun optNullableInt(obj: JSONObject, key: String): Int? {
        return if (obj.has(key) && !obj.isNull(key)) obj.optInt(key) else null
    }
}
