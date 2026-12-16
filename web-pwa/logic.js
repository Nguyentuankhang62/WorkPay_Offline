export const CURRENT_SCHEMA_VERSION = 3;
export const MAX_ALARM_LEAD_MINUTES = 360;

export function formatVnd(amount) {
  const n = Math.round(Number(amount) || 0);
  const neg = n < 0;
  const digits = Math.abs(n).toString().replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  return (neg ? '-' : '') + digits + ' đ';
}

export function formatMinuteOfDay(minute) {
  const m = Number(minute) || 0;
  if (m < 0) return '00:00';
  if (m < 1440) {
    return `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`;
  }
  if (m === 1440) return '24:00';
  const nextMin = Math.min(1439, m - 1440);
  return `${String(Math.floor(nextMin / 60)).padStart(2, '0')}:${String(nextMin % 60).padStart(2, '0')} (+1)`;
}

export function formatTimeRange(startMinute, endMinute) {
  return `${formatMinuteOfDay(startMinute)} - ${formatMinuteOfDay(endMinute)}`;
}

export function formatDurationMinutes(totalMinutes) {
  const safe = Math.max(0, Math.round(totalMinutes || 0));
  const h = Math.floor(safe / 60);
  const m = safe % 60;
  if (h === 0) return `${m}p`;
  if (m === 0) return `${h}h`;
  return `${h}h ${m}p`;
}

export function parseLocalIsoDate(dateStr) {
  const [y, m, d] = dateStr.split('-').map(Number);
  return new Date(y, m - 1, d);
}

