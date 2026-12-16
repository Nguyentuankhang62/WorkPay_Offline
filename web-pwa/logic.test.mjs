import test from 'node:test';
import assert from 'node:assert/strict';
import {
  applyRecurringSyncPatch,
  calculateBaseAndOtPay,
  calculateMonthlyReport,
  computeAlarmMinuteOfDay,
  computeAutoAllowance,
  computeShiftEditPatch,
  deserializeBackup,
  findConflicts,
  findMatchingFuturePlannedShifts,
  formatVnd,
  generateMonthlyCsv,
  generateShiftIcs,
  generateWeeklyDates,
  isPreviousDayAlarm,
  parseScheduleText,
  serializeBackup
} from './logic.js';
import { generateMonthlyXlsxBytes } from './xlsx.js';

test('calculateBaseAndOtPay va formatVnd tinh chuan phut le va so am', () => {
  assert.equal(calculateBaseAndOtPay(480, 527, 25000, 1.0), 19583);
  assert.equal(formatVnd(-100000), '-100.000 đ');
});

test('findConflicts phat hien trung lich qua nua dem qua ranh gioi thang', () => {
  const jobsById = { 1: { id: 1, name: 'Cafe' }, 2: { id: 2, name: 'Đi chơi' } };
  const prevNight = [{
    id: 5, jobId: 2, date: '2026-11-30',
    startMinuteOfDay: 1260, endMinuteOfDay: 1530, status: 'PLANNED'
  }];
  const hits = findConflicts('2026-12-01', 60, 360, prevNight, jobsById);
  assert.equal(hits.length, 1);
  assert.equal(hits[0].conflictingJobName, 'Đi chơi');
});

test('calculateMonthlyReport thong ke ca mau, ca tu dien va luong du kien', () => {
  const jobs = [{
    id: 1, name: 'Phục vụ', hourlyRate: 25000, colorHex: '#0A6B4C',
    isPaid: true, isActive: true, allowanceAmount: 20000, allowanceStartMinute: 300, allowanceEndMinute: 720
  }];
  const templates = [{ id: 1, jobId: 1, name: 'Ca sáng', startMinuteOfDay: 420, endMinuteOfDay: 840 }];
  const shifts = [
    { id: 1, jobId: 1, date: '2026-12-01', startMinuteOfDay: 420, endMinuteOfDay: 840, hourlyRateSnapshot: 25000, multiplier: 1.0, bonusAmount: 20000, status: 'COMPLETED' },
    { id: 2, jobId: 1, date: '2026-12-02', startMinuteOfDay: 900, endMinuteOfDay: 1140, hourlyRateSnapshot: 25000, multiplier: 1.0, bonusAmount: 0, status: 'COMPLETED' },
    { id: 3, jobId: 1, date: '2026-12-13', startMinuteOfDay: 420, endMinuteOfDay: 840, hourlyRateSnapshot: 25000, multiplier: 1.0, bonusAmount: 0, status: 'PLANNED' }
  ];
  const report = calculateMonthlyReport('2026-12', jobs, shifts, [], templates);
  assert.equal(report.totalGrossIncome, 295000);
  assert.equal(report.totalProjectedIncome, 490000);
  assert.equal(report.totalTemplateMatches, 1);
  assert.equal(report.totalCustomShifts, 1);
  assert.equal(computeAutoAllowance(jobs[0], 420), 20000);
});

test('backup JSON tuong thich v1, v2, v3 va CSV co UTF-8 BOM', () => {
  const payload = {
    schemaVersion: 3,
    exportedAtEpochMillis: 1000,
    jobs: [{ id: 1, name: 'Cafe', hourlyRate: 25000, colorHex: '#0A6B4C', isPaid: true, isActive: true, allowanceAmount: 20000, allowanceStartMinute: 300, allowanceEndMinute: 720, defaultAlarmLeadMinutes: 45 }],
    shifts: [{ id: 1, jobId: 1, date: '2026-12-10', startMinuteOfDay: 420, endMinuteOfDay: 660, hourlyRateSnapshot: 25000, multiplier: 1, bonusAmount: 0, status: 'COMPLETED', note: '=1+1', alarmMinuteOfDay: 375 }],
    monthlyAdjustments: [],
    shiftTemplates: [{ id: 1, jobId: 1, name: 'Ca sáng', startMinuteOfDay: 420, endMinuteOfDay: 840, defaultAllowance: 20000, alarmLeadMinutes: 30, disableAlarm: false }]
  };
  const json = serializeBackup(payload);
  const restored = deserializeBackup(json);
  assert.equal(restored.jobs[0].defaultAlarmLeadMinutes, 45);
  assert.equal(restored.shifts[0].alarmMinuteOfDay, 375);
  assert.equal(restored.shiftTemplates[0].alarmLeadMinutes, 30);

  const csv = generateMonthlyCsv('2026-12', payload.jobs, payload.shifts, []);
  assert.ok(csv.startsWith('\uFEFF'));
  assert.ok(csv.includes('"\'=1+1"'));
  assert.equal(generateWeeklyDates('2026-12-07', new Set([1, 3]), 2).length, 4);
});

