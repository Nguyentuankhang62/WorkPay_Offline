import {
  CURRENT_SCHEMA_VERSION,
  addDaysIso,
  applyRecurringSyncPatch,
  calculateBaseAndOtPay,
  calculateMonthlyReport,
  calculateShiftPay,
  computeAlarmMinuteOfDay,
  computeAutoAllowance,
  computeShiftEditPatch,
  dayOfWeekIso,
  deserializeBackup,
  findConflicts,
  findMatchingFuturePlannedShifts,
  formatCyclePeriod,
  formatDurationMinutes,
  formatMinuteOfDay,
  formatTimeRange,
  formatVnd,
  formatVietnameseDate,
  generateMonthlyCsv,
  generateShiftIcs,
  generateWeeklyDates,
  isPreviousDayAlarm,
  resolveEffectiveAlarmLead,
  resolveEffectiveAllowance,
  sanitizeAlarmLeadMinutes,
  serializeBackup,
  shortDayOfWeekVi,
  toLocalIsoDate
} from "./logic.js";
import { loadAppData, saveAppData } from "./db.js";
import { iconSvg } from "./icons.js";
import { generateMonthlyXlsxBytes } from "./xlsx.js";
import { openScheduleScanModal, openWallpaperStudioModal } from "./wallpaper.js";

const JOB_COLORS = [
  "#0A6B4C",
  "#1D4ED8",
  "#D97706",
  "#7C3AED",
  "#DC2626",
  "#0284C7",
  "#4F46E5",
  "#475569"
];

const ACCENT_PRESETS = [
  { id: "emerald", label: "Ngọc lục", hex: "#0A6B4C" },
  { id: "ocean", label: "Xanh dương", hex: "#1D4ED8" },
  { id: "purple", label: "Tím hoàng gia", hex: "#6D28D9" },
  { id: "amber", label: "Cam hổ phách", hex: "#B45309" },
  { id: "rose", label: "Hồng san hô", hex: "#BE185D" },
  { id: "slate", label: "Xám tối giản", hex: "#334155" }
];

const TIME_PRESETS = [360, 420, 480, 720, 840, 1020, 1080, 1260];

function createDefaultState() {
  return {
    schemaVersion: CURRENT_SCHEMA_VERSION,
    jobs: [
      {
        id: 1,
        name: "Phục vụ Cafe",
        hourlyRate: 28000,
        colorHex: "#0A6B4C",
        isPaid: true,
        isActive: true,
        allowanceStartMinute: 360,
        allowanceEndMinute: 720,
        allowanceAmount: 15000,
        defaultAlarmLeadMinutes: 45
      },
      {
        id: 2,
        name: "Lịch học",
        hourlyRate: 0,
        colorHex: "#1D4ED8",
        isPaid: false,
        isActive: true,
        allowanceStartMinute: null,
        allowanceEndMinute: null,
        allowanceAmount: 0,
        defaultAlarmLeadMinutes: 45
      },
      {
        id: 3,
        name: "Lịch cá nhân",
        hourlyRate: 0,
        colorHex: "#475569",
        isPaid: false,
        isActive: true,
        allowanceStartMinute: null,
        allowanceEndMinute: null,
        allowanceAmount: 0,
        defaultAlarmLeadMinutes: null
      }
    ],
    shifts: [],
    adjustments: [],
    shiftTemplates: [
      {
        id: 1,
        name: "Ca 1 sáng",
        jobId: 1,
        startMinuteOfDay: 420,
        endMinuteOfDay: 840,
        defaultAllowance: 15000,
        alarmLeadMinutes: 45,
        disableAlarm: false
      }
    ],
    settings: {
      theme: "system",
      accent: "emerald",
      iconStyle: "rounded",
      widgetBgColor: "DARK_GLASS",
      widgetOpacityPercent: 60,
      wallCenterXRatio: 0.5,
      wallTopRatio: 0.45,
      wallWidthFraction: 0.92,
      wallShowToday: true,
      payrollPinHash: null,
      browserRemindersEnabled: false
    }
  };
}

let todayIso = toLocalIsoDate(new Date());

const ui = {
  tab: "today",
  scheduleMode: "week",
  selectedDate: todayIso,
  payrollMonth: todayIso.slice(0, 7),
  exportMonth: todayIso.slice(0, 7),
  showInactiveJobs: false,
  payrollUnlocked: false,
  pinBuffer: "",
  pinError: ""
};

let state = createDefaultState();
let toastTimer = null;
let lastNotifiedShiftKey = "";

function icon(name, size = 18) {
  const style = (state.settings && state.settings.iconStyle) || "rounded";
  return iconSvg(name, style, size);
}

function nextId(items) {
  let maxId = 0;
  for (const item of items) {
    if (typeof item.id === "number" && item.id > maxId) maxId = item.id;
  }
  return maxId + 1;
}

function escapeHtml(str) {
  return String(str ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function showToast(message) {
  const el = document.getElementById("toast");
  if (!el) return;
  el.textContent = message;
  el.classList.remove("hidden");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    el.classList.add("hidden");
  }, 2800);
}