export function toLocalIsoDate(date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

export function addDaysIso(dateStr, deltaDays) {
  const d = parseLocalIsoDate(dateStr);
  d.setDate(d.getDate() + deltaDays);
  return toLocalIsoDate(d);
}

export function dayOfWeekIso(dateStr) {
  const jsDay = parseLocalIsoDate(dateStr).getDay();
  return jsDay === 0 ? 7 : jsDay;
}

export function shortDayOfWeekVi(isoDow) {
  return ['', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN'][isoDow] || '';
}

export function formatVietnameseDate(dateStr) {
  try {
    const d = parseLocalIsoDate(dateStr);
    const dow = shortDayOfWeekVi(dayOfWeekIso(dateStr));
    return `${dow}, ${String(d.getDate()).padStart(2, '0')}/${String(d.getMonth() + 1).padStart(2, '0')}/${d.getFullYear()}`;
  } catch {
    return dateStr;
  }
}

export function formatCyclePeriod(yearMonth) {
  const [y, m] = yearMonth.split('-').map(Number);
  const lastDay = new Date(y, m, 0).getDate();
  return `01/${String(m).padStart(2, '0')}/${y} - ${String(lastDay).padStart(2, '0')}/${String(m).padStart(2, '0')}/${y}`;
}

export function sanitizeAlarmLeadMinutes(leadMinutes) {
  if (leadMinutes == null || leadMinutes === '') return null;
  const n = Number(leadMinutes);
  if (!Number.isFinite(n) || n < 0) return null;
  return Math.max(0, Math.min(MAX_ALARM_LEAD_MINUTES, Math.round(n)));
}

export function resolveEffectiveAlarmLead(job, template = null) {
  if (template && template.disableAlarm) return null;
  const rawLead = (template && template.alarmLeadMinutes != null)
    ? template.alarmLeadMinutes
    : (job ? job.defaultAlarmLeadMinutes : null);
  return sanitizeAlarmLeadMinutes(rawLead);
}

export function computeAlarmMinuteOfDay(startMinuteOfDay, leadMinutes) {
  const safeStart = Math.max(0, Math.min(1439, Number(startMinuteOfDay) || 0));
  const safeLead = Math.max(0, Math.min(MAX_ALARM_LEAD_MINUTES, Number(leadMinutes) || 0));
  return (((safeStart - safeLead) % 1440) + 1440) % 1440;
}

export function isPreviousDayAlarm(startMinuteOfDay, alarmMinuteOfDay) {
  if (alarmMinuteOfDay == null) return false;
  return Math.max(0, Math.min(1439, Number(alarmMinuteOfDay))) > Math.max(0, Math.min(1439, Number(startMinuteOfDay)));
}

export function computeAutoAllowance(job, startMinuteOfDay) {
  if (!job || !job.isPaid || (job.allowanceAmount || 0) <= 0) return 0;
  const start = Math.max(0, Math.min(1439, Number(startMinuteOfDay) || 0));
  const winStart = Math.max(0, Math.min(1439, Number(job.allowanceStartMinute ?? 300)));
  const winEnd = Math.max(0, Math.min(1440, Number(job.allowanceEndMinute ?? 720)));
  let matches = false;
  if (winStart < winEnd) matches = start >= winStart && start < winEnd;
  else if (winStart === winEnd) matches = start === winStart;
  else matches = start >= winStart || start < winEnd;
  return matches ? Number(job.allowanceAmount) : 0;
}

export function resolveEffectiveAllowance(job, startMinuteOfDay, appliedTemplate = null) {
  if (!job || !job.isPaid) return 0;
  if (appliedTemplate && (appliedTemplate.defaultAllowance || 0) > 0) {
    return Number(appliedTemplate.defaultAllowance);
  }
  return computeAutoAllowance(job, startMinuteOfDay);
}

export function calculateBaseAndOtPay(startMinuteOfDay, endMinuteOfDay, hourlyRateSnapshot, multiplier = 1.0) {
  const worked = Math.max(0, (endMinuteOfDay || 0) - (startMinuteOfDay || 0));
  if (worked === 0 || (hourlyRateSnapshot || 0) <= 0 || (multiplier || 0) <= 0) return 0;
  return Math.round((worked / 60.0) * hourlyRateSnapshot * multiplier);
}

export function calculateShiftPay(shift) {
  return calculateBaseAndOtPay(
    shift.startMinuteOfDay,
    shift.endMinuteOfDay,
    shift.hourlyRateSnapshot,
    shift.multiplier
  ) + (Number(shift.bonusAmount) || 0);
}

export function calculateMonthlyReport(yearMonth, jobs, shifts, adjustments, shiftTemplates = []) {
  const safeJobs = Array.isArray(jobs) ? jobs : [];
  const safeShifts = Array.isArray(shifts) ? shifts : [];
  const safeAdjustments = Array.isArray(adjustments) ? adjustments : [];
  const safeTemplates = Array.isArray(shiftTemplates) ? shiftTemplates : [];

  const monthPrefix = `${yearMonth}-`;
  const paidJobs = safeJobs.filter((j) => j && j.isPaid);
  const paidIds = new Set(paidJobs.map((j) => j.id));

  const monthPaidShifts = safeShifts.filter((s) => s && typeof s.date === 'string' && s.date.startsWith(monthPrefix) && paidIds.has(s.jobId));
  const summaries = [];

  for (const job of paidJobs) {
    const jobCompleted = monthPaidShifts.filter((s) => s.jobId === job.id && s.status === 'COMPLETED');
    const jobPlanned = monthPaidShifts.filter((s) => s.jobId === job.id && s.status === 'PLANNED');
    const jobAdjs = safeAdjustments.filter((a) => a && a.jobId === job.id && a.yearMonth === yearMonth);
    const jobTemplates = safeTemplates.filter((t) => t && t.jobId === job.id);

    if (!job.isActive && jobCompleted.length === 0 && jobPlanned.length === 0 && jobAdjs.length === 0) {
      continue;
    }

    const totalMinutes = jobCompleted.reduce((acc, s) => acc + Math.max(0, s.endMinuteOfDay - s.startMinuteOfDay), 0);
    const baseAndOtPay = jobCompleted.reduce(
      (acc, s) => acc + calculateBaseAndOtPay(s.startMinuteOfDay, s.endMinuteOfDay, s.hourlyRateSnapshot, s.multiplier),
      0
    );
    const totalShiftBonus = jobCompleted.reduce((acc, s) => acc + (Number(s.bonusAmount) || 0), 0);
    const totalAdjustments = jobAdjs.reduce((acc, a) => acc + (Number(a.amount) || 0), 0);
    const netPay = baseAndOtPay + totalShiftBonus + totalAdjustments;

    const projectedShiftPay = jobPlanned.reduce((acc, p) => {
      const rate = p.hourlyRateSnapshot > 0 ? p.hourlyRateSnapshot : job.hourlyRate;
      const bonus = p.bonusAmount > 0 ? p.bonusAmount : computeAutoAllowance(job, p.startMinuteOfDay);
      return acc + calculateBaseAndOtPay(p.startMinuteOfDay, p.endMinuteOfDay, rate, p.multiplier) + bonus;
    }, 0);

    let templateMatchCount = 0;
    let customShiftCount = 0;
    const templateCountsByName = {};
    for (const s of jobCompleted) {
      const matched = jobTemplates.find(
        (t) => t.startMinuteOfDay === s.startMinuteOfDay && t.endMinuteOfDay === s.endMinuteOfDay
      );
      if (matched) {
        templateMatchCount++;
        templateCountsByName[matched.name] = (templateCountsByName[matched.name] || 0) + 1;
      } else {
        customShiftCount++;
      }
    }

    summaries.push({
      job,
      completedShiftCount: jobCompleted.length,
      totalMinutes,
      baseAndOtPay,
      totalShiftBonus,
      adjustments: jobAdjs,
      totalAdjustments,
      netPay,
      plannedShiftCount: jobPlanned.length,
      projectedShiftPay,
      projectedTotalPay: netPay + projectedShiftPay,
      templateMatchCount,
      customShiftCount,
      templateCountsByName
    });
  }

  return {
    yearMonth,
    totalGrossIncome: summaries.reduce((acc, s) => acc + s.netPay, 0),
    totalMinutes: summaries.reduce((acc, s) => acc + s.totalMinutes, 0),
    totalCompletedShifts: summaries.reduce((acc, s) => acc + s.completedShiftCount, 0),
    jobSummaries: summaries,
    totalPlannedShifts: summaries.reduce((acc, s) => acc + s.plannedShiftCount, 0),
    totalProjectedIncome: summaries.reduce((acc, s) => acc + s.projectedTotalPay, 0),
    totalTemplateMatches: summaries.reduce((acc, s) => acc + s.templateMatchCount, 0),
    totalCustomShifts: summaries.reduce((acc, s) => acc + s.customShiftCount, 0)
  };
}

export function findConflicts(candidateDate, newStartMinute, newEndMinute, nearbyShifts, jobsById, excludeShiftId = null) {
  if (newEndMinute <= newStartMinute) return [];
  const targetMs = parseLocalIsoDate(candidateDate).getTime();
  const conflicts = [];

  for (const existing of nearbyShifts) {
    if (excludeShiftId != null && existing.id === excludeShiftId) continue;
    const existingMs = parseLocalIsoDate(existing.date).getTime();
    const dayDelta = Math.round((existingMs - targetMs) / 86400000);
    if (dayDelta < -1 || dayDelta > 1) continue;

    const offset = dayDelta * 1440;
    const shiftedStart = existing.startMinuteOfDay + offset;
    const shiftedEnd = existing.endMinuteOfDay + offset;

    if (newStartMinute < shiftedEnd && newEndMinute > shiftedStart) {
      conflicts.push({
        conflictingShift: existing,
        conflictingJobName: jobsById[existing.jobId]?.name || 'Lịch đã lưu',
        candidateDate
      });
    }
  }
  return conflicts.sort((a, b) => a.conflictingShift.startMinuteOfDay - b.conflictingShift.startMinuteOfDay);
}

export function generateWeeklyDates(anchorDateStr, selectedIsoDays, weeksCount) {
  if (!selectedIsoDays || selectedIsoDays.size === 0 || weeksCount <= 0) return [];
  const clampedWeeks = Math.min(16, weeksCount);
  const anchorDow = dayOfWeekIso(anchorDateStr);
  const mondayStr = addDaysIso(anchorDateStr, -(anchorDow - 1));
  const results = [];

  for (let w = 0; w < clampedWeeks; w++) {
    for (let dow = 1; dow <= 7; dow++) {
      if (selectedIsoDays.has(dow)) {
        const candStr = addDaysIso(mondayStr, w * 7 + (dow - 1));
        if (candStr >= anchorDateStr) {
          results.push(candStr);
        }
      }
    }
  }
  return results;
}

export function findMatchingFuturePlannedShifts(originalShift, candidateShifts, todayDate) {
  if (!originalShift) return [];
  const origDow = dayOfWeekIso(originalShift.date);
  return (Array.isArray(candidateShifts) ? candidateShifts : [])
    .filter((s) =>
      s &&
      s.id !== originalShift.id &&
      s.status === 'PLANNED' &&
      s.date >= todayDate &&
      s.jobId === originalShift.jobId &&
      s.startMinuteOfDay === originalShift.startMinuteOfDay &&
      s.endMinuteOfDay === originalShift.endMinuteOfDay
    )
    .sort((a, b) => (a.date === b.date ? a.startMinuteOfDay - b.startMinuteOfDay : a.date.localeCompare(b.date)))
    .map((shift) => ({
      shift,
      sameDayOfWeekAsOriginal: dayOfWeekIso(shift.date) === origDow
    }));
}

export function computeShiftEditPatch(originalShift, edited) {
  const jobChanged = edited.jobId !== originalShift.jobId;
  const timeChanged =
    edited.startMinuteOfDay !== originalShift.startMinuteOfDay ||
    edited.endMinuteOfDay !== originalShift.endMinuteOfDay;
  const multiplierChanged = Number(edited.multiplier) !== Number(originalShift.multiplier);
  const bonusChanged = Number(edited.bonusAmount) !== Number(originalShift.bonusAmount);
  const noteChanged = String(edited.note || '') !== String(originalShift.note || '');
  const origAlarm = originalShift.alarmMinuteOfDay ?? null;
  const editAlarm = edited.alarmMinuteOfDay ?? null;
  const alarmChanged = origAlarm !== editAlarm;

  return {
    jobId: jobChanged ? edited.jobId : null,
    hourlyRateSnapshot: jobChanged ? edited.hourlyRateSnapshot : null,
    timeRange: timeChanged ? [edited.startMinuteOfDay, edited.endMinuteOfDay] : null,
    multiplier: multiplierChanged ? Number(edited.multiplier) : null,
    bonusAmount: bonusChanged ? Number(edited.bonusAmount) : null,
    note: noteChanged ? String(edited.note || '') : null,
    alarmMinuteOfDay: alarmChanged ? editAlarm : null,
    alarmChanged,
    hasAnyChange: jobChanged || timeChanged || multiplierChanged || bonusChanged || noteChanged || alarmChanged
  };
}

export function applyRecurringSyncPatch(selectedTargets, patch, allShifts, jobsById) {
  let updatedCount = 0;
  const skippedConflictDates = [];
  const updatedIds = [];

  for (const target of selectedTargets) {
    const newStart = patch.timeRange ? patch.timeRange[0] : target.startMinuteOfDay;
    const newEnd = patch.timeRange ? patch.timeRange[1] : target.endMinuteOfDay;

    if (patch.timeRange) {
      const nearby = allShifts.filter((s) =>
        s.date === target.date ||
        s.date === addDaysIso(target.date, -1) ||
        s.date === addDaysIso(target.date, 1)
      );
      const conflicts = findConflicts(target.date, newStart, newEnd, nearby, jobsById, target.id);
      if (conflicts.length > 0) {
        skippedConflictDates.push(target.date);
        continue;
      }
    }

    if (patch.jobId != null) {
      target.jobId = patch.jobId;
      target.hourlyRateSnapshot = patch.hourlyRateSnapshot ?? target.hourlyRateSnapshot;
    }
    if (patch.timeRange) {
      target.startMinuteOfDay = newStart;
      target.endMinuteOfDay = newEnd;
    }
    if (patch.multiplier != null) target.multiplier = patch.multiplier;
    if (patch.bonusAmount != null) target.bonusAmount = patch.bonusAmount;
    if (patch.note != null) target.note = patch.note;
    if (patch.alarmChanged) target.alarmMinuteOfDay = patch.alarmMinuteOfDay;
    updatedCount += 1;
    updatedIds.push(target.id);
  }

  return { updatedCount, skippedConflictDates, updatedIds };
}

function foldAscii(str) {
  return String(str || '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd')
    .replace(/Đ/g, 'D')
    .toLowerCase();
}

function parseTokenMinute(hourStr, minStr) {
  const h = Number(hourStr);
  const m = minStr ? Number(minStr) : 0;
  if (!Number.isInteger(h) || h < 0 || h > 23 || !Number.isInteger(m) || m < 0 || m > 59) return null;
  return h * 60 + m;
}

function detectWeekdayFromLine(foldedLine) {
  if (/(chu nhat|\bcn\b|\bsun\b|\bsunday\b)/.test(foldedLine)) return 7;
  const match = foldedLine.match(/(?:thu\s*|\bt\s*)([2-7])\b/);
  if (match) return Number(match[1]) - 1;
  if (/\bmon(?:day)?\b/.test(foldedLine)) return 1;
  if (/\btue(?:sday)?\b/.test(foldedLine)) return 2;
  if (/\bwed(?:nesday)?\b/.test(foldedLine)) return 3;
  if (/\bthu(?:rsday)?\b/.test(foldedLine)) return 4;
  if (/\bfri(?:day)?\b/.test(foldedLine)) return 5;
  if (/\bsat(?:urday)?\b/.test(foldedLine)) return 6;
  return null;
}

function resolveDateToken(dayStr, monthStr, yearStr, anchorMondayIso) {
  const d = Number(dayStr);
  const m = Number(monthStr);
  const anchorYear = Number(anchorMondayIso.slice(0, 4));
  let y = yearStr ? Number(yearStr) : anchorYear;
  if (y < 100) y += 2000;
  if (m < 1 || m > 12 || d < 1 || d > 31) return null;
  const candidate = new Date(y, m - 1, d);
  if (candidate.getMonth() !== m - 1 || candidate.getDate() !== d) return null;
  return toLocalIsoDate(candidate);
}

export function parseScheduleText(rawText, anchorMondayIso) {
  const lines = String(rawText || '')
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter(Boolean);
  if (lines.length === 0) return { items: [], looksLikeSchoolSchedule: false };

  const foldedAll = foldAscii(lines.join(' '));
  const looksLikeSchoolSchedule =
    foldedAll.includes('tiet:') ||
    foldedAll.includes('phong:') ||
    foldedAll.includes('lms') ||
    foldedAll.includes('thoi khoa bieu');

  const timeRangeRegex = /(\d{1,2})\s*[:hg]\s*(\d{0,2})\s*(?:-|–|—|->|đến|den|to)\s*(\d{1,2})\s*(?:[:hg])?\s*(\d{0,2})/gi;
  const dateRegex = /(?<!\d)(\d{1,2})[/.\-](\d{1,2})(?:[/.\-](\d{2,4}))?(?!\d)/;

  const items = [];
  let activeDate = anchorMondayIso;
  let lastSubjectOrRoom = '';
  let seq = 1;

  for (const line of lines) {
    const folded = foldAscii(line);
    const dMatch = line.match(dateRegex);
    if (dMatch) {
      const resolved = resolveDateToken(dMatch[1], dMatch[2], dMatch[3], anchorMondayIso);
      if (resolved) activeDate = resolved;
    } else {
      const dow = detectWeekdayFromLine(folded);
      if (dow != null) {
        activeDate = addDaysIso(anchorMondayIso, dow - 1);
      }
    }

    const matches = [...line.matchAll(timeRangeRegex)];
    if (matches.length === 0) {
      if (!/^(tiet|phong|lms|de cuong|stt|ca|mon|tue|wed|thu|fri|sat|sun)/i.test(folded) && line.length >= 3 && line.length <= 60) {
        lastSubjectOrRoom = line;
      }
      continue;
    }

    for (const m of matches) {
      const startMin = parseTokenMinute(m[1], m[2]);
      const endRaw = parseTokenMinute(m[3], m[4]);
      if (startMin == null || endRaw == null) continue;
      const endMin = endRaw <= startMin ? endRaw + 1440 : endRaw;
      const remainder = line
        .replace(m[0], '')
        .replace(dateRegex, '')
        .replace(/^[:\-–,\s]+|[:\-–,\s]+$/g, '')
        .trim();
      const note = remainder || lastSubjectOrRoom;
      items.push({
        tempId: seq++,
        date: activeDate,
        startMinuteOfDay: startMin,
        endMinuteOfDay: endMin,
        note,
        isSchoolLike: looksLikeSchoolSchedule
      });
    }
  }

  return { items, looksLikeSchoolSchedule };
}

function pad2(n) {
  return String(n).padStart(2, '0');
}

function formatIcsDateTimeLocal(dateStr, minuteOfDay) {
  const dayOffset = Math.floor(minuteOfDay / 1440);
  const actualDate = dayOffset > 0 ? addDaysIso(dateStr, dayOffset) : dateStr;
  const m = ((minuteOfDay % 1440) + 1440) % 1440;
  const hh = Math.floor(m / 60);
  const mm = m % 60;
  return `${actualDate.replace(/-/g, '')}T${pad2(hh)}${pad2(mm)}00`;
}

export function generateShiftIcs(shifts, jobsById) {
  const safeShifts = Array.isArray(shifts) ? shifts : [];
  const lines = [
    'BEGIN:VCALENDAR',
    'VERSION:2.0',
    'PRODID:-//WorkPay Offline//PWA v1.8//VI',
    'CALSCALE:GREGORIAN',
    'METHOD:PUBLISH'
  ];

  const stamp = new Date().toISOString().replace(/[-:]/g, '').replace(/\.\d+Z$/, 'Z');

  for (const s of safeShifts) {
    const job = jobsById[s.jobId];
    const title = job ? job.name : 'Ca làm WorkPay';
    const dtStart = formatIcsDateTimeLocal(s.date, s.startMinuteOfDay);
    const dtEnd = formatIcsDateTimeLocal(s.date, s.endMinuteOfDay);
    const descParts = [];
    if (s.note) descParts.push(s.note);
    if (job && job.isPaid) descParts.push(`Thu nhập dự kiến: ${formatVnd(calculateShiftPay(s))}`);

    lines.push('BEGIN:VEVENT');
    lines.push(`UID:workpay-${s.id}-${s.date}@workpay.offline`);
    lines.push(`DTSTAMP:${stamp}`);
    lines.push(`DTSTART:${dtStart}`);
    lines.push(`DTEND:${dtEnd}`);
    lines.push(`SUMMARY:${title.replace(/[\r\n,;]/g, ' ')}`);
    if (descParts.length > 0) {
      lines.push(`DESCRIPTION:${descParts.join(' | ').replace(/[\r\n]/g, ' ')}`);
    }

    if (s.alarmMinuteOfDay != null) {
      const lead = (((s.startMinuteOfDay - s.alarmMinuteOfDay) % 1440) + 1440) % 1440;
      lines.push('BEGIN:VALARM');
      lines.push(`TRIGGER:-PT${lead}M`);
      lines.push('ACTION:DISPLAY');
      lines.push(`DESCRIPTION:Nhắc lịch ${title}`);
      lines.push('END:VALARM');
    }

    lines.push('END:VEVENT');
  }

  lines.push('END:VCALENDAR');
  return lines.join('\r\n');
}

export function serializeBackup(payload) {
  return JSON.stringify(
    {
      schemaVersion: CURRENT_SCHEMA_VERSION,
      exportedAtEpochMillis: payload.exportedAtEpochMillis || Date.now(),
      jobs: payload.jobs,
      shifts: payload.shifts,
      monthlyAdjustments: payload.monthlyAdjustments || [],
      shiftTemplates: payload.shiftTemplates || []
    },
    null,
    2
  );
}

export function deserializeBackup(jsonString) {
  let root;
  try {
    root = JSON.parse(jsonString);
  } catch {
    throw new Error('File JSON không hợp lệ.');
  }

  const version = Number(root.schemaVersion);
  if (version !== 1 && version !== 2 && version !== 3) {
    throw new Error(`Phiên bản sao lưu không tương thích (schemaVersion=${version}).`);
  }
  if (!Array.isArray(root.jobs) || !Array.isArray(root.shifts)) {
    throw new Error('Thiếu danh sách jobs hoặc shifts trong file sao lưu.');
  }

  const jobIds = new Set();
  const jobs = root.jobs.map((j) => {
    const id = Number(j.id);
    if (!(id > 0) || jobIds.has(id)) throw new Error(`ID công việc không hợp lệ: ${j.id}`);
    jobIds.add(id);
    const isPaid = j.isPaid !== false;
    return {
      id,
      name: String(j.name || '').trim(),
      hourlyRate: isPaid ? Math.max(0, Number(j.hourlyRate) || 0) : 0,
      colorHex: String(j.colorHex || '#0A6B4C'),
      isPaid,
      isActive: j.isActive !== false,
      allowanceAmount: isPaid ? Math.max(0, Number(j.allowanceAmount) || 0) : 0,
      allowanceStartMinute: j.allowanceStartMinute != null
        ? Math.max(0, Math.min(1439, Number(j.allowanceStartMinute)))
        : null,
      allowanceEndMinute: j.allowanceEndMinute != null
        ? Math.max(0, Math.min(1440, Number(j.allowanceEndMinute)))
        : null,
      defaultAlarmLeadMinutes: sanitizeAlarmLeadMinutes(j.defaultAlarmLeadMinutes)
    };
  });

  const shifts = root.shifts.map((s) => {
    const jobId = Number(s.jobId);
    if (!jobIds.has(jobId)) throw new Error(`Ca làm tham chiếu jobId=${jobId} không tồn tại.`);
    const startMin = Number(s.startMinuteOfDay);
    const endMin = Number(s.endMinuteOfDay);
    if (!(startMin >= 0 && startMin <= 1439 && endMin > startMin && endMin <= 2879)) {
      throw new Error('Khung giờ ca làm không hợp lệ.');
    }
    const alarmMin = s.alarmMinuteOfDay != null && Number.isFinite(Number(s.alarmMinuteOfDay))
      ? Math.max(0, Math.min(1439, Number(s.alarmMinuteOfDay)))
      : null;
    return {
      id: Number(s.id),
      jobId,
      date: String(s.date),
      startMinuteOfDay: startMin,
      endMinuteOfDay: endMin,
      hourlyRateSnapshot: Math.max(0, Number(s.hourlyRateSnapshot) || 0),
      multiplier: Math.max(0.1, Number(s.multiplier) || 1.0),
      bonusAmount: Math.max(0, Number(s.bonusAmount) || 0),
      status: s.status === 'COMPLETED' ? 'COMPLETED' : 'PLANNED',
      note: String(s.note || ''),
      alarmMinuteOfDay: alarmMin
    };
  });

  const monthlyAdjustments = (Array.isArray(root.monthlyAdjustments) ? root.monthlyAdjustments : []).map((a) => {
    const jobId = Number(a.jobId);
    if (!jobIds.has(jobId)) throw new Error(`Khoản điều chỉnh tham chiếu jobId=${jobId} không tồn tại.`);
    return {
      id: Number(a.id),
      jobId,
      yearMonth: String(a.yearMonth),
      title: String(a.title || '').trim(),
      amount: Number(a.amount) || 0
    };
  });

  const shiftTemplates = (Array.isArray(root.shiftTemplates) ? root.shiftTemplates : []).map((t) => {
    const jobId = Number(t.jobId);
    if (!jobIds.has(jobId)) throw new Error(`Ca mẫu tham chiếu jobId=${jobId} không tồn tại.`);
    return {
      id: Number(t.id),
      jobId,
      name: String(t.name || '').trim(),
      startMinuteOfDay: Number(t.startMinuteOfDay),
      endMinuteOfDay: Number(t.endMinuteOfDay),
      defaultAllowance: Math.max(0, Number(t.defaultAllowance) || 0),
      alarmLeadMinutes: sanitizeAlarmLeadMinutes(t.alarmLeadMinutes),
      disableAlarm: Boolean(t.disableAlarm)
    };
  });

  return {
    schemaVersion: version,
    exportedAtEpochMillis: Number(root.exportedAtEpochMillis) || 0,
    jobs,
    shifts,
    monthlyAdjustments,
    shiftTemplates
  };
}

function escapeCsvText(raw) {
  const str = String(raw ?? '');
  if (!str) return '';
  const first = str[0];
  const safe = (first === '=' || first === '+' || first === '-' || first === '@') ? `'${str}` : str;
  if (safe.includes(',') || safe.includes('"') || safe.includes('\n') || safe.includes('\r') || safe.startsWith("'")) {
    return `"${safe.replace(/"/g, '""')}"`;
  }
  return safe;
}

export function generateMonthlyCsv(yearMonth, jobs, shifts, adjustments) {
  const paidById = Object.fromEntries(jobs.filter((j) => j.isPaid).map((j) => [j.id, j]));
  const monthPrefix = `${yearMonth}-`;
  const completedShifts = shifts
    .filter((s) => s.status === 'COMPLETED' && s.date.startsWith(monthPrefix) && paidById[s.jobId])
    .sort((a, b) => (a.date === b.date ? a.startMinuteOfDay - b.startMinuteOfDay : a.date.localeCompare(b.date)));

  const report = calculateMonthlyReport(yearMonth, jobs, shifts, adjustments);
  const rows = [
    ['Loại dòng', 'Ngày / Tháng', 'Công việc', 'Giờ vào', 'Giờ ra', 'Số giờ', 'Đơn giá (VNĐ/h)', 'Hệ số OT', 'Lương ca (VNĐ)', 'Thưởng / Điều chỉnh (VNĐ)', 'Thành tiền (VNĐ)', 'Ghi chú']
  ];

  for (const s of completedShifts) {
    const base = calculateBaseAndOtPay(s.startMinuteOfDay, s.endMinuteOfDay, s.hourlyRateSnapshot, s.multiplier);
    const total = base + (Number(s.bonusAmount) || 0);
    const hours = ((s.endMinuteOfDay - s.startMinuteOfDay) / 60).toFixed(2);
    rows.push([
      'Ca làm',
      s.date,
      escapeCsvText(paidById[s.jobId].name),
      formatMinuteOfDay(s.startMinuteOfDay),
      formatMinuteOfDay(s.endMinuteOfDay),
      hours,
      String(s.hourlyRateSnapshot),
      String(s.multiplier),
      String(base),
      String(s.bonusAmount || 0),
      String(total),
      escapeCsvText(s.note || '')
    ]);
  }

  for (const a of adjustments.filter((x) => x.yearMonth === yearMonth && paidById[x.jobId])) {
    rows.push([
      'Thưởng/Trừ tháng',
      a.yearMonth,
      escapeCsvText(paidById[a.jobId].name),
      '', '', '0.00', '0', '1.0', '0',
      String(a.amount),
      String(a.amount),
      escapeCsvText(a.title)
    ]);
  }

  for (const sum of report.jobSummaries) {
    rows.push([
      'Tổng theo công việc',
      yearMonth,
      escapeCsvText(sum.job.name),
      '', '', (sum.totalMinutes / 60).toFixed(2),
      String(sum.job.hourlyRate), '',
      String(sum.baseAndOtPay),
      String(sum.totalShiftBonus + sum.totalAdjustments),
      String(sum.netPay),
      `${sum.completedShiftCount} ca đã chốt`
    ]);
  }

  rows.push([
    'TỔNG THU NHẬP GỘP',
    yearMonth,
    'Tất cả công việc',
    '', '', (report.totalMinutes / 60).toFixed(2),
    '', '', '', '',
    String(report.totalGrossIncome),
    `${report.totalCompletedShifts} ca hoàn tất`
  ]);

  return '\uFEFF' + rows.map((r) => r.join(',')).join('\r\n');
}