test('tinh gio bao thuc qua nua dem va dong bo ca lap lai', () => {
  const alarmEarly = computeAlarmMinuteOfDay(20, 45);
  assert.equal(alarmEarly, 1415);
  assert.equal(isPreviousDayAlarm(20, alarmEarly), true);

  const orig = {
    id: 1, jobId: 1, date: '2026-12-16', startMinuteOfDay: 420, endMinuteOfDay: 840,
    hourlyRateSnapshot: 28000, multiplier: 1.0, bonusAmount: 15000, status: 'PLANNED', note: '', alarmMinuteOfDay: 375
  };
  const nextWed = { ...orig, id: 2, date: '2026-12-23' };
  const nextFri = { ...orig, id: 3, date: '2026-12-25' };
  const blocker = { id: 4, jobId: 2, date: '2026-12-25', startMinuteOfDay: 840, endMinuteOfDay: 960, status: 'PLANNED' };
  const candidates = findMatchingFuturePlannedShifts(orig, [orig, nextWed, nextFri, blocker], '2026-12-16');
  assert.equal(candidates.length, 2);
  assert.equal(candidates[0].sameDayOfWeekAsOriginal, true);
  assert.equal(candidates[1].sameDayOfWeekAsOriginal, false);

  const patch = computeShiftEditPatch(orig, {
    jobId: 1, hourlyRateSnapshot: 28000, startMinuteOfDay: 420, endMinuteOfDay: 900,
    multiplier: 1.0, bonusAmount: 15000, note: 'Đổi giờ', alarmMinuteOfDay: 360
  });
  const jobsById = { 1: { id: 1, name: 'Cafe' }, 2: { id: 2, name: 'Lịch học' } };
  const res = applyRecurringSyncPatch([nextWed, nextFri], patch, [orig, nextWed, nextFri, blocker], jobsById);
  assert.equal(res.updatedCount, 1);
  assert.deepEqual(res.skippedConflictDates, ['2026-12-25']);
  assert.equal(nextWed.alarmMinuteOfDay, 360);
});

test('parseScheduleText va xuat .ics / .xlsx hoat dong chuan offline', () => {
  const parsed = parseScheduleText(
    'Thứ 2 14/12: 14h-21h Phục vụ Cafe\nThứ 4: 06:45 - 09:15 Lập trình Web',
    '2026-12-14'
  );
  assert.equal(parsed.items.length, 2);
  assert.equal(parsed.items[0].date, '2026-12-14');
  assert.equal(parsed.items[0].startMinuteOfDay, 840);
  assert.equal(parsed.items[1].date, '2026-12-16');

  const jobs = [{ id: 1, name: 'Cafe', hourlyRate: 30000, isPaid: true, isActive: true }];
  const shifts = [{
    id: 1, jobId: 1, date: '2026-12-16', startMinuteOfDay: 420, endMinuteOfDay: 840,
    hourlyRateSnapshot: 30000, multiplier: 1.0, bonusAmount: 20000, status: 'COMPLETED', note: 'Ca mẫu', alarmMinuteOfDay: 375
  }];
  const ics = generateShiftIcs(shifts, { 1: jobs[0] });
  assert.ok(ics.includes('BEGIN:VCALENDAR'));
  assert.ok(ics.includes('TRIGGER:-PT45M'));

  const xlsxBytes = generateMonthlyXlsxBytes('2026-12', jobs, shifts, [], [], '2026-12-16');
  assert.equal(xlsxBytes[0], 0x50); // 'P'
  assert.equal(xlsxBytes[1], 0x4b); // 'K'
  const latin1 = Buffer.from(xlsxBytes).toString('utf8');
  assert.ok(latin1.includes('xl/worksheets/sheet1.xml'));
  assert.ok(latin1.includes('SUM('));
});
