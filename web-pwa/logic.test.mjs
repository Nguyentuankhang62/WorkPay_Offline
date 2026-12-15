import test from 'node:test';
import assert from 'node:assert/strict';
import {
  calculateBaseAndOtPay,
  calculateMonthlyReport,
  computeAutoAllowance,
  deserializeBackup,
  findConflicts,
  formatVnd,
  generateMonthlyCsv,
  generateWeeklyDates,
  serializeBackup
} from './logic.js';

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

test('backup JSON tuong thich v1 va v2, CSV co UTF-8 BOM va chan formula', () => {
  const payload = {
    schemaVersion: 2,
    exportedAtEpochMillis: 1000,
    jobs: [{ id: 1, name: 'Cafe', hourlyRate: 25000, colorHex: '#0A6B4C', isPaid: true, isActive: true, allowanceAmount: 20000, allowanceStartMinute: 300, allowanceEndMinute: 720 }],
    shifts: [{ id: 1, jobId: 1, date: '2026-12-10', startMinuteOfDay: 420, endMinuteOfDay: 660, hourlyRateSnapshot: 25000, multiplier: 1, bonusAmount: 0, status: 'COMPLETED', note: '=1+1' }],
    monthlyAdjustments: [],
    shiftTemplates: []
  };
  const json = serializeBackup(payload);
  const restored = deserializeBackup(json);
  assert.equal(restored.jobs[0].allowanceAmount, 20000);

  const csv = generateMonthlyCsv('2026-12', payload.jobs, payload.shifts, []);
  assert.ok(csv.startsWith('\uFEFF'));
  assert.ok(csv.includes('"\'=1+1"'));
  assert.equal(generateWeeklyDates('2026-12-07', new Set([1, 3]), 2).length, 4);
});

test('calculateMonthlyReport chiu duoc du lieu thieu hoac null cua adjustments va shiftTemplates', () => {
  const jobs = [{ id: 1, name: 'Cafe', hourlyRate: 25000, isPaid: true, isActive: true }];
  const report = calculateMonthlyReport('2026-12', jobs, undefined, undefined, null);
  assert.equal(report.totalGrossIncome, 0);
  assert.equal(report.jobSummaries.length, 1);
});

test('deserializeBackup ho tro ca schemaVersion 3 tu Android', () => {
  const v3Json = JSON.stringify({
    schemaVersion: 3,
    exportedAtEpochMillis: 1765450000000,
    jobs: [{ id: 1, name: 'Cafe', hourlyRate: 30000, colorHex: '#0A6B4C', isPaid: true, isActive: true, defaultAlarmLeadMinutes: 45 }],
    shifts: [{ id: 10, jobId: 1, date: '2026-12-15', startMinuteOfDay: 480, endMinuteOfDay: 720, hourlyRateSnapshot: 30000, multiplier: 1.0, bonusAmount: 0, status: 'COMPLETED', note: '', alarmMinuteOfDay: 435 }],
    monthlyAdjustments: [],
    shiftTemplates: []
  });
  const restored = deserializeBackup(v3Json);
  assert.equal(restored.schemaVersion, 3);
  assert.equal(restored.jobs.length, 1);
  assert.equal(restored.shifts.length, 1);
});