async function hashPin(pin) {
  const clean = String(pin || "").trim();
  const salt = "WorkPayOfflinePinV1:";
  if (typeof crypto !== "undefined" && crypto.subtle) {
    const buf = new TextEncoder().encode(salt + clean);
    const digest = await crypto.subtle.digest("SHA-256", buf);
    return Array.from(new Uint8Array(digest))
      .map((b) => b.toString(16).padStart(2, "0"))
      .join("");
  }
  let h = 2166136261;
  for (let i = 0; i < clean.length; i++) {
    h ^= clean.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return "fnv-" + (h >>> 0).toString(16);
}

function resolveThemeMode(mode) {
  if (mode === "dark") return "dark";
  if (mode === "light") return "light";
  return window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches
    ? "dark"
    : "light";
}

function normalizeAccentId(accent) {
  if (accent === "indigo") return "ocean";
  if (accent === "teal") return "slate";
  return ACCENT_PRESETS.some((p) => p.id === accent) ? accent : "emerald";
}

function applyTheme() {
  const settings = state.settings || {};
  const mode = settings.theme || "system";
  const resolved = resolveThemeMode(mode);
  const accent = normalizeAccentId(settings.accent || "emerald");

  document.documentElement.setAttribute("data-theme", mode);
  document.documentElement.setAttribute("data-resolved-theme", resolved);
  document.documentElement.setAttribute("data-accent", accent);

  const metaTheme = document.querySelector('meta[name="theme-color"]');
  if (metaTheme) {
    const preset = ACCENT_PRESETS.find((p) => p.id === accent);
    metaTheme.setAttribute("content", resolved === "dark" ? "#0e1311" : (preset ? preset.hex : "#0A6B4C"));
  }

  document.querySelectorAll(".nav-icon[data-icon]").forEach((el) => {
    el.innerHTML = icon(el.getAttribute("data-icon"), 20);
  });
}

async function persistAndRender() {
  await saveAppData(state);
  render();
}

function getJobsMap() {
  return new Map(state.jobs.map((j) => [j.id, j]));
}

function getShiftsForDate(dateStr) {
  return state.shifts
    .filter((s) => s.date === dateStr)
    .sort((a, b) => a.startMinuteOfDay - b.startMinuteOfDay);
}

function getMondayOfWeek(dateStr) {
  return addDaysIso(dateStr, -(dayOfWeekIso(dateStr) - 1));
}

function shiftMonth(yearMonth, delta) {
  const [y, m] = yearMonth.split("-").map(Number);
  const d = new Date(y, m - 1 + delta, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
}

function formatMonthTitle(yearMonth) {
  const [y, m] = yearMonth.split("-");
  return `Tháng ${m}/${y}`;
}

function minuteToTimeInput(minute) {
  const m = ((minute % 1440) + 1440) % 1440;
  return `${String(Math.floor(m / 60)).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}`;
}

function timeInputToMinute(val) {
  if (!val || !val.includes(":")) return null;
  const [h, m] = val.split(":").map(Number);
  if (!Number.isInteger(h) || !Number.isInteger(m)) return null;
  return Math.max(0, Math.min(1439, h * 60 + m));
}

function downloadBlob(filename, data, mimeType) {
  const blob = data instanceof Blob ? data : new Blob([data], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function closeModal() {
  const root = document.getElementById("modal-root");
  if (root) root.innerHTML = "";
}

function renderShiftCard(shift, jobsMap) {
  const job = jobsMap.get(shift.jobId);
  const jobName = job ? job.name : "Công việc đã xóa";
  const jobColor = job ? job.colorHex : "#475569";
  const isPlanned = shift.status === "PLANNED";
  const isPaidJob = job ? job.isPaid : (shift.hourlyRateSnapshot > 0 || shift.bonusAmount > 0);
  const duration = formatDurationMinutes(Math.max(0, shift.endMinuteOfDay - shift.startMinuteOfDay));
  const payText = isPaidJob ? formatVnd(calculateShiftPay(shift)) : "Lịch cá nhân";
  const alarmText = shift.alarmMinuteOfDay != null
    ? `${formatMinuteOfDay(shift.alarmMinuteOfDay)}${isPreviousDayAlarm(shift.startMinuteOfDay, shift.alarmMinuteOfDay) ? " hôm trước" : ""}`
    : null;

  return `
    <div class="shift-card ${isPlanned ? "planned" : "completed"}" style="--job-color: ${escapeHtml(jobColor)}" data-action="edit-shift" data-id="${shift.id}">
      <div class="row-between">
        <div class="row" style="min-width:0;">
          <span class="shift-job-dot"></span>
          <strong style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${escapeHtml(jobName)}</strong>
        </div>
        <span class="badge ${isPlanned ? "badge-planned" : "badge-completed"}">
          ${icon(isPlanned ? "clock" : "checkCircle", 12)} ${isPlanned ? "Dự kiến" : "Đã chốt"}
        </span>
      </div>

      <div class="row-between wrap">
        <div class="row wrap" style="gap:6px;">
          <span class="pill-meta">${icon("clock", 13)} ${escapeHtml(formatTimeRange(shift.startMinuteOfDay, shift.endMinuteOfDay))} · ${escapeHtml(duration)}</span>
          ${shift.multiplier && shift.multiplier !== 1 ? `<span class="pill-meta">${shift.multiplier}x</span>` : ""}
          ${shift.bonusAmount > 0 ? `<span class="pill-meta">${icon("sparkles", 12)} +${escapeHtml(formatVnd(shift.bonusAmount))}</span>` : ""}
          ${alarmText ? `<button class="pill-meta pill-alarm" type="button" data-action="export-shift-ics" data-id="${shift.id}" title="Tải nhắc lịch .ics">${icon("alarm", 12)} ${escapeHtml(alarmText)}</button>` : ""}
        </div>
        <div class="row">
          <strong class="tabular" style="font-size:14.5px;">${escapeHtml(payText)}</strong>
          ${isPlanned ? `<button class="btn btn-primary btn-sm" data-action="complete-shift-prompt" data-id="${shift.id}" type="button">${icon("check", 14)} Chốt ca</button>` : ""}
        </div>
      </div>

      ${shift.note ? `<div class="muted" style="font-size:12.5px;">Ghi chú: ${escapeHtml(shift.note)}</div>` : ""}
    </div>
  `;
}

function renderTodayTab(jobsMap) {
  todayIso = toLocalIsoDate(new Date());
  const todayShifts = getShiftsForDate(todayIso);
  const tomorrowIso = addDaysIso(todayIso, 1);
  const tomorrowShifts = getShiftsForDate(tomorrowIso);

  let todayEarned = 0;
  let todayPlannedPay = 0;
  let completedPaid = 0;
  let totalPaid = 0;
  let workedMin = 0;

  for (const s of todayShifts) {
    const job = jobsMap.get(s.jobId);
    const isPaid = job ? job.isPaid : s.hourlyRateSnapshot > 0;
    const dur = Math.max(0, s.endMinuteOfDay - s.startMinuteOfDay);
    if (isPaid) totalPaid++;
    if (s.status === "COMPLETED") {
      if (isPaid) {
        completedPaid++;
        todayEarned += calculateShiftPay(s);
        workedMin += dur;
      }
    } else if (isPaid) {
      todayPlannedPay += calculateShiftPay(s);
    }
  }

  return `
    <div class="page-head">
      <div>
        <h2 class="page-title">Hôm nay</h2>
        <div class="page-subtitle">${escapeHtml(formatVietnameseDate(todayIso))}</div>
      </div>
      <button class="chip" data-action="open-wallpaper" type="button">
        ${icon("wallpaper", 15)} Ảnh lịch khóa
      </button>
    </div>

    <section class="hero-card">
      <div class="hero-layout">
        <div>
          <div class="hero-label">Thu nhập đã chốt hôm nay</div>
          <div class="hero-value">${escapeHtml(formatVnd(todayEarned))}</div>
        </div>
        <div class="hero-pill">
          <div class="hero-pill-title">${completedPaid}/${totalPaid} ca làm</div>
          <div class="hero-pill-sub">Đã làm ${escapeHtml(formatDurationMinutes(workedMin))}</div>
        </div>
      </div>
      <div class="hero-subrow">
        <span>Dự kiến thêm hôm nay: <strong>${escapeHtml(formatVnd(todayPlannedPay))}</strong></span>
        <span>Ngày mai: <strong>${tomorrowShifts.length} lịch</strong></span>
      </div>
    </section>

    <div class="row-between">
      <h3 class="section-title">Lịch trình hôm nay (${todayShifts.length})</h3>
      <button class="btn btn-ghost btn-sm" data-action="go-tab" data-tab="schedule" type="button">Xem tuần →</button>
    </div>

    ${state.jobs.length === 0 ? `
      <div class="card">
        <div style="font-weight:700;margin-bottom:6px;">Chào bạn!</div>
        <div class="muted" style="margin-bottom:10px;">Hãy tạo các Công việc và Lịch học để bắt đầu lên lịch tuần và chốt lương.</div>
        <button class="btn btn-primary" data-action="go-tab" data-tab="jobs" type="button">${icon("plus", 16)} Tạo Công việc và Lịch học</button>
      </div>
    ` : todayShifts.length === 0 ? `
      <div class="card" style="text-align:center;padding:22px 16px;">
        <div style="font-weight:700;margin-bottom:4px;">Hôm nay bạn chưa xếp ca nào</div>
        <div class="muted">Bạn có thể xếp trước lịch cố định ở tab Xếp lịch hoặc bấm "+ Nhập ca bù" bên dưới.</div>
      </div>
    ` : `
      <div class="shift-list">
        ${todayShifts.map((s) => renderShiftCard(s, jobsMap)).join("")}
      </div>
    `}

    <section class="card">
      <div class="card-header">
        <h3 class="card-title">Ngày mai · ${escapeHtml(formatVietnameseDate(tomorrowIso))}</h3>
        <span class="badge badge-neutral">${tomorrowShifts.length} lịch</span>
      </div>
      <div class="shift-list">
        ${tomorrowShifts.length > 0
          ? tomorrowShifts.map((s) => renderShiftCard(s, jobsMap)).join("")
          : `<div class="muted">Ngày mai chưa có lịch nào.</div>`}
      </div>
    </section>
  `;
}

function renderDotsForDate(dateStr, jobsMap) {
  const shifts = getShiftsForDate(dateStr).slice(0, 3);
  if (shifts.length === 0) return `<div class="dot-row"></div>`;
  return `<div class="dot-row">${shifts.map((s) => {
    const job = jobsMap.get(s.jobId);
    return `<span class="dot" style="background:${escapeHtml(job ? job.colorHex : "#475569")}"></span>`;
  }).join("")}</div>`;
}

function renderWeekStrip(jobsMap) {
  const monday = getMondayOfWeek(ui.selectedDate);
  const days = [];
  for (let i = 0; i < 7; i++) {
    const d = addDaysIso(monday, i);
    const dayNum = Number(d.slice(8, 10));
    const dowLabel = shortDayOfWeekVi(dayOfWeekIso(d));
    const isSelected = d === ui.selectedDate;
    const isToday = d === todayIso;
    days.push(`
      <button class="day-pill ${isSelected ? "selected" : ""} ${isToday ? "today" : ""}" data-action="select-date" data-date="${d}" type="button">
        <span>${dowLabel}</span>
        <strong>${dayNum}</strong>
        ${renderDotsForDate(d, jobsMap)}
      </button>
    `);
  }
  return `<div class="week-strip">${days.join("")}</div>`;
}

function renderMonthGrid(jobsMap) {
  const yearMonth = ui.selectedDate.slice(0, 7);
  const firstOfMonth = `${yearMonth}-01`;
  const startDow = dayOfWeekIso(firstOfMonth);
  const gridStart = addDaysIso(firstOfMonth, -(startDow - 1));
  const heads = ["T.2", "T.3", "T.4", "T.5", "T.6", "T.7", "CN"]
    .map((h) => `<div class="month-head">${h}</div>`)
    .join("");

  const cells = [];
  for (let i = 0; i < 42; i++) {
    const d = addDaysIso(gridStart, i);
    const inMonth = d.slice(0, 7) === yearMonth;
    const isSelected = d === ui.selectedDate;
    const isToday = d === todayIso;
    const shifts = getShiftsForDate(d);
    const bars = shifts.slice(0, 2).map((s) => {
      const job = jobsMap.get(s.jobId);
      const color = job ? job.colorHex : "#475569";
      const label = job ? job.name : "Ca";
      return `<div class="mini-shift-bar" style="background:${escapeHtml(color)}">${escapeHtml(label)}</div>`;
    }).join("");
    const extra = shifts.length > 2 ? `<div class="mini-shift-more">+${shifts.length - 2}</div>` : "";
    cells.push(`
      <button class="month-cell ${inMonth ? "" : "other-month"} ${isSelected ? "selected" : ""} ${isToday ? "today" : ""}" data-action="select-date" data-date="${d}" type="button">
        <div class="month-cell-num">${Number(d.slice(8, 10))}</div>
        ${bars}${extra}
      </button>
    `);
  }

  return `<div class="month-grid">${heads}${cells.join("")}</div>`;
}

function renderScheduleTab(jobsMap) {
  const currentMonth = ui.selectedDate.slice(0, 7);
  const monday = getMondayOfWeek(ui.selectedDate);
  const prevTarget = ui.scheduleMode === "week"
    ? addDaysIso(monday, -7)
    : `${shiftMonth(currentMonth, -1)}-01`;
  const nextTarget = ui.scheduleMode === "week"
    ? addDaysIso(monday, 7)
    : `${shiftMonth(currentMonth, 1)}-01`;
  const dayShifts = getShiftsForDate(ui.selectedDate);

  return `
    <div class="stack-xs">
      <div class="row-between">
        <div class="row">
          <button class="btn btn-icon btn-sm" data-action="select-date" data-date="${prevTarget}" type="button" title="Trước">${icon("chevronLeft", 18)}</button>
          <h2 class="page-title" style="font-size:20px;">${escapeHtml(formatMonthTitle(currentMonth))}</h2>
          <button class="btn btn-icon btn-sm" data-action="select-date" data-date="${nextTarget}" type="button" title="Sau">${icon("chevronRight", 18)}</button>
        </div>
        <button class="chip" data-action="select-date" data-date="${todayIso}" type="button">Hôm nay</button>
      </div>

      <div class="row-between" style="gap:8px;">
        <div class="segmented" style="flex:1;">
          <button class="segmented-btn ${ui.scheduleMode === "week" ? "active" : ""}" data-action="set-schedule-mode" data-mode="week" type="button">Theo tuần</button>
          <button class="segmented-btn ${ui.scheduleMode === "month" ? "active" : ""}" data-action="set-schedule-mode" data-mode="month" type="button">Cả tháng</button>
        </div>
        <button class="chip active" data-action="open-scan" type="button">${icon("camera", 15)} Quét lịch</button>
        <button class="chip" data-action="open-wallpaper" type="button" title="Ảnh lịch màn hình khóa">${icon("wallpaper", 15)}</button>
      </div>
    </div>

    <section class="card" id="swipeable-calendar" style="padding:12px;">
      ${ui.scheduleMode === "week" ? renderWeekStrip(jobsMap) : renderMonthGrid(jobsMap)}
      <div class="muted" style="text-align:center;font-size:11.5px;margin-top:8px;">
        Mẹo: Vuốt xuống hoặc chọn "Cả tháng" để xem tổng quan tháng
      </div>
    </section>

    <div class="row-between wrap">
      <h3 class="section-title">${escapeHtml(formatVietnameseDate(ui.selectedDate))}</h3>
      <div class="row">
        ${dayShifts.length > 0 ? `<button class="btn btn-soft btn-sm" data-action="export-day-ics" data-date="${ui.selectedDate}" type="button" title="Lưu nhắc lịch (.ics)">${icon("alarm", 15)} .ics</button>` : ""}
        <button class="btn btn-primary btn-sm" data-action="open-add-shift" data-date="${ui.selectedDate}" type="button">${icon("plus", 15)} Xếp lịch</button>
      </div>
    </div>

    ${state.jobs.filter((j) => j.isActive).length === 0 ? `
      <div class="card">
        <div style="font-weight:700;margin-bottom:6px;">Chưa có công việc hoặc lịch học đang bật</div>
        <button class="btn btn-primary btn-sm" data-action="go-tab" data-tab="jobs" type="button">Mở tab Công việc</button>
      </div>
    ` : dayShifts.length === 0 ? `
      <div class="card" style="text-align:center;padding:24px 16px;">
        <div class="muted" style="margin-bottom:10px;">Ngày này đang trống lịch</div>
        <button class="btn btn-soft" data-action="open-add-shift" data-date="${ui.selectedDate}" type="button">${icon("plus", 16)} Thêm ca làm / lịch học</button>
      </div>
    ` : `
      <div class="shift-list">
        ${dayShifts.map((s) => renderShiftCard(s, jobsMap)).join("")}
      </div>
    `}
  `;
}

function renderPinGate() {
  const dots = [0, 1, 2, 3].map((idx) =>
    `<span class="pin-dot ${ui.pinBuffer.length > idx ? "filled" : ""}"></span>`
  ).join("");
  const keys = ["1", "2", "3", "4", "5", "6", "7", "8", "9", "Xóa", "0", "⌫"];

  return `
    <section class="card pin-gate">
      <div class="brand-mark" style="width:52px;height:52px;border-radius:16px;">${icon("lock", 24)}</div>
      <div>
        <h2 class="page-title" style="font-size:20px;">Bảng lương đang được khóa</h2>
        <div class="muted" style="margin-top:4px;">Nhập mã PIN 4 số của bạn để mở xem thu nhập cá nhân</div>
      </div>
      <div class="pin-dots">${dots}</div>
      ${ui.pinError ? `<div style="color:var(--danger);font-size:13px;font-weight:700;">${escapeHtml(ui.pinError)}</div>` : ""}
      <div class="pin-keypad">
        ${keys.map((k) => `<button class="pin-key" data-action="pin-key" data-key="${k}" type="button">${k}</button>`).join("")}
      </div>
    </section>
  `;
}

function renderPayrollTab(jobsMap) {
  if (state.settings && state.settings.payrollPinHash && !ui.payrollUnlocked) {
    return renderPinGate();
  }

  const report = calculateMonthlyReport(
    ui.payrollMonth,
    state.jobs,
    state.shifts,
    state.adjustments,
    state.shiftTemplates
  );
  const currentMonth = todayIso.slice(0, 7);
  const monthAdjustments = (state.adjustments || []).filter((a) => a && a.yearMonth === ui.payrollMonth);
  const projectedExtra = Math.max(0, report.totalProjectedIncome - report.totalGrossIncome);

  const jobCards = report.jobSummaries.map((item) => {
    const tplParts = Object.entries(item.templateCountsByName || {}).map(([k, v]) => `${k}: ${v}`);
    if (item.customShiftCount > 0) tplParts.push(`Ca khác: ${item.customShiftCount}`);
    const tplNote = tplParts.length > 0 ? tplParts.join(" · ") : "Chưa có ca chốt";
    return `
      <div class="card" style="border-left: 5px solid ${escapeHtml(item.job.colorHex)}">
        <div class="row-between">
          <div>
            <strong style="font-size:16px;">${escapeHtml(item.job.name)}</strong>
            <div class="muted">${escapeHtml(formatVnd(item.job.hourlyRate))}/giờ · ${item.completedShiftCount} ca (${escapeHtml(formatDurationMinutes(item.totalMinutes))})</div>
          </div>
          <strong class="tabular" style="font-size:17px;color:var(--accent);">${escapeHtml(formatVnd(item.netPay))}</strong>
        </div>

        <div class="divider" style="margin:10px 0;"></div>

        <div class="grid-2" style="font-size:13px;">
          <div><span class="muted">Lương ca và OT:</span><br><strong class="tabular">${escapeHtml(formatVnd(item.baseAndOtPay))}</strong></div>
          <div><span class="muted">Phụ cấp / Tip:</span><br><strong class="tabular">${escapeHtml(formatVnd(item.totalShiftBonus))}</strong></div>
          <div><span class="muted">Thưởng / Trừ tháng:</span><br><strong class="tabular">${escapeHtml(formatVnd(item.totalAdjustments))}</strong></div>
          <div><span class="muted">Phân loại ca:</span><br><strong>${escapeHtml(tplNote)}</strong></div>
        </div>

        <div class="row-between wrap" style="margin-top:10px;">
          ${item.plannedShiftCount > 0
            ? `<span class="badge badge-planned">Dự kiến thêm ${item.plannedShiftCount} ca (+${escapeHtml(formatVnd(item.projectedShiftPay))})</span>`
            : `<span></span>`}
          <button class="btn btn-soft btn-sm" data-action="open-add-adjustment" data-job-id="${item.job.id}" type="button">${icon("plus", 14)} Thưởng / Trừ</button>
        </div>
      </div>
    `;
  }).join("");

  const adjList = monthAdjustments.map((adj) => {
    const job = jobsMap.get(adj.jobId);
    const isNeg = Number(adj.amount) < 0;
    return `
      <div class="row-between" style="padding: 8px 0; border-bottom: 1px solid var(--border);">
        <div>
          <strong>${escapeHtml(adj.title)}</strong>
          <div class="muted">${escapeHtml(job ? job.name : "Công việc")}</div>
        </div>
        <div class="row">
          <strong class="tabular" style="color:${isNeg ? "var(--danger)" : "var(--accent)"};">${escapeHtml(formatVnd(adj.amount))}</strong>
          <button class="btn btn-danger btn-sm" data-action="delete-adjustment" data-id="${adj.id}" type="button">${icon("delete", 14)}</button>
        </div>
      </div>
    `;
  }).join("");

  return `
    <div class="row-between wrap">
      <div class="row">
        <button class="btn btn-icon btn-sm" data-action="change-payroll-month" data-delta="-1" type="button">${icon("chevronLeft", 18)}</button>
        <div>
          <h2 class="page-title" style="font-size:20px;">${escapeHtml(formatMonthTitle(ui.payrollMonth))}</h2>
          <div class="page-subtitle">${escapeHtml(formatCyclePeriod(ui.payrollMonth))}</div>
        </div>
        <button class="btn btn-icon btn-sm" data-action="change-payroll-month" data-delta="1" type="button">${icon("chevronRight", 18)}</button>
      </div>
      <div class="row">
        ${state.settings && state.settings.payrollPinHash ? `<button class="btn btn-sm" data-action="lock-payroll" type="button" title="Khóa bảng lương">${icon("lock", 15)}</button>` : ""}
        <button class="btn btn-soft btn-sm" data-action="export-xlsx" data-month="${ui.payrollMonth}" type="button">${icon("download", 15)} Excel</button>
      </div>
    </div>

    ${ui.payrollMonth !== currentMonth ? `
      <div><button class="btn btn-ghost btn-sm" data-action="jump-current-month" type="button">Quay lại tháng hiện tại →</button></div>
    ` : ""}

    <section class="hero-card">
      <div class="hero-layout">
        <div>
          <div class="hero-label">Tổng thu nhập đã chốt</div>
          <div class="hero-value">${escapeHtml(formatVnd(report.totalGrossIncome))}</div>
        </div>
        <div class="hero-pill">
          <div class="hero-pill-title">${report.totalCompletedShifts} ca chốt</div>
          <div class="hero-pill-sub">${escapeHtml(formatDurationMinutes(report.totalMinutes))}</div>
        </div>
      </div>
      <div class="hero-subrow">
        <span>Dự kiến thêm (${report.totalPlannedShifts} ca): <strong>${escapeHtml(formatVnd(projectedExtra))}</strong></span>
        <span>Nếu làm đủ lịch: <strong>${escapeHtml(formatVnd(report.totalProjectedIncome))}</strong></span>
      </div>
    </section>

    <section class="card">
      <div class="card-header">
        <h3 class="card-title">Thống kê ca mẫu đã chốt</h3>
      </div>
      <div class="row wrap">
        <span class="badge badge-completed">Theo mẫu: ${report.totalTemplateMatches} ca</span>
        <span class="badge badge-neutral">Ca khác tự điền: ${report.totalCustomShifts} ca</span>
      </div>
    </section>

    ${jobCards || `<div class="card"><div class="muted">Tháng này chưa có dữ liệu lương hoặc lịch làm.</div></div>`}

    <section class="card">
      <div class="card-header">
        <h3 class="card-title">Thưởng, phụ cấp và khấu trừ tháng</h3>
        <button class="btn btn-primary btn-sm" data-action="open-add-adjustment" type="button">${icon("plus", 14)} Thêm khoản</button>
      </div>
      ${adjList || `<div class="muted">Chưa có khoản điều chỉnh nào trong ${escapeHtml(formatMonthTitle(ui.payrollMonth))}.</div>`}
    </section>
  `;
}

function renderJobCard(job) {
  const templates = (state.shiftTemplates || []).filter((t) => t.jobId === job.id);
  const hasAuto = job.isPaid && job.allowanceAmount > 0 && job.allowanceStartMinute != null && job.allowanceEndMinute != null;
  const shiftCount = state.shifts.filter((s) => s.jobId === job.id).length;

  return `
    <div class="card" style="border-left:5px solid ${escapeHtml(job.colorHex)}; opacity:${job.isActive ? "1" : "0.62"}">
      <div class="row-between" style="align-items:flex-start;">
        <div>
          <strong style="font-size:15.5px;">${escapeHtml(job.name)}</strong>
          <div class="muted">${job.isPaid ? `${escapeHtml(formatVnd(job.hourlyRate))}/giờ` : "Lịch học và sinh hoạt cá nhân"}</div>
        </div>
        <div class="row">
          <button class="btn btn-sm" data-action="edit-job" data-id="${job.id}" type="button">${icon("edit", 14)} Sửa</button>
          <button class="btn btn-sm" data-action="toggle-job" data-id="${job.id}" type="button">${job.isActive ? "Ẩn" : "Hiện"}</button>
          ${shiftCount === 0 ? `<button class="btn btn-danger btn-sm" data-action="delete-job" data-id="${job.id}" type="button">${icon("delete", 14)}</button>` : ""}
        </div>
      </div>

      <div class="row wrap" style="margin-top:8px;gap:6px;">
        ${hasAuto ? `<span class="pill-meta">${icon("sparkles", 12)} Tự điền ${escapeHtml(formatVnd(job.allowanceAmount))} (${escapeHtml(formatTimeRange(job.allowanceStartMinute, job.allowanceEndMinute))})</span>` : ""}
        ${job.defaultAlarmLeadMinutes != null ? `<span class="pill-meta">${icon("alarm", 12)} Nhắc trước ${job.defaultAlarmLeadMinutes}p</span>` : ""}
      </div>

      ${templates.length > 0 ? `
        <div class="chip-group" style="margin-top:8px;">
          ${templates.map((tpl) => `
            <span class="chip" style="padding:4px 8px;">
              <button type="button" data-action="edit-template" data-id="${tpl.id}" style="border:none;background:none;color:inherit;font:inherit;cursor:pointer;padding:0;">
                ${escapeHtml(tpl.name)} (${escapeHtml(formatTimeRange(tpl.startMinuteOfDay, tpl.endMinuteOfDay))})
              </button>
              <button type="button" data-action="delete-template" data-id="${tpl.id}" style="border:none;background:none;color:var(--danger);font-weight:800;cursor:pointer;padding:0 2px;">×</button>
            </span>
          `).join("")}
        </div>
      ` : ""}

      <div style="margin-top:8px;">
        <button class="btn btn-ghost btn-sm" data-action="open-add-template" data-job-id="${job.id}" type="button">${icon("plus", 14)} Thêm ca mẫu</button>
      </div>
    </div>
  `;
}

function renderJobsTab() {
  const settings = state.settings || {};
  const activePaid = state.jobs.filter((j) => j.isActive && j.isPaid);
  const activePersonal = state.jobs.filter((j) => j.isActive && !j.isPaid);
  const inactiveJobs = state.jobs.filter((j) => !j.isActive);
  const hasPin = Boolean(settings.payrollPinHash);

  return `
    <div class="page-head">
      <div>
        <h2 class="page-title">Danh mục và Cài đặt</h2>
        <div class="page-subtitle">Công việc, ca mẫu, giao diện và sao lưu</div>
      </div>
      <button class="btn btn-primary btn-sm" data-action="open-add-job" data-paid="1" type="button">${icon("plus", 16)} Thêm mới</button>
    </div>

    <h3 class="section-title">Công việc (${activePaid.length})</h3>
    ${activePaid.length > 0
      ? `<div class="stack-sm">${activePaid.map(renderJobCard).join("")}</div>`
      : `<div class="card"><div class="muted">Chưa có công việc có lương nào.</div></div>`}

    <div class="row-between" style="margin-top:4px;">
      <h3 class="section-title">Lịch học và cá nhân (${activePersonal.length})</h3>
      <button class="btn btn-ghost btn-sm" data-action="open-add-job" data-paid="0" type="button">${icon("plus", 14)} Thêm lịch</button>
    </div>
    ${activePersonal.length > 0
      ? `<div class="stack-sm">${activePersonal.map(renderJobCard).join("")}</div>`
      : `<div class="card"><div class="muted">Tạo mục như "Lịch học" hoặc "Lịch cá nhân" để xếp thời khóa biểu và chống trùng ca làm.</div></div>`}

    ${inactiveJobs.length > 0 ? `
      <div>
        <button class="btn btn-ghost btn-sm" data-action="toggle-show-inactive" type="button">
          ${ui.showInactiveJobs ? `Ẩn mục ngừng dùng (${inactiveJobs.length})` : `Xem mục đã ẩn (${inactiveJobs.length})`}
        </button>
        ${ui.showInactiveJobs ? `<div class="stack-sm" style="margin-top:8px;">${inactiveJobs.map(renderJobCard).join("")}</div>` : ""}
      </div>
    ` : ""}

    <h3 class="section-title" style="margin-top:6px;">Giao diện, màu nền và biểu tượng</h3>
    <section class="card stack-sm">
      <div class="field">
        <label>${icon("palette", 14)} Chế độ Sáng / Tối</label>
        <div class="chip-group">
          ${[["system", "Theo hệ thống"], ["light", "Sáng"], ["dark", "Tối"]].map(([val, lbl]) =>
            `<button class="chip ${(settings.theme || "system") === val ? "active" : ""}" data-action="set-theme" data-theme="${val}" type="button">${lbl}</button>`
          ).join("")}
        </div>
      </div>

      <div class="divider"></div>

      <div class="field">
        <label>Màu chủ đạo và màu nền</label>
        <div class="row wrap">
          ${ACCENT_PRESETS.map((p) => {
            const active = normalizeAccentId(settings.accent) === p.id;
            return `<button class="chip ${active ? "active" : ""}" data-action="set-accent" data-accent="${p.id}" type="button">
              <span style="width:12px;height:12px;border-radius:50%;background:${p.hex};display:inline-block;"></span>
              ${p.label}
            </button>`;
          }).join("")}
        </div>
      </div>

      <div class="divider"></div>

      <div class="field">
        <label>Phong cách biểu tượng</label>
        <div class="chip-group">
          ${[["rounded", "Bo tròn"], ["outlined", "Nét mảnh"], ["filled", "Đậm nét"]].map(([id, lbl]) =>
            `<button class="chip ${(settings.iconStyle || "rounded") === id ? "active" : ""}" data-action="set-icon-style" data-style="${id}" type="button">${lbl}</button>`
          ).join("")}
        </div>
      </div>

      <div class="divider"></div>

      <button class="btn btn-soft btn-block" data-action="open-wallpaper" type="button">
        ${icon("wallpaper", 17)} Chọn ảnh nền và Căn chỉnh lịch màn hình khóa
      </button>
    </section>

    <h3 class="section-title" style="margin-top:6px;">Bảo mật và Sao lưu cục bộ</h3>
    <section class="card stack-sm">
      <div class="row-between">
        <div>
          <strong>Khóa mã PIN cho tab Bảng lương</strong>
          <div class="muted">Yêu cầu nhập PIN 4 số khi mở tab Bảng lương</div>
        </div>
        <label class="switch">
          <input type="checkbox" id="chk-pin-lock" ${hasPin ? "checked" : ""} />
          <span class="switch-track"></span>
        </label>
      </div>

      <div class="divider"></div>

      <div class="row-between">
        <div>
          <strong>Nhắc ca trên trình duyệt khi mở app</strong>
          <div class="muted">Thông báo ngay trước giờ hẹn của ca hôm nay</div>
        </div>
        <label class="switch">
          <input type="checkbox" id="chk-browser-notif" ${settings.browserRemindersEnabled ? "checked" : ""} />
          <span class="switch-track"></span>
        </label>
      </div>

      <div class="divider"></div>

      <div class="muted">Toàn bộ dữ liệu lưu cục bộ trên trình duyệt (IndexedDB). File JSON tương thích 2 chiều với Android WorkPay Offline.</div>

      <div class="grid-2">
        <button class="btn btn-primary" data-action="export-json" type="button">${icon("download", 16)} Xuất JSON</button>
        <label class="btn" style="cursor:pointer;">
          ${icon("upload", 16)} Khôi phục JSON
          <input id="input-import-json" type="file" accept=".json,application/json" class="hidden" />
        </label>
      </div>

      <div class="divider"></div>

      <div class="row-between">
        <span class="muted">Tháng xuất bảng công:</span>
        <div class="row">
          <button class="btn btn-icon btn-sm" data-action="change-export-month" data-delta="-1" type="button">${icon("chevronLeft", 16)}</button>
          <strong>${escapeHtml(formatMonthTitle(ui.exportMonth))}</strong>
          <button class="btn btn-icon btn-sm" data-action="change-export-month" data-delta="1" type="button">${icon("chevronRight", 16)}</button>
        </div>
      </div>

      <button class="btn btn-soft btn-block" data-action="export-xlsx" data-month="${ui.exportMonth}" type="button">
        ${icon("download", 16)} Xuất bảng công Excel (.xlsx)
      </button>

      <div class="grid-2">
        <button class="btn btn-sm" data-action="export-csv" data-month="${ui.exportMonth}" type="button">Xuất CSV thô</button>
        <button class="btn btn-sm" data-action="export-month-ics" data-month="${ui.exportMonth}" type="button">Xuất Lịch (.ics)</button>
      </div>
    </section>
  `;
}

function renderThumbSlot() {
  const slot = document.getElementById("thumb-slot");
  const shell = document.getElementById("app-shell");
  if (!slot || !shell) return;

  if (ui.tab === "today") {
    shell.classList.remove("no-thumb-bar");
    slot.innerHTML = `
      <div class="thumb-action-bar">
        <button class="btn" id="btn-thumb-schedule" type="button">${icon("schedule", 17)} Xếp lịch</button>
        <button class="btn btn-primary" id="btn-thumb-backfill" type="button">${icon("plus", 17)} Nhập ca bù</button>
      </div>
    `;
    slot.querySelector("#btn-thumb-schedule").onclick = () => {
      ui.tab = "schedule";
      render();
      window.scrollTo({ top: 0, behavior: "instant" });
    };
    slot.querySelector("#btn-thumb-backfill").onclick = () => {
      openShiftModal({ defaultDate: todayIso, forceMode: "backfill" });
    };
  } else {
    shell.classList.add("no-thumb-bar");
    slot.innerHTML = "";
  }
}

function bindCalendarSwipe() {
  const container = document.getElementById("swipeable-calendar");
  if (!container) return;
  let startY = null;
  container.addEventListener("touchstart", (e) => {
    if (e.touches && e.touches.length === 1) startY = e.touches[0].clientY;
  }, { passive: true });
  container.addEventListener("touchend", (e) => {
    if (startY == null || !e.changedTouches || !e.changedTouches.length) return;
    const dy = e.changedTouches[0].clientY - startY;
    startY = null;
    if (dy > 44 && ui.scheduleMode === "week") {
      ui.scheduleMode = "month";
      render();
    } else if (dy < -44 && ui.scheduleMode === "month") {
      ui.scheduleMode = "week";
      render();
    }
  }, { passive: true });
}

function render() {
  const jobsMap = getJobsMap();
  const main = document.getElementById("main-content");
  if (!main) return;

  try {
    if (ui.tab === "today") main.innerHTML = renderTodayTab(jobsMap);
    else if (ui.tab === "schedule") main.innerHTML = renderScheduleTab(jobsMap);
    else if (ui.tab === "payroll") main.innerHTML = renderPayrollTab(jobsMap);
    else if (ui.tab === "jobs") main.innerHTML = renderJobsTab();
  } catch (err) {
    main.innerHTML = `<section class="card"><h2 class="card-title">Không thể hiển thị mục này</h2><div class="muted" style="margin-top:6px;">${escapeHtml(err && err.message ? err.message : String(err))}</div></section>`;
  }

  document.querySelectorAll(".nav-item[data-tab]").forEach((btn) => {
    btn.classList.toggle("active", btn.getAttribute("data-tab") === ui.tab);
  });

  renderThumbSlot();
  if (ui.tab === "schedule") bindCalendarSwipe();
}

function openRecurringSyncModal({ originalShift, editedSnapshot, candidates, jobsMap }) {
  const root = document.getElementById("modal-root");
  if (!root) return;

  const jobsObj = Object.fromEntries(jobsMap);
  const patch = computeShiftEditPatch(originalShift, editedSnapshot);
  const selectedIds = new Set(candidates.filter((c) => c.sameDayOfWeekAsOriginal).map((c) => c.shift.id));
  if (selectedIds.size === 0) candidates.forEach((c) => selectedIds.add(c.shift.id));

  function renderSync() {
    root.innerHTML = `
      <div class="modal-backdrop" id="modal-backdrop">
        <div class="modal-sheet">
          <div class="sheet-handle"></div>
          <div class="row-between">
            <h2 class="card-title" style="font-size:17px;">Đồng bộ các lịch giống nhau?</h2>
            <button class="btn btn-sm" id="btn-close-modal" type="button">Chỉ buổi này</button>
          </div>
          <div class="muted">Tìm thấy ${candidates.length} buổi dự kiến giống ca vừa sửa. Chọn các ngày bạn muốn áp dụng thay đổi cùng lúc:</div>

          <div class="row wrap">
            <button class="chip" id="btn-sel-same-dow" type="button">Chỉ cùng thứ</button>
            <button class="chip" id="btn-sel-all" type="button">Chọn tất cả</button>
          </div>

          <div class="stack-xs" style="max-height:240px;overflow-y:auto;">
            ${candidates.map((c) => `
              <label class="card row-between" style="padding:10px;cursor:pointer;">
                <span class="row">
                  <input type="checkbox" data-sync-id="${c.shift.id}" ${selectedIds.has(c.shift.id) ? "checked" : ""} />
                  <span>
                    <strong>${escapeHtml(formatVietnameseDate(c.shift.date))}</strong>
                    <div class="muted">${escapeHtml(formatTimeRange(c.shift.startMinuteOfDay, c.shift.endMinuteOfDay))}</div>
                  </span>
                </span>
                ${c.sameDayOfWeekAsOriginal ? `<span class="badge badge-completed">Cùng thứ</span>` : ""}
              </label>
            `).join("")}
          </div>

          <div class="grid-2">
            <button class="btn" id="btn-sync-skip" type="button">Chỉ lưu buổi vừa sửa</button>
            <button class="btn btn-primary" id="btn-sync-apply" type="button">Đồng bộ (${selectedIds.size} buổi)</button>
          </div>
        </div>
      </div>
    `;

    root.querySelector("#btn-close-modal").onclick = () => {
      closeModal();
      render();
    };
    root.querySelector("#btn-sync-skip").onclick = () => {
      closeModal();
      render();
      showToast("Đã lưu buổi hiện tại.");
    };
    root.querySelector("#btn-sel-same-dow").onclick = () => {
      selectedIds.clear();
      candidates.filter((c) => c.sameDayOfWeekAsOriginal).forEach((c) => selectedIds.add(c.shift.id));
      renderSync();
    };
    root.querySelector("#btn-sel-all").onclick = () => {
      candidates.forEach((c) => selectedIds.add(c.shift.id));
      renderSync();
    };
    root.querySelectorAll("[data-sync-id]").forEach((el) => {
      el.onchange = () => {
        const id = Number(el.getAttribute("data-sync-id"));
        if (el.checked) selectedIds.add(id);
        else selectedIds.delete(id);
        renderSync();
      };
    });
    root.querySelector("#btn-sync-apply").onclick = async () => {
      const targets = candidates.filter((c) => selectedIds.has(c.shift.id)).map((c) => c.shift);
      const res = applyRecurringSyncPatch(targets, patch, state.shifts, jobsObj);
      closeModal();
      await persistAndRender();
      if (res.skippedConflictDates.length > 0) {
        showToast(`Đã đồng bộ ${res.updatedCount} buổi, bỏ qua ${res.skippedConflictDates.length} ngày bị trùng.`);
      } else {
        showToast(`Đã đồng bộ ${res.updatedCount} lịch giống nhau.`);
      }
    };
  }

  renderSync();
}

function openShiftModal({ shift = null, defaultDate = ui.selectedDate, forceMode = "create" }) {
  const activeJobs = state.jobs.filter((j) => j.isActive || (shift && j.id === shift.jobId));
  if (activeJobs.length === 0) {
    showToast("Hãy tạo ít nhất 1 công việc hoặc lịch học trước.");
    return;
  }

  const jobsMap = getJobsMap();
  const isEdit = Boolean(shift);
  const originalSnapshot = shift ? { ...shift } : null;
  const initialJob = shift ? (jobsMap.get(shift.jobId) || activeJobs[0]) : activeJobs[0];
  const initialLead = resolveEffectiveAlarmLead(initialJob, null);
  const defaultStart = shift ? shift.startMinuteOfDay : 420;
  const defaultEnd = shift ? (shift.endMinuteOfDay % 1440) : 840;
  const initialAlarm = shift
    ? shift.alarmMinuteOfDay
    : (initialLead != null ? computeAlarmMinuteOfDay(defaultStart, initialLead) : null);

  let draft = {
    jobId: initialJob.id,
    date: shift ? shift.date : defaultDate,
    startMinuteOfDay: defaultStart,
    endMinuteOfDay: defaultEnd,
    multiplier: shift ? shift.multiplier : 1.0,
    bonusAmount: shift ? shift.bonusAmount : computeAutoAllowance(initialJob, defaultStart),
    status: forceMode === "backfill" || forceMode === "complete"
      ? "COMPLETED"
      : (shift ? shift.status : "PLANNED"),
    note: shift ? shift.note : "",
    alarmMinuteOfDay: initialAlarm,
    alarmLeadChoice: shift
      ? (shift.alarmMinuteOfDay == null ? "off" : "custom")
      : (initialLead != null ? String(initialLead) : "off"),
    manualBonusEdited: isEdit && forceMode !== "complete",
    repeatEnabled: false,
    repeatDays: [dayOfWeekIso(shift ? shift.date : defaultDate)],
    repeatWeeks: 4,
    skipRepeatConflicts: true
  };

  const root = document.getElementById("modal-root");

  function getEffectiveEndMinute() {
    return draft.endMinuteOfDay <= draft.startMinuteOfDay
      ? draft.endMinuteOfDay + 1440
      : draft.endMinuteOfDay;
  }

  function recomputeAlarmFromLeadChoice() {
    if (draft.alarmLeadChoice === "off") {
      draft.alarmMinuteOfDay = null;
    } else if (draft.alarmLeadChoice !== "custom") {
      const lead = Number(draft.alarmLeadChoice);
      draft.alarmMinuteOfDay = computeAlarmMinuteOfDay(draft.startMinuteOfDay, lead);
    }
  }

  function getSingleConflict() {
    const nearby = state.shifts.filter((s) =>
      s.date === draft.date || s.date === addDaysIso(draft.date, -1) || s.date === addDaysIso(draft.date, 1)
    );
    const hits = findConflicts(
      draft.date,
      draft.startMinuteOfDay,
      getEffectiveEndMinute(),
      nearby,
      Object.fromEntries(jobsMap),
      shift ? shift.id : null
    );
    return hits[0] || null;
  }

  function renderModal() {
    const conflict = getSingleConflict();
    const overnight = draft.endMinuteOfDay <= draft.startMinuteOfDay;
    const effectiveEnd = getEffectiveEndMinute();
    const selectedJob = jobsMap.get(draft.jobId);
    const isPaid = selectedJob ? selectedJob.isPaid : false;
    const basePay = isPaid
      ? calculateBaseAndOtPay(draft.startMinuteOfDay, effectiveEnd, selectedJob.hourlyRate, draft.multiplier)
      : 0;
    const estTotal = isPaid ? basePay + (Number(draft.bonusAmount) || 0) : 0;

    let repeatConflicts = [];
    let repeatDates = [];
    if (draft.repeatEnabled) {
      repeatDates = generateWeeklyDates(draft.date, new Set(draft.repeatDays), draft.repeatWeeks);
      const jobsObj = Object.fromEntries(jobsMap);
      for (const d of repeatDates) {
        if (isEdit && d === draft.date) continue;
        const nearby = state.shifts.filter((s) =>
          s.date === d || s.date === addDaysIso(d, -1) || s.date === addDaysIso(d, 1)
        );
        const hits = findConflicts(d, draft.startMinuteOfDay, effectiveEnd, nearby, jobsObj, null);
        if (hits.length > 0) repeatConflicts.push({ date: d, hit: hits[0] });
      }
    }

    const titleText = forceMode === "complete"
      ? "Chốt ca và Xác nhận lương"
      : (forceMode === "backfill" ? "Nhập ca bù đã làm" : (isEdit ? "Chỉnh sửa ca / lịch" : "Thêm ca làm hoặc lịch mới"));

    const presetButtons = (field) => TIME_PRESETS.map((m) =>
      `<button class="chip ${draft[field] === m ? "active" : ""}" data-time-preset="${field}:${m}" type="button">${formatMinuteOfDay(m)}</button>`
    ).join("");

    root.innerHTML = `
      <div class="modal-backdrop" id="modal-backdrop">
        <div class="modal-sheet">
          <div class="sheet-handle"></div>
          <div class="row-between">
            <h2 class="card-title" style="font-size:17px;">${titleText}</h2>
            <button class="btn btn-sm" id="btn-close-modal" type="button">Đóng</button>
          </div>

          <div class="field">
            <div class="row-between">
              <label>Ca mẫu chọn nhanh</label>
              <button class="btn btn-ghost btn-sm" id="btn-save-as-tpl" type="button">${icon("plus", 14)} Lưu giờ này thành mẫu</button>
            </div>
            ${state.shiftTemplates.length > 0 ? `
              <div class="chip-group">
                ${state.shiftTemplates.map((tpl) => {
                  const tj = jobsMap.get(tpl.jobId);
                  return `<button class="chip" data-apply-tpl="${tpl.id}" type="button">
                    <span style="width:8px;height:8px;border-radius:50%;background:${escapeHtml(tj ? tj.colorHex : "#0A6B4C")}"></span>
                    ${escapeHtml(tpl.name)} (${escapeHtml(formatTimeRange(tpl.startMinuteOfDay, tpl.endMinuteOfDay))})
                  </button>`;
                }).join("")}
              </div>
            ` : `<div class="muted" style="font-size:12px;">Chưa có ca mẫu. Bấm "+ Lưu giờ này thành mẫu" để dùng 1 chạm lần sau.</div>`}
          </div>

          <div class="grid-2">
            <div class="field">
              <label>Công việc / Lịch</label>
              <select id="f-job">
                ${activeJobs.map((j) => `<option value="${j.id}" ${j.id === draft.jobId ? "selected" : ""}>${escapeHtml(j.name)}</option>`).join("")}
              </select>
            </div>
            <div class="field">
              <label>Ngày</label>
              <input id="f-date" class="input" type="date" value="${draft.date}" />
            </div>
          </div>

          <div class="field">
            <label>Giờ bắt đầu (${formatMinuteOfDay(draft.startMinuteOfDay)})</label>
            <div class="row">
              <input id="f-start" class="input" type="time" value="${minuteToTimeInput(draft.startMinuteOfDay)}" />
              <button class="btn btn-sm" data-step="startMinuteOfDay:-15" type="button">-15p</button>
              <button class="btn btn-sm" data-step="startMinuteOfDay:15" type="button">+15p</button>
            </div>
            <div class="chip-group">${presetButtons("startMinuteOfDay")}</div>
          </div>

          <div class="field">
            <label>Giờ kết thúc (${formatMinuteOfDay(draft.endMinuteOfDay)}${overnight ? " qua ngày hôm sau" : ""})</label>
            <div class="row">
              <input id="f-end" class="input" type="time" value="${minuteToTimeInput(draft.endMinuteOfDay)}" />
              <button class="btn btn-sm" data-step="endMinuteOfDay:-15" type="button">-15p</button>
              <button class="btn btn-sm" data-step="endMinuteOfDay:15" type="button">+15p</button>
            </div>
            <div class="chip-group">${presetButtons("endMinuteOfDay")}</div>
          </div>

          ${isPaid ? `
            <div class="info-banner">
              <span>${icon("clock", 15)} Thời lượng <strong>${escapeHtml(formatDurationMinutes(effectiveEnd - draft.startMinuteOfDay))}</strong></span>
              <span>Tạm tính: <strong class="tabular">${escapeHtml(formatVnd(estTotal))}</strong></span>
            </div>

            <div class="grid-2">
              <div class="field">
                <label>Hệ số lương (OT / Lễ)</label>
                <div class="chip-group">
                  ${[1.0, 1.5, 2.0].map((mul) => `<button class="chip ${draft.multiplier === mul ? "active" : ""}" data-mul="${mul}" type="button">${mul}x</button>`).join("")}
                </div>
              </div>
              <div class="field">
                <label>Phụ cấp / Tip (VNĐ)</label>
                <input id="f-bonus" class="input" type="number" min="0" step="1000" value="${draft.bonusAmount}" />
              </div>
            </div>
          ` : ""}

          <div class="field">
            <label>${icon("alarm", 13)} Hẹn giờ báo thức / nhắc lịch</label>
            <div class="chip-group">
              ${[["off", "Tắt"], ["30", "Trước 30p"], ["45", "Trước 45p"], ["60", "Trước 60p"], ["custom", "Giờ riêng"]].map(([val, lbl]) =>
                `<button class="chip ${draft.alarmLeadChoice === val ? "active" : ""}" data-alarm-lead="${val}" type="button">${lbl}</button>`
              ).join("")}
            </div>
            ${draft.alarmLeadChoice === "custom" ? `
              <input id="f-alarm-time" class="input" type="time" value="${draft.alarmMinuteOfDay != null ? minuteToTimeInput(draft.alarmMinuteOfDay) : minuteToTimeInput(computeAlarmMinuteOfDay(draft.startMinuteOfDay, 45))}" />
            ` : draft.alarmMinuteOfDay != null ? `
              <div class="muted" style="font-size:12px;">Giờ nhắc dự kiến: <strong>${formatMinuteOfDay(draft.alarmMinuteOfDay)}</strong>${isPreviousDayAlarm(draft.startMinuteOfDay, draft.alarmMinuteOfDay) ? " (tối hôm trước)" : ""}</div>
            ` : ""}
          </div>

          <div class="grid-2">
            <div class="field">
              <label>Trạng thái</label>
              <div class="chip-group">
                <button class="chip ${draft.status === "PLANNED" ? "active" : ""}" data-status="PLANNED" type="button">Dự kiến</button>
                <button class="chip ${draft.status === "COMPLETED" ? "active" : ""}" data-status="COMPLETED" type="button">Đã chốt</button>
              </div>
            </div>
            <div class="field">
              <label>Ghi chú</label>
              <input id="f-note" class="input" type="text" placeholder="Ca tăng cường, phòng học..." value="${escapeHtml(draft.note)}" />
            </div>
          </div>

          ${forceMode !== "complete" && forceMode !== "backfill" ? `
            <div class="card" style="padding:11px;">
              <label class="row" style="cursor:pointer;">
                <input id="f-repeat" type="checkbox" ${draft.repeatEnabled ? "checked" : ""} />
                <strong>${isEdit ? "Tạo thêm lặp lại cho các tuần sau" : "Lặp lại hàng tuần"}</strong>
              </label>
              ${draft.repeatEnabled ? `
                <div class="field" style="margin-top:8px;">
                  <label>Chọn các thứ lặp lại</label>
                  <div class="chip-group">
                    ${[1, 2, 3, 4, 5, 6, 7].map((d) => `<button class="chip ${draft.repeatDays.includes(d) ? "active" : ""}" data-repeat-day="${d}" type="button">${shortDayOfWeekVi(d)}</button>`).join("")}
                  </div>
                </div>
                <div class="field" style="margin-top:8px;">
                  <label>Số tuần lặp (1 - 12)</label>
                  <input id="f-weeks" class="input" type="number" min="1" max="12" value="${draft.repeatWeeks}" />
                </div>
                ${repeatConflicts.length > 0 ? `
                  <div class="conflict-banner" style="margin-top:8px;">
                    ${icon("warning", 16)}
                    <span>Có ${repeatConflicts.length} ngày bị trùng lịch (VD: ${formatVietnameseDate(repeatConflicts[0].date)}). Khi lưu sẽ tự động bỏ qua ngày trùng.</span>
                  </div>
                ` : `<div class="muted" style="margin-top:6px;">Sẽ tạo thêm ${repeatDates.filter((d) => !(isEdit && d === draft.date)).length} buổi không trùng lịch.</div>`}
              ` : ""}
            </div>
          ` : ""}

          ${conflict ? `
            <div class="conflict-banner">
              ${icon("warning", 17)}
              <span>Trùng lịch với "${escapeHtml(conflict.conflictingJobName)}" (${formatTimeRange(conflict.conflictingShift.startMinuteOfDay, conflict.conflictingShift.endMinuteOfDay)} ngày ${escapeHtml(formatVietnameseDate(conflict.conflictingShift.date))})</span>
            </div>
          ` : ""}

          <div class="${isEdit ? "grid-2" : ""}">
            ${isEdit ? `<button id="btn-delete-shift" class="btn btn-danger" type="button">${icon("delete", 16)} Xóa ca</button>` : ""}
            <button id="btn-save-shift" class="btn btn-primary btn-block" type="button">${icon("check", 16)} ${forceMode === "complete" ? "Xác nhận chốt ca" : (isEdit ? "Lưu thay đổi" : "Lưu lịch")}</button>
          </div>
        </div>
      </div>
    `;

    root.querySelector("#btn-close-modal").onclick = closeModal;
    root.querySelector("#modal-backdrop").onclick = (e) => {
      if (e.target.id === "modal-backdrop") closeModal();
    };

    root.querySelector("#btn-save-as-tpl").onclick = async () => {
      const tplName = window.prompt("Nhập tên cho ca mẫu này (VD: Ca chiều):", "");
      if (!tplName || !tplName.trim()) return;
      state.shiftTemplates.push({
        id: nextId(state.shiftTemplates),
        name: tplName.trim(),
        jobId: draft.jobId,
        startMinuteOfDay: draft.startMinuteOfDay,
        endMinuteOfDay: getEffectiveEndMinute(),
        defaultAllowance: Number(draft.bonusAmount) || 0,
        alarmLeadMinutes: draft.alarmLeadChoice !== "off" && draft.alarmLeadChoice !== "custom" ? Number(draft.alarmLeadChoice) : null,
        disableAlarm: draft.alarmLeadChoice === "off"
      });
      await saveAppData(state);
      showToast(`Đã lưu ca mẫu "${tplName.trim()}".`);
      renderModal();
    };

    root.querySelector("#f-job").onchange = (e) => {
      draft.jobId = Number(e.target.value);
      const j = jobsMap.get(draft.jobId);
      if (!draft.manualBonusEdited) {
        draft.bonusAmount = computeAutoAllowance(j, draft.startMinuteOfDay);
      }
      if (!isEdit) {
        const lead = resolveEffectiveAlarmLead(j, null);
        draft.alarmLeadChoice = lead != null ? String(lead) : "off";
        recomputeAlarmFromLeadChoice();
      }
      renderModal();
    };

    root.querySelector("#f-date").onchange = (e) => {
      draft.date = e.target.value || draft.date;
      renderModal();
    };

    root.querySelector("#f-start").onchange = (e) => {
      const m = timeInputToMinute(e.target.value);
      if (m != null) {
        draft.startMinuteOfDay = m;
        if (!draft.manualBonusEdited) draft.bonusAmount = computeAutoAllowance(jobsMap.get(draft.jobId), m);
        recomputeAlarmFromLeadChoice();
        renderModal();
      }
    };

    root.querySelector("#f-end").onchange = (e) => {
      const m = timeInputToMinute(e.target.value);
      if (m != null) {
        draft.endMinuteOfDay = m;
        renderModal();
      }
    };

    const bonusInput = root.querySelector("#f-bonus");
    if (bonusInput) {
      bonusInput.oninput = (e) => {
        draft.manualBonusEdited = true;
        draft.bonusAmount = Math.max(0, Number(e.target.value) || 0);
      };
    }

    root.querySelector("#f-note").oninput = (e) => {
      draft.note = e.target.value;
    };

    root.querySelectorAll("[data-alarm-lead]").forEach((btn) => {
      btn.onclick = () => {
        draft.alarmLeadChoice = btn.getAttribute("data-alarm-lead");
        if (draft.alarmLeadChoice === "custom" && draft.alarmMinuteOfDay == null) {
          draft.alarmMinuteOfDay = computeAlarmMinuteOfDay(draft.startMinuteOfDay, 45);
        } else {
          recomputeAlarmFromLeadChoice();
        }
        renderModal();
      };
    });

    const alarmTimeEl = root.querySelector("#f-alarm-time");
    if (alarmTimeEl) {
      alarmTimeEl.onchange = (e) => {
        const m = timeInputToMinute(e.target.value);
        if (m != null) draft.alarmMinuteOfDay = m;
      };
    }

    const repeatEl = root.querySelector("#f-repeat");
    if (repeatEl) {
      repeatEl.onchange = (e) => {
        draft.repeatEnabled = e.target.checked;
        renderModal();
      };
    }

    const weeksEl = root.querySelector("#f-weeks");
    if (weeksEl) {
      weeksEl.onchange = (e) => {
        draft.repeatWeeks = Math.max(1, Math.min(12, Number(e.target.value) || 1));
        renderModal();
      };
    }

    root.querySelectorAll("[data-time-preset]").forEach((btn) => {
      btn.onclick = () => {
        const [field, val] = btn.getAttribute("data-time-preset").split(":");
        draft[field] = Number(val);
        if (field === "startMinuteOfDay") {
          if (!draft.manualBonusEdited) draft.bonusAmount = computeAutoAllowance(jobsMap.get(draft.jobId), draft.startMinuteOfDay);
          recomputeAlarmFromLeadChoice();
        }
        renderModal();
      };
    });

    root.querySelectorAll("[data-step]").forEach((btn) => {
      btn.onclick = () => {
        const [field, delta] = btn.getAttribute("data-step").split(":");
        draft[field] = ((draft[field] + Number(delta)) % 1440 + 1440) % 1440;
        if (field === "startMinuteOfDay") {
          if (!draft.manualBonusEdited) draft.bonusAmount = computeAutoAllowance(jobsMap.get(draft.jobId), draft.startMinuteOfDay);
          recomputeAlarmFromLeadChoice();
        }
        renderModal();
      };
    });

    root.querySelectorAll("[data-mul]").forEach((btn) => {
      btn.onclick = () => {
        draft.multiplier = Number(btn.getAttribute("data-mul"));
        renderModal();
      };
    });

    root.querySelectorAll("[data-status]").forEach((btn) => {
      btn.onclick = () => {
        draft.status = btn.getAttribute("data-status");
        renderModal();
      };
    });

    root.querySelectorAll("[data-repeat-day]").forEach((btn) => {
      btn.onclick = () => {
        const d = Number(btn.getAttribute("data-repeat-day"));
        draft.repeatDays = draft.repeatDays.includes(d)
          ? draft.repeatDays.filter((x) => x !== d)
          : [...draft.repeatDays, d];
        renderModal();
      };
    });

    root.querySelectorAll("[data-apply-tpl]").forEach((btn) => {
      btn.onclick = () => {
        const tpl = state.shiftTemplates.find((t) => t.id === Number(btn.getAttribute("data-apply-tpl")));
        if (!tpl) return;
        const j = jobsMap.get(tpl.jobId) || jobsMap.get(draft.jobId);
        draft.jobId = j.id;
        draft.startMinuteOfDay = tpl.startMinuteOfDay;
        draft.endMinuteOfDay = tpl.endMinuteOfDay % 1440;
        draft.bonusAmount = resolveEffectiveAllowance(j, tpl.startMinuteOfDay, tpl);
        draft.manualBonusEdited = false;
        const lead = resolveEffectiveAlarmLead(j, tpl);
        draft.alarmLeadChoice = lead != null ? String(lead) : "off";
        recomputeAlarmFromLeadChoice();
        renderModal();
      };
    });

    const delBtn = root.querySelector("#btn-delete-shift");
    if (delBtn && shift) {
      delBtn.onclick = async () => {
        state.shifts = state.shifts.filter((s) => s.id !== shift.id);
        closeModal();
        await persistAndRender();
        showToast("Đã xóa ca.");
      };
    }

    root.querySelector("#btn-save-shift").onclick = async () => {
      if (getSingleConflict()) {
        showToast("Vui lòng xử lý trùng lịch trước khi lưu.");
        return;
      }

      const job = jobsMap.get(draft.jobId);
      const rateSnap = job && job.isPaid ? job.hourlyRate : 0;
      const finalBonus = job && job.isPaid ? Math.max(0, Number(draft.bonusAmount) || 0) : 0;
      const effEnd = getEffectiveEndMinute();

      const editedSnapshot = {
        jobId: draft.jobId,
        date: draft.date,
        startMinuteOfDay: draft.startMinuteOfDay,
        endMinuteOfDay: effEnd,
        hourlyRateSnapshot: rateSnap,
        multiplier: draft.multiplier,
        bonusAmount: finalBonus,
        status: draft.status,
        note: draft.note.trim(),
        alarmMinuteOfDay: draft.alarmMinuteOfDay
      };

      if (isEdit) {
        Object.assign(shift, editedSnapshot);
      }

      let addedCount = 0;
      let skippedCount = 0;
      if (draft.repeatEnabled) {
        const jobsObj = Object.fromEntries(jobsMap);
        for (const d of repeatDates) {
          if (isEdit && d === draft.date) continue;
          const nearby = state.shifts.filter((s) =>
            s.date === d || s.date === addDaysIso(d, -1) || s.date === addDaysIso(d, 1)
          );
          if (findConflicts(d, draft.startMinuteOfDay, effEnd, nearby, jobsObj, null).length > 0) {
            skippedCount++;
            continue;
          }
          state.shifts.push({ id: nextId(state.shifts), ...editedSnapshot, date: d });
          addedCount++;
        }
      } else if (!isEdit) {
        state.shifts.push({ id: nextId(state.shifts), ...editedSnapshot });
        addedCount = 1;
      }

      ui.selectedDate = draft.date;
      await saveAppData(state);

      if (isEdit && originalSnapshot && originalSnapshot.status === "PLANNED" && draft.status === "PLANNED") {
        const patch = computeShiftEditPatch(originalSnapshot, editedSnapshot);
        const candidates = patch.hasAnyChange
          ? findMatchingFuturePlannedShifts(originalSnapshot, state.shifts, todayIso)
          : [];
        if (candidates.length > 0) {
          render();
          openRecurringSyncModal({
            originalShift: originalSnapshot,
            editedSnapshot,
            candidates,
            jobsMap
          });
          return;
        }
      }

      closeModal();
      render();
      if (skippedCount > 0) {
        showToast(`Đã lưu ${isEdit ? "cập nhật" : `${addedCount} ca`}, bỏ qua ${skippedCount} ngày bị trùng.`);
      } else {
        showToast(forceMode === "complete" ? "Đã chốt ca vào bảng lương." : (isEdit ? "Đã cập nhật ca." : `Đã lưu ${addedCount} ca.`));
      }
    };
  }

  renderModal();
}

function openJobModal(job = null, defaultPaid = true) {
  const isEdit = Boolean(job);
  const initialPaid = job ? job.isPaid : defaultPaid;
  let draft = {
    name: job ? job.name : "",
    isPaid: initialPaid,
    hourlyRate: job ? job.hourlyRate : (initialPaid ? 28000 : 0),
    colorHex: job ? job.colorHex : JOB_COLORS[initialPaid ? 0 : 1],
    autoStart: job && job.allowanceStartMinute != null ? minuteToTimeInput(job.allowanceStartMinute) : "06:00",
    autoEnd: job && job.allowanceEndMinute != null ? minuteToTimeInput(job.allowanceEndMinute) : "12:00",
    autoAmount: job ? (job.allowanceAmount || 0) : 0,
    alarmLead: job && job.defaultAlarmLeadMinutes != null ? String(job.defaultAlarmLeadMinutes) : "off"
  };

  const root = document.getElementById("modal-root");
  function renderJobModal() {
    root.innerHTML = `
      <div class="modal-backdrop" id="modal-backdrop">
        <div class="modal-sheet">
          <div class="sheet-handle"></div>
          <div class="row-between">
            <h2 class="card-title" style="font-size:17px;">${isEdit ? "Sửa danh mục" : "Thêm công việc hoặc lịch mới"}</h2>
            <button class="btn btn-sm" id="btn-close-modal" type="button">Đóng</button>
          </div>

          <div class="segmented">
            <button class="segmented-btn ${draft.isPaid ? "active" : ""}" data-paid-tab="1" type="button">Công việc có lương</button>
            <button class="segmented-btn ${!draft.isPaid ? "active" : ""}" data-paid-tab="0" type="button">Lịch học / Cá nhân</button>
          </div>

          <div class="field">
            <label>Tên hiển thị</label>
            <input id="j-name" class="input" type="text" placeholder="${draft.isPaid ? "Ví dụ: Phục vụ Cafe, Gia sư" : "Ví dụ: Lịch học ở trường, Đi chơi"}" value="${escapeHtml(draft.name)}" />
          </div>

          ${draft.isPaid ? `
            <div class="field">
              <label>Lương mỗi giờ (VNĐ/giờ)</label>
              <input id="j-rate" class="input" type="number" min="0" step="1000" value="${draft.hourlyRate}" />
            </div>

            <div class="card" style="padding:11px;">
              <strong style="font-size:13px;">${icon("sparkles", 14)} Phụ cấp tự điền theo khung giờ vào ca</strong>
              <div class="grid-2" style="margin-top:8px;">
                <div class="field">
                  <label>Bắt đầu từ</label>
                  <input id="j-auto-start" class="input" type="time" value="${draft.autoStart}" />
                </div>
                <div class="field">
                  <label>Đến trước</label>
                  <input id="j-auto-end" class="input" type="time" value="${draft.autoEnd}" />
                </div>
              </div>
              <div class="field" style="margin-top:8px;">
                <label>Số tiền phụ cấp tự động (VNĐ, nhập 0 nếu tắt)</label>
                <input id="j-auto-amount" class="input" type="number" min="0" step="1000" value="${draft.autoAmount}" />
              </div>
            </div>
          ` : ""}

          <div class="field">
            <label>${icon("alarm", 13)} Nhắc trước mặc định khi thêm lịch mới</label>
            <div class="chip-group">
              ${[["off", "Không đặt"], ["30", "30 phút"], ["45", "45 phút"], ["60", "60 phút"], ["90", "90 phút"]].map(([val, lbl]) =>
                `<button class="chip ${draft.alarmLead === val ? "active" : ""}" data-j-alarm="${val}" type="button">${lbl}</button>`
              ).join("")}
            </div>
          </div>

          <div class="field">
            <label>Màu phân biệt trên lịch</label>
            <div class="row wrap">
              ${JOB_COLORS.map((c) => `<button class="swatch ${draft.colorHex.toUpperCase() === c.toUpperCase() ? "active" : ""}" data-color="${c}" style="background:${c}" type="button"></button>`).join("")}
            </div>
          </div>

          <button id="btn-save-job" class="btn btn-primary btn-block" type="button">${icon("check", 16)} Lưu danh mục</button>
        </div>
      </div>
    `;

    root.querySelector("#btn-close-modal").onclick = closeModal;
    root.querySelector("#modal-backdrop").onclick = (e) => {
      if (e.target.id === "modal-backdrop") closeModal();
    };
    root.querySelectorAll("[data-paid-tab]").forEach((btn) => {
      btn.onclick = () => {
        draft.name = root.querySelector("#j-name").value;
        draft.isPaid = btn.getAttribute("data-paid-tab") === "1";
        renderJobModal();
      };
    });
    root.querySelectorAll("[data-j-alarm]").forEach((btn) => {
      btn.onclick = () => {
        draft.name = root.querySelector("#j-name").value;
        draft.alarmLead = btn.getAttribute("data-j-alarm");
        renderJobModal();
      };
    });
    root.querySelectorAll("[data-color]").forEach((btn) => {
      btn.onclick = () => {
        draft.colorHex = btn.getAttribute("data-color");
        root.querySelectorAll("[data-color]").forEach((b) => b.classList.toggle("active", b === btn));
      };
    });
    root.querySelector("#btn-save-job").onclick = async () => {
      const name = root.querySelector("#j-name").value.trim();
      if (!name) {
        showToast("Vui lòng nhập tên danh mục.");
        return;
      }
      const hourlyRate = draft.isPaid ? Math.max(0, Number(root.querySelector("#j-rate").value) || 0) : 0;
      const autoStartMin = draft.isPaid ? timeInputToMinute(root.querySelector("#j-auto-start").value) : null;
      const autoEndMin = draft.isPaid ? timeInputToMinute(root.querySelector("#j-auto-end").value) : null;
      const autoAmount = draft.isPaid ? Math.max(0, Number(root.querySelector("#j-auto-amount").value) || 0) : 0;
      const leadMinutes = draft.alarmLead === "off" ? null : sanitizeAlarmLeadMinutes(draft.alarmLead);

      const data = {
        name,
        isPaid: draft.isPaid,
        hourlyRate,
        colorHex: draft.colorHex,
        allowanceStartMinute: autoAmount > 0 ? autoStartMin : null,
        allowanceEndMinute: autoAmount > 0 ? autoEndMin : null,
        allowanceAmount: autoAmount,
        defaultAlarmLeadMinutes: leadMinutes
      };

      if (isEdit) {
        Object.assign(job, data);
      } else {
        state.jobs.push({ id: nextId(state.jobs), ...data, isActive: true });
      }
      closeModal();
      await persistAndRender();
      showToast("Đã lưu danh mục.");
    };
  }

  renderJobModal();
}

function openTemplateModal({ tpl = null, defaultJobId = null }) {
  const activeJobs = state.jobs.filter((j) => j.isActive);
  if (activeJobs.length === 0) {
    showToast("Hãy tạo ít nhất 1 công việc trước.");
    return;
  }
  const isEdit = Boolean(tpl);
  const root = document.getElementById("modal-root");
  const initJobId = tpl ? tpl.jobId : (defaultJobId || activeJobs[0].id);

  root.innerHTML = `
    <div class="modal-backdrop" id="modal-backdrop">
      <div class="modal-sheet">
        <div class="sheet-handle"></div>
        <div class="row-between">
          <h2 class="card-title" style="font-size:17px;">${isEdit ? "Sửa ca mẫu" : "Thêm ca mẫu tự điền"}</h2>
          <button class="btn btn-sm" id="btn-close-modal" type="button">Đóng</button>
        </div>
        <div class="field">
          <label>Tên mẫu ca</label>
          <input id="t-name" class="input" type="text" placeholder="Ví dụ: Ca 1 sáng, Ca tối" value="${escapeHtml(tpl ? tpl.name : "")}" />
        </div>
        <div class="field">
          <label>Công việc / Lịch</label>
          <select id="t-job">
            ${activeJobs.map((j) => `<option value="${j.id}" ${j.id === initJobId ? "selected" : ""}>${escapeHtml(j.name)}</option>`).join("")}
          </select>
        </div>
        <div class="grid-2">
          <div class="field">
            <label>Giờ bắt đầu</label>
            <input id="t-start" class="input" type="time" value="${minuteToTimeInput(tpl ? tpl.startMinuteOfDay : 420)}" />
          </div>
          <div class="field">
            <label>Giờ kết thúc</label>
            <input id="t-end" class="input" type="time" value="${minuteToTimeInput(tpl ? (tpl.endMinuteOfDay % 1440) : 840)}" />
          </div>
        </div>
        <div class="grid-2">
          <div class="field">
            <label>Phụ cấp mặc định (VNĐ)</label>
            <input id="t-allow" class="input" type="number" min="0" step="1000" value="${tpl ? (tpl.defaultAllowance || 0) : 0}" />
          </div>
          <div class="field">
            <label>Báo thức (phút trước ca)</label>
            <select id="t-alarm">
              <option value="inherit" ${!tpl || (tpl.alarmLeadMinutes == null && !tpl.disableAlarm) ? "selected" : ""}>Theo cài đặt công việc</option>
              <option value="off" ${tpl && tpl.disableAlarm ? "selected" : ""}>Tắt nhắc ca này</option>
              <option value="30" ${tpl && tpl.alarmLeadMinutes === 30 ? "selected" : ""}>Trước 30 phút</option>
              <option value="45" ${tpl && tpl.alarmLeadMinutes === 45 ? "selected" : ""}>Trước 45 phút</option>
              <option value="60" ${tpl && tpl.alarmLeadMinutes === 60 ? "selected" : ""}>Trước 60 phút</option>
            </select>
          </div>
        </div>
        <button id="btn-save-tpl" class="btn btn-primary btn-block" type="button">${icon("check", 16)} Lưu mẫu ca</button>
      </div>
    </div>
  `;

  root.querySelector("#btn-close-modal").onclick = closeModal;
  root.querySelector("#modal-backdrop").onclick = (e) => {
    if (e.target.id === "modal-backdrop") closeModal();
  };
  root.querySelector("#btn-save-tpl").onclick = async () => {
    const name = root.querySelector("#t-name").value.trim();
    const jobId = Number(root.querySelector("#t-job").value);
    const startMin = timeInputToMinute(root.querySelector("#t-start").value);
    const endMin = timeInputToMinute(root.querySelector("#t-end").value);
    const defaultAllowance = Math.max(0, Number(root.querySelector("#t-allow").value) || 0);
    const alarmSel = root.querySelector("#t-alarm").value;
    if (!name || startMin == null || endMin == null) {
      showToast("Vui lòng nhập đầy đủ tên và khung giờ mẫu ca.");
      return;
    }
    const normalizedEnd = endMin <= startMin ? endMin + 1440 : endMin;
    const data = {
      name,
      jobId,
      startMinuteOfDay: startMin,
      endMinuteOfDay: normalizedEnd,
      defaultAllowance,
      disableAlarm: alarmSel === "off",
      alarmLeadMinutes: (alarmSel !== "inherit" && alarmSel !== "off") ? Number(alarmSel) : null
    };
    if (isEdit) {
      Object.assign(tpl, data);
    } else {
      state.shiftTemplates.push({ id: nextId(state.shiftTemplates), ...data });
    }
    closeModal();
    await persistAndRender();
    showToast(isEdit ? "Đã cập nhật ca mẫu." : "Đã thêm ca mẫu.");
  };
}

function openAdjustmentModal(defaultJobId = null) {
  const paidJobs = state.jobs.filter((j) => j.isActive && j.isPaid);
  if (paidJobs.length === 0) {
    showToast("Hãy tạo ít nhất 1 công việc có lương trước.");
    return;
  }
  const initJobId = defaultJobId || paidJobs[0].id;
  const root = document.getElementById("modal-root");
  root.innerHTML = `
    <div class="modal-backdrop" id="modal-backdrop">
      <div class="modal-sheet">
        <div class="sheet-handle"></div>
        <div class="row-between">
          <h2 class="card-title" style="font-size:17px;">Thưởng hoặc khấu trừ (${escapeHtml(formatMonthTitle(ui.payrollMonth))})</h2>
          <button class="btn btn-sm" id="btn-close-modal" type="button">Đóng</button>
        </div>
        <div class="field">
          <label>Công việc</label>
          <select id="a-job">
            ${paidJobs.map((j) => `<option value="${j.id}" ${j.id === initJobId ? "selected" : ""}>${escapeHtml(j.name)}</option>`).join("")}
          </select>
        </div>
        <div class="field">
          <label>Nội dung</label>
          <input id="a-title" class="input" type="text" placeholder="Ví dụ: Thưởng chuyên cần, Phụ cấp gửi xe" />
        </div>
        <div class="field">
          <label>Số tiền (VNĐ, nhập số âm nếu là khấu trừ)</label>
          <input id="a-amount" class="input" type="number" step="1000" value="100000" />
        </div>
        <button id="btn-save-adj" class="btn btn-primary btn-block" type="button">${icon("check", 16)} Lưu khoản điều chỉnh</button>
      </div>
    </div>
  `;

  root.querySelector("#btn-close-modal").onclick = closeModal;
  root.querySelector("#modal-backdrop").onclick = (e) => {
    if (e.target.id === "modal-backdrop") closeModal();
  };
  root.querySelector("#btn-save-adj").onclick = async () => {
    const title = root.querySelector("#a-title").value.trim();
    const jobId = Number(root.querySelector("#a-job").value);
    const amount = Number(root.querySelector("#a-amount").value) || 0;
    if (!title) {
      showToast("Vui lòng nhập nội dung.");
      return;
    }
    state.adjustments.push({
      id: nextId(state.adjustments),
      jobId,
      yearMonth: ui.payrollMonth,
      title,
      amount
    });
    closeModal();
    await persistAndRender();
    showToast("Đã thêm khoản điều chỉnh.");
  };
}

function openRestoreConfirmModal(restored) {
  const root = document.getElementById("modal-root");
  root.innerHTML = `
    <div class="modal-backdrop" id="modal-backdrop">
      <div class="modal-sheet">
        <div class="sheet-handle"></div>
        <h2 class="card-title" style="font-size:17px;">Xác nhận khôi phục dữ liệu</h2>
        <div class="muted">
          Bản sao lưu chứa <strong>${restored.jobs.length}</strong> danh mục, <strong>${restored.shifts.length}</strong> ca, <strong>${restored.shiftTemplates.length}</strong> ca mẫu và <strong>${restored.monthlyAdjustments.length}</strong> khoản tháng.
          Dữ liệu hiện tại trên trình duyệt sẽ được thay thế bằng bản sao lưu này.
        </div>
        <div class="grid-2">
          <button class="btn" id="btn-cancel-restore" type="button">Hủy</button>
          <button class="btn btn-primary" id="btn-confirm-restore" type="button">Ghi đè và Khôi phục</button>
        </div>
      </div>
    </div>
  `;
  root.querySelector("#btn-cancel-restore").onclick = closeModal;
  root.querySelector("#modal-backdrop").onclick = (e) => {
    if (e.target.id === "modal-backdrop") closeModal();
  };
  root.querySelector("#btn-confirm-restore").onclick = async () => {
    state = {
      ...state,
      schemaVersion: CURRENT_SCHEMA_VERSION,
      jobs: restored.jobs,
      shifts: restored.shifts,
      adjustments: restored.monthlyAdjustments || [],
      shiftTemplates: restored.shiftTemplates || []
    };
    closeModal();
    await persistAndRender();
    showToast("Đã khôi phục dữ liệu thành công.");
  };
}

function openPinSetupModal(isEnabling) {
  const root = document.getElementById("modal-root");
  root.innerHTML = `
    <div class="modal-backdrop" id="modal-backdrop">
      <div class="modal-sheet">
        <div class="sheet-handle"></div>
        <h2 class="card-title" style="font-size:17px;">${isEnabling ? "Đặt mã PIN bảo vệ Bảng lương" : "Tắt khóa mã PIN Bảng lương"}</h2>
        <div class="muted">${isEnabling ? "Nhập 4 chữ số để khóa tab Bảng lương trên trình duyệt này." : "Nhập lại mã PIN hiện tại để xác nhận tắt khóa."}</div>
        <input id="pin-input" class="input" type="password" inputmode="numeric" maxlength="4" placeholder="Nhập 4 chữ số (VD: 1234)" style="text-align:center;font-size:20px;letter-spacing:8px;" />
        <div class="grid-2">
          <button class="btn" id="btn-pin-cancel" type="button">Hủy</button>
          <button class="btn btn-primary" id="btn-pin-ok" type="button">${isEnabling ? "Bật khóa PIN" : "Xác nhận tắt"}</button>
        </div>
      </div>
    </div>
  `;

  root.querySelector("#btn-pin-cancel").onclick = () => {
    closeModal();
    render();
  };
  root.querySelector("#btn-pin-ok").onclick = async () => {
    const val = root.querySelector("#pin-input").value.trim();
    if (!/^\d{4}$/.test(val)) {
      showToast("Mã PIN phải gồm đúng 4 chữ số.");
      return;
    }
    const hashed = await hashPin(val);
    if (isEnabling) {
      state.settings.payrollPinHash = hashed;
      ui.payrollUnlocked = true;
      closeModal();
      await persistAndRender();
      showToast("Đã bật khóa PIN cho tab Bảng lương.");
    } else {
      if (hashed !== state.settings.payrollPinHash) {
        showToast("Mã PIN không đúng.");
        return;
      }
      state.settings.payrollPinHash = null;
      ui.payrollUnlocked = true;
      closeModal();
      await persistAndRender();
      showToast("Đã tắt khóa PIN Bảng lương.");
    }
  };
}

function checkBrowserShiftReminder() {
  if (!state.settings || !state.settings.browserRemindersEnabled) return;
  if (typeof Notification === "undefined" || Notification.permission !== "granted") return;

  const now = new Date();
  const today = toLocalIsoDate(now);
  const nowMin = now.getHours() * 60 + now.getMinutes();
  const jobsMap = getJobsMap();

  for (const s of getShiftsForDate(today)) {
    if (s.status !== "PLANNED" || s.alarmMinuteOfDay == null) continue;
    if (isPreviousDayAlarm(s.startMinuteOfDay, s.alarmMinuteOfDay)) continue;
    const key = `${s.date}:${s.id}:${s.alarmMinuteOfDay}`;
    if (nowMin >= s.alarmMinuteOfDay && nowMin <= s.alarmMinuteOfDay + 2 && lastNotifiedShiftKey !== key) {
      lastNotifiedShiftKey = key;
      const job = jobsMap.get(s.jobId);
      const title = job ? job.name : "Lịch sắp tới";
      new Notification(`Nhắc lịch: ${title}`, {
        body: `Giờ vào ca: ${formatTimeRange(s.startMinuteOfDay, s.endMinuteOfDay)}`
      });
    }
  }
}

function bindGlobalEvents() {
  document.getElementById("btn-quick-add").onclick = () => {
    openShiftModal({ defaultDate: ui.tab === "schedule" ? ui.selectedDate : todayIso, forceMode: "create" });
  };

  document.querySelectorAll(".nav-item[data-tab]").forEach((btn) => {
    btn.onclick = () => {
      ui.tab = btn.getAttribute("data-tab");
      render();
      window.scrollTo({ top: 0, behavior: "instant" });
    };
  });

  const main = document.getElementById("main-content");
  main.addEventListener("click", async (e) => {
    const target = e.target.closest("[data-action]");
    if (!target) return;
    const action = target.getAttribute("data-action");
    const jobsMap = getJobsMap();

    if (action === "go-tab") {
      ui.tab = target.getAttribute("data-tab");
      render();
      window.scrollTo({ top: 0, behavior: "instant" });
    } else if (action === "open-add-shift") {
      openShiftModal({ defaultDate: target.getAttribute("data-date") || ui.selectedDate, forceMode: "create" });
    } else if (action === "complete-shift-prompt") {
      const shift = state.shifts.find((s) => s.id === Number(target.getAttribute("data-id")));
      if (shift) openShiftModal({ shift, forceMode: "complete" });
    } else if (action === "edit-shift") {
      const shift = state.shifts.find((s) => s.id === Number(target.getAttribute("data-id")));
      if (shift) openShiftModal({ shift, forceMode: "edit" });
    } else if (action === "export-shift-ics") {
      const shift = state.shifts.find((s) => s.id === Number(target.getAttribute("data-id")));
      if (shift) {
        const ics = generateShiftIcs([shift], Object.fromEntries(jobsMap));
        downloadBlob(`workpay-nhac-lich-${shift.date}.ics`, ics, "text/calendar;charset=utf-8");
        showToast("Đã tải file nhắc lịch (.ics) để thêm vào Đồng hồ / Lịch máy.");
      }
    } else if (action === "export-day-ics") {
      const dateStr = target.getAttribute("data-date");
      const dayShifts = getShiftsForDate(dateStr);
      if (dayShifts.length > 0) {
        const ics = generateShiftIcs(dayShifts, Object.fromEntries(jobsMap));
        downloadBlob(`workpay-lich-${dateStr}.ics`, ics, "text/calendar;charset=utf-8");
        showToast(`Đã tải ${dayShifts.length} lịch ngày ${dateStr} (.ics).`);
      }
    } else if (action === "export-month-ics") {
      const ym = target.getAttribute("data-month") || ui.exportMonth;
      const monthShifts = state.shifts.filter((s) => s.date.startsWith(`${ym}-`));
      if (monthShifts.length === 0) {
        showToast("Tháng này chưa có lịch để xuất.");
      } else {
        const ics = generateShiftIcs(monthShifts, Object.fromEntries(jobsMap));
        downloadBlob(`workpay-lich-${ym}.ics`, ics, "text/calendar;charset=utf-8");
        showToast(`Đã tải ${monthShifts.length} lịch tháng ${ym} (.ics).`);
      }
    } else if (action === "select-date") {
      ui.selectedDate = target.getAttribute("data-date");
      render();
    } else if (action === "set-schedule-mode") {
      ui.scheduleMode = target.getAttribute("data-mode");
      render();
    } else if (action === "open-wallpaper") {
      openWallpaperStudioModal({
        state,
        todayIso,
        selectedDate: ui.selectedDate,
        iconStyle: state.settings.iconStyle || "rounded",
        onSaveSettings: async (patch) => {
          state.settings = { ...state.settings, ...patch };
          await saveAppData(state);
        },
        onToast: showToast,
        onClose: closeModal
      });
    } else if (action === "open-scan") {
      openScheduleScanModal({
        state,
        anchorDate: ui.selectedDate,
        iconStyle: state.settings.iconStyle || "rounded",
        onImportShifts: async (newShifts) => {
          for (const item of newShifts) {
            state.shifts.push({ id: nextId(state.shifts), ...item });
          }
          closeModal();
          await persistAndRender();
          showToast(`Đã thêm ${newShifts.length} lịch vào tuần.`);
        },
        onToast: showToast,
        onClose: closeModal
      });
    } else if (action === "pin-key") {
      const k = target.getAttribute("data-key");
      ui.pinError = "";
      if (k === "Xóa") ui.pinBuffer = "";
      else if (k === "⌫") ui.pinBuffer = ui.pinBuffer.slice(0, -1);
      else if (ui.pinBuffer.length < 4) ui.pinBuffer += k;

      if (ui.pinBuffer.length === 4) {
        const hashed = await hashPin(ui.pinBuffer);
        if (hashed === state.settings.payrollPinHash) {
          ui.payrollUnlocked = true;
          ui.pinBuffer = "";
        } else {
          ui.pinError = "Mã PIN chưa đúng. Hãy thử lại.";
          ui.pinBuffer = "";
        }
      }
      render();
    } else if (action === "lock-payroll") {
      ui.payrollUnlocked = false;
      ui.pinBuffer = "";
      render();
    } else if (action === "change-payroll-month") {
      ui.payrollMonth = shiftMonth(ui.payrollMonth, Number(target.getAttribute("data-delta")));
      render();
    } else if (action === "jump-current-month") {
      ui.payrollMonth = todayIso.slice(0, 7);
      render();
    } else if (action === "change-export-month") {
      ui.exportMonth = shiftMonth(ui.exportMonth, Number(target.getAttribute("data-delta")));
      render();
    } else if (action === "open-add-adjustment") {
      const jid = target.getAttribute("data-job-id");
      openAdjustmentModal(jid ? Number(jid) : null);
    } else if (action === "delete-adjustment") {
      const id = Number(target.getAttribute("data-id"));
      state.adjustments = state.adjustments.filter((a) => a.id !== id);
      await persistAndRender();
      showToast("Đã xóa khoản điều chỉnh.");
    } else if (action === "set-theme") {
      state.settings.theme = target.getAttribute("data-theme");
      applyTheme();
      await persistAndRender();
    } else if (action === "set-accent") {
      state.settings.accent = target.getAttribute("data-accent");
      applyTheme();
      await persistAndRender();
    } else if (action === "set-icon-style") {
      state.settings.iconStyle = target.getAttribute("data-style");
      applyTheme();
      await persistAndRender();
    } else if (action === "open-add-job") {
      openJobModal(null, target.getAttribute("data-paid") !== "0");
    } else if (action === "edit-job") {
      const job = jobsMap.get(Number(target.getAttribute("data-id")));
      if (job) openJobModal(job);
    } else if (action === "toggle-job") {
      const job = jobsMap.get(Number(target.getAttribute("data-id")));
      if (job) {
        job.isActive = !job.isActive;
        await persistAndRender();
      }
    } else if (action === "delete-job") {
      const id = Number(target.getAttribute("data-id"));
      state.jobs = state.jobs.filter((j) => j.id !== id);
      state.shiftTemplates = state.shiftTemplates.filter((t) => t.jobId !== id);
      await persistAndRender();
      showToast("Đã xóa danh mục.");
    } else if (action === "toggle-show-inactive") {
      ui.showInactiveJobs = !ui.showInactiveJobs;
      render();
    } else if (action === "open-add-template") {
      const jid = target.getAttribute("data-job-id");
      openTemplateModal({ defaultJobId: jid ? Number(jid) : null });
    } else if (action === "edit-template") {
      const tpl = state.shiftTemplates.find((t) => t.id === Number(target.getAttribute("data-id")));
      if (tpl) openTemplateModal({ tpl });
    } else if (action === "delete-template") {
      const id = Number(target.getAttribute("data-id"));
      state.shiftTemplates = state.shiftTemplates.filter((t) => t.id !== id);
      await persistAndRender();
      showToast("Đã xóa mẫu ca.");
    } else if (action === "export-json") {
      const json = serializeBackup({ ...state, monthlyAdjustments: state.adjustments });
      downloadBlob(`workpay_backup_${todayIso}.json`, json, "application/json;charset=utf-8");
      showToast("Đã xuất file sao lưu JSON.");
    } else if (action === "export-xlsx") {
      const ym = target.getAttribute("data-month") || ui.payrollMonth;
      const bytes = generateMonthlyXlsxBytes(ym, state.jobs, state.shifts, state.adjustments, state.shiftTemplates, todayIso);
      downloadBlob(
        `bang_luong_${ym}.xlsx`,
        bytes,
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
      );
      showToast("Đã xuất bảng công Excel (.xlsx) thành công!");
    } else if (action === "export-csv") {
      const ym = target.getAttribute("data-month") || ui.exportMonth;
      const csv = generateMonthlyCsv(ym, state.jobs, state.shifts, state.adjustments);
      downloadBlob(`bang_cong_${ym}.csv`, csv, "text/csv;charset=utf-8");
      showToast("Đã xuất bảng công CSV.");
    }
  });

  main.addEventListener("change", async (e) => {
    if (!e.target) return;
    if (e.target.id === "input-import-json") {
      const file = e.target.files && e.target.files[0];
      if (!file) return;
      try {
        const text = await file.text();
        const restored = deserializeBackup(text);
        openRestoreConfirmModal(restored);
      } catch (err) {
        showToast(err && err.message ? err.message : "File JSON không hợp lệ hoặc bị hỏng.");
      }
      e.target.value = "";
    } else if (e.target.id === "chk-pin-lock") {
      const wantEnable = e.target.checked;
      e.target.checked = Boolean(state.settings.payrollPinHash);
      openPinSetupModal(wantEnable);
    } else if (e.target.id === "chk-browser-notif") {
      const want = e.target.checked;
      if (!want) {
        state.settings.browserRemindersEnabled = false;
        await persistAndRender();
        showToast("Đã tắt nhắc lịch trên trình duyệt.");
        return;
      }
      if (typeof Notification === "undefined") {
        e.target.checked = false;
        showToast("Trình duyệt không hỗ trợ Web Notification; hãy dùng nút Tải lịch (.ics).");
        return;
      }
      const perm = await Notification.requestPermission();
      if (perm === "granted") {
        state.settings.browserRemindersEnabled = true;
        await persistAndRender();
        showToast("Đã bật nhắc lịch trên trình duyệt khi mở app.");
      } else {
        e.target.checked = false;
        state.settings.browserRemindersEnabled = false;
        showToast("Bạn chưa cấp quyền thông báo trình duyệt.");
      }
    }
  });
}

function normalizeLoadedJob(j) {
  const hourlyRate = Math.max(0, Number(j.hourlyRate) || 0);
  const isPaid = typeof j.isPaid === "boolean" ? j.isPaid : hourlyRate > 0;
  return {
    ...j,
    hourlyRate,
    isPaid,
    isActive: j.isActive !== false,
    allowanceStartMinute: j.allowanceStartMinute ?? j.autoAllowanceStartMinute ?? null,
    allowanceEndMinute: j.allowanceEndMinute ?? j.autoAllowanceEndMinute ?? null,
    allowanceAmount: Number(j.allowanceAmount ?? j.autoAllowanceAmount ?? 0),
    defaultAlarmLeadMinutes: sanitizeAlarmLeadMinutes(j.defaultAlarmLeadMinutes)
  };
}

async function init() {
  const defaults = createDefaultState();
  const saved = await loadAppData();
  if (saved && Array.isArray(saved.jobs)) {
    const loadedShifts = Array.isArray(saved.shifts) ? saved.shifts : [];
    const loadedAdjustments = Array.isArray(saved.adjustments)
      ? saved.adjustments
      : (Array.isArray(saved.monthlyAdjustments) ? saved.monthlyAdjustments : []);
    const loadedTemplates = Array.isArray(saved.shiftTemplates) ? saved.shiftTemplates : defaults.shiftTemplates;
    state = {
      ...defaults,
      ...saved,
      jobs: saved.jobs.map(normalizeLoadedJob),
      shifts: loadedShifts,
      adjustments: loadedAdjustments,
      shiftTemplates: loadedTemplates,
      settings: {
        ...defaults.settings,
        ...(saved.settings || {})
      }
    };
  } else {
    await saveAppData(state);
  }

  if (window.matchMedia) {
    window.matchMedia("(prefers-color-scheme: dark)").addEventListener("change", applyTheme);
  }
  document.addEventListener("visibilitychange", () => {
    if (!document.hidden) {
      todayIso = toLocalIsoDate(new Date());
      checkBrowserShiftReminder();
    }
  });
  setInterval(() => {
    if (!document.hidden) checkBrowserShiftReminder();
  }, 45000);

  applyTheme();
  bindGlobalEvents();
  render();
  checkBrowserShiftReminder();
}

init();
