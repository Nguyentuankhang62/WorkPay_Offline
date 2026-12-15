import {
  CURRENT_SCHEMA_VERSION,
  formatVnd,
  formatMinuteOfDay,
  formatTimeRange,
  formatDurationMinutes,
  parseLocalIsoDate,
  toLocalIsoDate,
  addDaysIso,
  dayOfWeekIso,
  shortDayOfWeekVi,
  formatVietnameseDate,
  computeAutoAllowance,
  resolveEffectiveAllowance,
  calculateShiftPay,
  calculateMonthlyReport,
  findConflicts,
  generateWeeklyDates,
  serializeBackup,
  deserializeBackup,
  generateMonthlyCsv
} from "./logic.js";
import { loadAppData, saveAppData } from "./db.js";

const JOB_COLORS = [
  "#0a6b4c",
  "#2563eb",
  "#d97706",
  "#dc2626",
  "#7c3aed",
  "#0891b2",
  "#db2777",
  "#475569"
];

const ACCENT_PRESETS = [
  { id: "emerald", label: "Ngọc lục", hex: "#0a6b4c" },
  { id: "indigo", label: "Chàm", hex: "#3f51b5" },
  { id: "amber", label: "Hổ phách", hex: "#b45309" },
  { id: "rose", label: "Đỏ hồng", hex: "#be123c" },
  { id: "teal", label: "Xanh ngọc", hex: "#0f766e" },
  { id: "slate", label: "Xám đá", hex: "#334155" }
];

const TIME_PRESETS = [360, 420, 480, 720, 840, 1020, 1080, 1260, 1320];

function createDefaultState() {
  return {
    schemaVersion: CURRENT_SCHEMA_VERSION,
    jobs: [
      {
        id: 1,
        name: "Phục vụ Cafe",
        hourlyRate: 28000,
        colorHex: "#0a6b4c",
        isPaid: true,
        isActive: true,
        allowanceStartMinute: 360,
        allowanceEndMinute: 720,
        allowanceAmount: 15000
      },
      {
        id: 2,
        name: "Lịch học",
        hourlyRate: 0,
        colorHex: "#2563eb",
        isPaid: false,
        isActive: true,
        allowanceStartMinute: null,
        allowanceEndMinute: null,
        allowanceAmount: 0
      },
      {
        id: 3,
        name: "Lịch cá nhân",
        hourlyRate: 0,
        colorHex: "#7c3aed",
        isPaid: false,
        isActive: true,
        allowanceStartMinute: null,
        allowanceEndMinute: null,
        allowanceAmount: 0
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
        defaultAllowance: 0
      }
    ],
    settings: {
      theme: "light",
      accent: "emerald",
      iconStyle: "outline"
    }
  };
}

const todayIso = toLocalIsoDate(new Date());

const ui = {
  tab: "today",
  scheduleMode: "week",
  selectedDate: todayIso,
  payrollMonth: todayIso.slice(0, 7)
};

let state = createDefaultState();
let toastTimer = null;

function nextId(items) {
  let maxId = 0;
  for (const item of items) {
    if (typeof item.id === "number" && item.id > maxId) {
      maxId = item.id;
    }
  }
  return maxId + 1;
}

function showToast(message) {
  const el = document.getElementById("toast");
  if (!el) return;
  el.textContent = message;
  el.classList.remove("hidden");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    el.classList.add("hidden");
  }, 2600);
}

function applyTheme() {
  const settings = state.settings || { theme: "light", accent: "emerald", iconStyle: "outline" };
  document.documentElement.setAttribute("data-theme", settings.theme || "light");
  document.documentElement.setAttribute("data-accent", settings.accent || "emerald");
  const metaTheme = document.querySelector('meta[name="theme-color"]');
  if (metaTheme) {
    const preset = ACCENT_PRESETS.find((p) => p.id === settings.accent);
    metaTheme.setAttribute("content", settings.theme === "dark" ? "#0e1412" : (preset ? preset.hex : "#0a6b4c"));
  }
  renderNavIcons();
}

function getNavSvg(name, style) {
  const filled = style === "filled";
  const strokeW = style === "minimal" ? "1.5" : "2";
  const fillAttr = filled ? "currentColor" : "none";
  const paths = {
    today: `<rect x="3" y="4" width="18" height="17" rx="3" fill="${fillAttr}" stroke="currentColor" stroke-width="${strokeW}"/><path d="M8 2v4M16 2v4M3 10h18" stroke="${filled ? "var(--bg)" : "currentColor"}" stroke-width="${strokeW}" stroke-linecap="round"/>`,
    schedule: `<circle cx="12" cy="12" r="9" fill="${fillAttr}" stroke="currentColor" stroke-width="${strokeW}"/><path d="M12 7v5l3 2" stroke="${filled ? "var(--bg)" : "currentColor"}" stroke-width="${strokeW}" stroke-linecap="round"/>`,
    payroll: `<rect x="2" y="5" width="20" height="14" rx="2.5" fill="${fillAttr}" stroke="currentColor" stroke-width="${strokeW}"/><circle cx="12" cy="12" r="2.5" stroke="${filled ? "var(--bg)" : "currentColor"}" stroke-width="${strokeW}"/>`,
    jobs: `<path d="M9 6V4h6v2M3 8h18v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8Z" fill="${fillAttr}" stroke="currentColor" stroke-width="${strokeW}" stroke-linejoin="round"/>`
  };
  return `<svg width="20" height="20" viewBox="0 0 24 24" fill="none">${paths[name] || ""}</svg>`;
}

function renderNavIcons() {
  const style = (state.settings && state.settings.iconStyle) || "outline";
  document.querySelectorAll(".nav-icon[data-icon]").forEach((el) => {
    const name = el.getAttribute("data-icon");
    el.innerHTML = getNavSvg(name, style);
  });
}

async function persistAndRender() {
  await saveAppData(state);
  render();
}

function getJobsMap() {
  const map = new Map();
  for (const job of state.jobs) {
    map.set(job.id, job);
  }
  return map;
}

function getShiftsForDate(dateStr) {
  return state.shifts
    .filter((s) => s.date === dateStr)
    .sort((a, b) => a.startMinuteOfDay - b.startMinuteOfDay);
}

function escapeHtml(str) {
  return String(str ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function shiftDurationMinutes(start, end) {
  return end > start ? end - start : (1440 - start) + end;
}

function renderShiftCard(shift, jobsMap) {
  const job = jobsMap.get(shift.jobId);
  const jobName = job ? job.name : "Công việc đã xóa";
  const jobColor = job ? job.colorHex : "#64748b";
  const isPlanned = shift.status === "PLANNED";
  const isUnpaid = (shift.hourlyRateSnapshot || 0) === 0 && (shift.bonusAmount || 0) === 0;
  const duration = formatDurationMinutes(shiftDurationMinutes(shift.startMinuteOfDay, shift.endMinuteOfDay));
  const payText = isUnpaid ? "Không tính lương" : formatVnd(calculateShiftPay(shift));
  const overnightTag = shift.endMinuteOfDay <= shift.startMinuteOfDay ? " (qua ngày)" : "";

  return `
    <div class="shift-card ${isPlanned ? "planned" : "completed"}" style="--job-color: ${escapeHtml(jobColor)}">
      <div class="row-between">
        <div>
          <strong>${escapeHtml(jobName)}</strong>
          <div class="muted">${escapeHtml(formatTimeRange(shift.startMinuteOfDay, shift.endMinuteOfDay))}${overnightTag} · ${escapeHtml(duration)}</div>
        </div>
        <span class="badge ${isPlanned ? "badge-planned" : "badge-completed"}">${isPlanned ? "Dự kiến" : "Đã chốt"}</span>
      </div>
      <div class="row-between wrap">
        <div>
          <strong>${escapeHtml(payText)}</strong>
          ${shift.bonusAmount > 0 ? `<span class="muted"> (Phụ cấp/Thưởng: ${escapeHtml(formatVnd(shift.bonusAmount))})</span>` : ""}
          ${shift.multiplier && shift.multiplier !== 1 ? `<span class="muted"> · Hệ số ${shift.multiplier}x</span>` : ""}
        </div>
        <div class="row">
          ${isPlanned ? `<button class="btn btn-primary btn-sm" data-action="complete-shift" data-id="${shift.id}" type="button">Chốt ca</button>` : ""}
          <button class="btn btn-sm" data-action="edit-shift" data-id="${shift.id}" type="button">Sửa</button>
          <button class="btn btn-danger btn-sm" data-action="delete-shift" data-id="${shift.id}" type="button">Xóa</button>
        </div>
      </div>
      ${shift.note ? `<div class="muted">Ghi chú: ${escapeHtml(shift.note)}</div>` : ""}
    </div>
  `;
}

function renderTodayTab(jobsMap) {
  const todayShifts = getShiftsForDate(todayIso);
  const tomorrowIso = addDaysIso(todayIso, 1);
  const tomorrowShifts = getShiftsForDate(tomorrowIso);

  let todayCompleted = 0;
  let todayPlanned = 0;
  for (const s of todayShifts) {
    const pay = calculateShiftPay(s);
    if (s.status === "COMPLETED") todayCompleted += pay;
    else todayPlanned += pay;
  }

  return `
    <section class="hero-card">
      <div class="muted">Hôm nay · ${escapeHtml(formatVietnameseDate(todayIso))}</div>
      <div class="hero-value">${escapeHtml(formatVnd(todayCompleted))}</div>
      <div class="muted">Đã chốt hôm nay · Dự kiến thêm: ${escapeHtml(formatVnd(todayPlanned))}</div>
    </section>

    <section class="card">
      <div class="card-header">
        <h2 class="card-title">Lịch hôm nay (${todayShifts.length} ca)</h2>
        <button class="btn btn-primary btn-sm" data-action="open-add-shift" data-date="${todayIso}" type="button">+ Nhập ca bù / Thêm ca</button>
      </div>
      <div class="shift-list">
        ${todayShifts.length > 0 ? todayShifts.map((s) => renderShiftCard(s, jobsMap)).join("") : `<div class="muted">Hôm nay chưa có ca nào. Bấm "+ Nhập ca bù / Thêm ca" để thêm nhanh.</div>`}
      </div>
    </section>

    <section class="card">
      <div class="card-header">
        <h2 class="card-title">Ngày mai · ${escapeHtml(formatVietnameseDate(tomorrowIso))}</h2>
        <span class="muted">${tomorrowShifts.length} ca</span>
      </div>
      <div class="shift-list">
        ${tomorrowShifts.length > 0 ? tomorrowShifts.map((s) => renderShiftCard(s, jobsMap)).join("") : `<div class="muted">Ngày mai chưa có lịch nào.</div>`}
      </div>
    </section>
  `;
}

function getMondayOfWeek(dateStr) {
  const dow = dayOfWeekIso(dateStr);
  return addDaysIso(dateStr, -(dow - 1));
}

function renderDotsForDate(dateStr, jobsMap) {
  const shifts = getShiftsForDate(dateStr).slice(0, 3);
  if (shifts.length === 0) return `<div class="dot-row"></div>`;
  return `<div class="dot-row">${shifts.map((s) => {
    const job = jobsMap.get(s.jobId);
    const color = job ? job.colorHex : "#64748b";
    return `<span class="dot" style="background:${escapeHtml(color)}"></span>`;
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

  const prevWeek = addDaysIso(monday, -7);
  const nextWeek = addDaysIso(monday, 7);
  return `
    <div class="row-between" style="margin-bottom: 10px;">
      <button class="btn btn-sm" data-action="select-date" data-date="${prevWeek}" type="button">&lt; Tuần trước</button>
      <button class="btn btn-sm" data-action="select-date" data-date="${todayIso}" type="button">Hôm nay</button>
      <button class="btn btn-sm" data-action="select-date" data-date="${nextWeek}" type="button">Tuần sau &gt;</button>
    </div>
    <div class="week-strip">${days.join("")}</div>
  `;
}

function renderMonthGrid(jobsMap) {
  const yearMonth = ui.selectedDate.slice(0, 7);
  const [y, m] = yearMonth.split("-").map(Number);
  const firstOfMonth = `${yearMonth}-01`;
  const startDow = dayOfWeekIso(firstOfMonth);
  const gridStart = addDaysIso(firstOfMonth, -(startDow - 1));
  const cells = [];
  const heads = ["T.2", "T.3", "T.4", "T.5", "T.6", "T.7", "CN"]
    .map((h) => `<div class="month-head">${h}</div>`)
    .join("");

  for (let i = 0; i < 42; i++) {
    const d = addDaysIso(gridStart, i);
    const inMonth = d.slice(0, 7) === yearMonth;
    const isSelected = d === ui.selectedDate;
    cells.push(`
      <button class="month-cell ${inMonth ? "" : "other-month"} ${isSelected ? "selected" : ""}" data-action="select-date" data-date="${d}" type="button">
        <span>${Number(d.slice(8, 10))}</span>
        ${renderDotsForDate(d, jobsMap)}
      </button>
    `);
  }

  const prevMonthDate = toLocalIsoDate(new Date(y, m - 2, 1));
  const nextMonthDate = toLocalIsoDate(new Date(y, m, 1));
  return `
    <div class="row-between" style="margin-bottom: 10px;">
      <button class="btn btn-sm" data-action="select-date" data-date="${prevMonthDate}" type="button">&lt; Tháng trước</button>
      <strong>Tháng ${String(m).padStart(2, "0")}/${y}</strong>
      <button class="btn btn-sm" data-action="select-date" data-date="${nextMonthDate}" type="button">Tháng sau &gt;</button>
    </div>
    <div class="month-grid">${heads}${cells.join("")}</div>
  `;
}

function renderScheduleTab(jobsMap) {
  const dayShifts = getShiftsForDate(ui.selectedDate);
  return `
    <section class="card">
      <div class="row-between" style="margin-bottom: 10px;">
        <div class="chip-group">
          <button class="chip ${ui.scheduleMode === "week" ? "active" : ""}" data-action="set-schedule-mode" data-mode="week" type="button">Theo tuần</button>
          <button class="chip ${ui.scheduleMode === "month" ? "active" : ""}" data-action="set-schedule-mode" data-mode="month" type="button">Theo tháng</button>
        </div>
        <button class="btn btn-sm" data-action="open-wallpaper" type="button">Ảnh lịch màn hình khóa</button>
      </div>
      ${ui.scheduleMode === "week" ? renderWeekStrip(jobsMap) : renderMonthGrid(jobsMap)}
    </section>

    <section class="card">
      <div class="card-header">
        <h2 class="card-title">${escapeHtml(formatVietnameseDate(ui.selectedDate))}</h2>
        <button class="btn btn-primary btn-sm" data-action="open-add-shift" data-date="${ui.selectedDate}" type="button">+ Thêm ca</button>
      </div>
      <div class="shift-list">
        ${dayShifts.length > 0 ? dayShifts.map((s) => renderShiftCard(s, jobsMap)).join("") : `<div class="muted">Ngày này chưa có lịch.</div>`}
      </div>
    </section>
  `;
}

function shiftMonth(yearMonth, delta) {
  const [y, m] = yearMonth.split("-").map(Number);
  const d = new Date(y, m - 1 + delta, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
}

function renderPayrollTab(jobsMap) {
  const safeJobs = Array.isArray(state.jobs) ? state.jobs : [];
  const safeShifts = Array.isArray(state.shifts) ? state.shifts : [];
  const safeAdjustments = Array.isArray(state.adjustments) ? state.adjustments : [];
  const safeTemplates = Array.isArray(state.shiftTemplates) ? state.shiftTemplates : [];

  const report = calculateMonthlyReport(
    ui.payrollMonth,
    safeJobs,
    safeShifts,
    safeAdjustments,
    safeTemplates
  );
  const [y, m] = ui.payrollMonth.split("-");
  const monthAdjustments = safeAdjustments.filter((a) => a && a.yearMonth === ui.payrollMonth);

  const jobCards = report.jobSummaries.map((item) => `
    <div class="card" style="border-left: 5px solid ${escapeHtml(item.job.colorHex)}">
      <div class="row-between">
        <strong>${escapeHtml(item.job.name)}</strong>
        <strong>${escapeHtml(formatVnd(item.netPay))}</strong>
      </div>
      <div class="muted" style="margin-top: 4px;">
        Đã chốt: ${escapeHtml(formatDurationMinutes(item.totalMinutes))} (${item.completedShiftCount} ca) · Theo mẫu: ${item.templateMatchCount} ca, tự điền: ${item.customShiftCount} ca
      </div>
      <div class="muted">
        Lương cơ bản: ${escapeHtml(formatVnd(item.baseAndOtPay))} · Phụ cấp/Thưởng ca: ${escapeHtml(formatVnd(item.totalShiftBonus))} · Thưởng/Khấu trừ tháng: ${escapeHtml(formatVnd(item.totalAdjustments))}
      </div>
      ${item.plannedShiftCount > 0 ? `<div class="muted">Dự kiến thêm: ${item.plannedShiftCount} ca (${escapeHtml(formatVnd(item.projectedShiftPay))})</div>` : ""}
    </div>
  `).join("");

  const adjList = monthAdjustments.map((adj) => {
    const job = jobsMap.get(adj.jobId);
    return `
      <div class="row-between" style="padding: 6px 0; border-bottom: 1px solid var(--border);">
        <div>
          <strong>${escapeHtml(adj.title)}</strong>
          <div class="muted">${escapeHtml(job ? job.name : "Công việc")}</div>
        </div>
        <div class="row">
          <strong>${escapeHtml(formatVnd(adj.amount))}</strong>
          <button class="btn btn-danger btn-sm" data-action="delete-adjustment" data-id="${adj.id}" type="button">Xóa</button>
        </div>
      </div>
    `;
  }).join("");

  return `
    <section class="card">
      <div class="row-between">
        <button class="btn btn-sm" data-action="change-payroll-month" data-delta="-1" type="button">&lt; Tháng trước</button>
        <strong>Tháng ${m}/${y}</strong>
        <button class="btn btn-sm" data-action="change-payroll-month" data-delta="1" type="button">Tháng sau &gt;</button>
      </div>
    </section>

    <section class="hero-card">
      <div class="muted">Tổng thu nhập đã chốt tháng ${m}/${y}</div>
      <div class="hero-value">${escapeHtml(formatVnd(report.totalGrossIncome))}</div>
      <div class="muted">Dự kiến thêm (${report.totalPlannedShifts} ca): ${escapeHtml(formatVnd(Math.max(0, report.totalProjectedIncome - report.totalGrossIncome)))}</div>
      <div class="muted">Tổng dự kiến nếu làm đủ lịch: <strong>${escapeHtml(formatVnd(report.totalProjectedIncome))}</strong></div>
    </section>

    <section class="card">
      <div class="card-header">
        <h2 class="card-title">Thống kê mẫu ca đã chốt</h2>
      </div>
      <div class="muted">
        Tổng đã chốt: ${report.totalCompletedShifts} ca · Theo mẫu: ${report.totalTemplateMatches} ca · Tự điền: ${report.totalCustomShifts} ca
      </div>
    </section>

    ${jobCards || `<div class="card"><div class="muted">Tháng này chưa có dữ liệu lương hoặc lịch làm.</div></div>`}

    <section class="card">
      <div class="card-header">
        <h2 class="card-title">Thưởng, phụ cấp và khấu trừ tháng</h2>
        <button class="btn btn-primary btn-sm" data-action="open-add-adjustment" type="button">+ Thêm khoản</button>
      </div>
      ${adjList || `<div class="muted">Chưa có khoản điều chỉnh nào trong tháng ${m}/${y}.</div>`}
    </section>
  `;
}

function renderJobsTab(jobsMap) {
  const settings = state.settings || { theme: "light", accent: "emerald", iconStyle: "outline" };

  const jobsHtml = state.jobs.map((job) => {
    const hasAuto = job.allowanceAmount > 0 && job.allowanceStartMinute != null && job.allowanceEndMinute != null;
    const autoText = hasAuto
      ? `Phụ cấp tự điền: ${formatVnd(job.allowanceAmount)} (${formatTimeRange(job.allowanceStartMinute, job.allowanceEndMinute)})`
      : "Không có phụ cấp tự điền";
    return `
      <div class="card" style="border-left: 5px solid ${escapeHtml(job.colorHex)}; opacity: ${job.isActive ? "1" : "0.6"}">
        <div class="row-between">
          <div>
            <strong>${escapeHtml(job.name)}</strong>
            <div class="muted">${job.isPaid && job.hourlyRate > 0 ? `${escapeHtml(formatVnd(job.hourlyRate))}/giờ` : "Không tính lương (Lịch học / Cá nhân)"}</div>
            <div class="muted">${escapeHtml(autoText)}</div>
          </div>
          <div class="row">
            <button class="btn btn-sm" data-action="edit-job" data-id="${job.id}" type="button">Sửa</button>
            <button class="btn btn-sm" data-action="toggle-job" data-id="${job.id}" type="button">${job.isActive ? "Ẩn" : "Hiện"}</button>
          </div>
        </div>
      </div>
    `;
  }).join("");

  const templatesHtml = state.shiftTemplates.map((tpl) => {
    const job = jobsMap.get(tpl.jobId);
    return `
      <div class="row-between" style="padding: 8px 0; border-bottom: 1px solid var(--border);">
        <div>
          <strong>${escapeHtml(tpl.name)}</strong>
          <div class="muted">${escapeHtml(job ? job.name : "Công việc")} · ${escapeHtml(formatTimeRange(tpl.startMinuteOfDay, tpl.endMinuteOfDay))}</div>
        </div>
        <button class="btn btn-danger btn-sm" data-action="delete-template" data-id="${tpl.id}" type="button">Xóa</button>
      </div>
    `;
  }).join("");

  return `
    <section class="card">
      <div class="card-header">
        <h2 class="card-title">Giao diện và biểu tượng</h2>
      </div>
      <div class="field" style="margin-bottom: 10px;">
        <label>Chế độ nền</label>
        <div class="chip-group">
          <button class="chip ${settings.theme === "light" ? "active" : ""}" data-action="set-theme" data-theme="light" type="button">Sáng</button>
          <button class="chip ${settings.theme === "dark" ? "active" : ""}" data-action="set-theme" data-theme="dark" type="button">Tối</button>
        </div>
      </div>
      <div class="field" style="margin-bottom: 10px;">
        <label>Màu chủ đạo</label>
        <div class="row wrap">
          ${ACCENT_PRESETS.map((p) => `<button class="swatch ${settings.accent === p.id ? "active" : ""}" style="background:${p.hex}" title="${p.label}" data-action="set-accent" data-accent="${p.id}" type="button"></button>`).join("")}
        </div>
      </div>
      <div class="field">
        <label>Kiểu biểu tượng</label>
        <div class="chip-group">
          <button class="chip ${settings.iconStyle === "outline" ? "active" : ""}" data-action="set-icon-style" data-style="outline" type="button">Nét mảnh</button>
          <button class="chip ${settings.iconStyle === "filled" ? "active" : ""}" data-action="set-icon-style" data-style="filled" type="button">Tô đậm</button>
          <button class="chip ${settings.iconStyle === "minimal" ? "active" : ""}" data-action="set-icon-style" data-style="minimal" type="button">Tối giản</button>
        </div>
      </div>
    </section>

    <section class="card">
      <div class="card-header">
        <h2 class="card-title">Danh sách công việc và loại lịch</h2>
        <button class="btn btn-primary btn-sm" data-action="open-add-job" type="button">+ Thêm việc</button>
      </div>
      <div class="shift-list">${jobsHtml}</div>
    </section>

    <section class="card">
      <div class="card-header">
        <h2 class="card-title">Mẫu ca tự điền nhanh</h2>
        <button class="btn btn-primary btn-sm" data-action="open-add-template" type="button">+ Thêm mẫu ca</button>
      </div>
      ${templatesHtml || `<div class="muted">Chưa có mẫu ca nào. Thêm mẫu ca để bấm 1 chạm khi tạo lịch.</div>`}
    </section>

    <section class="card">
      <div class="card-header">
        <h2 class="card-title">Sao lưu và xuất dữ liệu cục bộ</h2>
      </div>
      <div class="muted" style="margin-bottom: 10px;">
        Toàn bộ dữ liệu lưu trực tiếp trên trình duyệt của máy bạn (IndexedDB), không gửi qua mạng. File JSON tương thích với bản Android WorkPay Offline.
      </div>
      <div class="grid-2">
        <button class="btn" data-action="export-json" type="button">Xuất JSON</button>
        <label class="btn" style="cursor:pointer;">
          Khôi phục JSON
          <input id="input-import-json" type="file" accept=".json,application/json" class="hidden" />
        </label>
      </div>
      <button class="btn btn-block" style="margin-top: 10px;" data-action="export-csv" type="button">Xuất bảng công CSV (Tháng ${ui.payrollMonth})</button>
    </section>
  `;
}

function render() {
  const jobsMap = getJobsMap();
  const main = document.getElementById("main-content");
  if (!main) return;

  try {
    if (ui.tab === "today") main.innerHTML = renderTodayTab(jobsMap);
    else if (ui.tab === "schedule") main.innerHTML = renderScheduleTab(jobsMap);
    else if (ui.tab === "payroll") main.innerHTML = renderPayrollTab(jobsMap);
    else if (ui.tab === "jobs") main.innerHTML = renderJobsTab(jobsMap);
  } catch (err) {
    main.innerHTML = `<section class="card"><h2 class="card-title">Không thể hiển thị mục này</h2><div class="muted" style="margin-top:6px;">${escapeHtml(err && err.message ? err.message : String(err))}</div></section>`;
  }

  document.querySelectorAll(".nav-item[data-tab]").forEach((btn) => {
    btn.classList.toggle("active", btn.getAttribute("data-tab") === ui.tab);
  });
}

function closeModal() {
  const root = document.getElementById("modal-root");
  if (root) root.innerHTML = "";
}

function minuteToTimeInput(minute) {
  const m = ((minute % 1440) + 1440) % 1440;
  const hh = String(Math.floor(m / 60)).padStart(2, "0");
  const mm = String(m % 60).padStart(2, "0");
  return `${hh}:${mm}`;
}

function timeInputToMinute(val) {
  if (!val || !val.includes(":")) return null;
  const [h, m] = val.split(":").map(Number);
  if (!Number.isInteger(h) || !Number.isInteger(m)) return null;
  return Math.max(0, Math.min(1439, h * 60 + m));
}

function openShiftModal({ shift = null, defaultDate = ui.selectedDate }) {
  const activeJobs = state.jobs.filter((j) => j.isActive || (shift && j.id === shift.jobId));
  if (activeJobs.length === 0) {
    showToast("Hãy tạo ít nhất 1 công việc trước khi thêm ca.");
    return;
  }

  const jobsMap = getJobsMap();
  const isEdit = Boolean(shift);
  const initialJob = shift ? (jobsMap.get(shift.jobId) || activeJobs[0]) : activeJobs[0];
  let draft = {
    jobId: initialJob.id,
    date: shift ? shift.date : defaultDate,
    startMinuteOfDay: shift ? shift.startMinuteOfDay : 420,
    endMinuteOfDay: shift ? (shift.endMinuteOfDay % 1440) : 840,
    multiplier: shift ? shift.multiplier : 1.0,
    bonusAmount: shift ? shift.bonusAmount : computeAutoAllowance(initialJob, 420),
    status: shift ? shift.status : "PLANNED",
    note: shift ? shift.note : "",
    templateId: shift ? shift.templateId : null,
    manualBonusEdited: isEdit,
    repeatEnabled: false,
    repeatDays: [dayOfWeekIso(shift ? shift.date : defaultDate)],
    repeatWeeks: 4
  };

  const root = document.getElementById("modal-root");

  function getEffectiveEndMinute() {
    return draft.endMinuteOfDay <= draft.startMinuteOfDay
      ? draft.endMinuteOfDay + 1440
      : draft.endMinuteOfDay;
  }

  function getConflictMessage() {
    const nearby = state.shifts.filter((s) =>
      s.date === draft.date ||
      s.date === addDaysIso(draft.date, -1) ||
      s.date === addDaysIso(draft.date, 1)
    );
    const conflicts = findConflicts(
      draft.date,
      draft.startMinuteOfDay,
      getEffectiveEndMinute(),
      nearby,
      Object.fromEntries(jobsMap),
      shift ? shift.id : null
    );
    if (conflicts.length === 0) return "";
    const first = conflicts[0];
    return `Trùng lịch với "${first.conflictingJobName}" (${formatTimeRange(first.conflictingShift.startMinuteOfDay, first.conflictingShift.endMinuteOfDay)} ngày ${first.conflictingShift.date})`;
  }

  function renderModal() {
    const conflictText = getConflictMessage();
    const overnight = draft.endMinuteOfDay <= draft.startMinuteOfDay;
    const presetButtons = (field) => TIME_PRESETS.map((m) =>
      `<button class="chip ${draft[field] === m ? "active" : ""}" data-time-preset="${field}:${m}" type="button">${formatMinuteOfDay(m)}</button>`
    ).join("");

    const tplChips = state.shiftTemplates.map((tpl) =>
      `<button class="chip ${draft.templateId === tpl.id ? "active" : ""}" data-apply-tpl="${tpl.id}" type="button">${escapeHtml(tpl.name)}</button>`
    ).join("");

    const repeatDayChips = [1, 2, 3, 4, 5, 6, 7].map((d) =>
      `<button class="chip ${draft.repeatDays.includes(d) ? "active" : ""}" data-repeat-day="${d}" type="button">${shortDayOfWeekVi(d)}</button>`
    ).join("");

    root.innerHTML = `
      <div class="modal-backdrop" id="modal-backdrop">
        <div class="modal-sheet">
          <div class="row-between">
            <h2 class="card-title">${isEdit ? "Chỉnh sửa ca" : "Thêm ca mới"}</h2>
            <button class="btn btn-sm" id="btn-close-modal" type="button">Đóng</button>
          </div>

          ${state.shiftTemplates.length > 0 ? `
            <div class="field">
              <label>Tự điền nhanh theo mẫu ca</label>
              <div class="chip-group">${tplChips}</div>
            </div>
          ` : ""}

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

          <div class="grid-2">
            <div class="field">
              <label>Hệ số lương</label>
              <div class="chip-group">
                ${[1.0, 1.5, 2.0].map((mul) => `<button class="chip ${draft.multiplier === mul ? "active" : ""}" data-mul="${mul}" type="button">${mul}x</button>`).join("")}
              </div>
            </div>
            <div class="field">
              <label>Phụ cấp / Thưởng nóng (VNĐ)</label>
              <input id="f-bonus" class="input" type="number" min="0" step="1000" value="${draft.bonusAmount}" />
            </div>
          </div>

          <div class="field">
            <label>Trạng thái</label>
            <div class="chip-group">
              <button class="chip ${draft.status === "PLANNED" ? "active" : ""}" data-status="PLANNED" type="button">Lịch dự kiến</button>
              <button class="chip ${draft.status === "COMPLETED" ? "active" : ""}" data-status="COMPLETED" type="button">Đã chốt công</button>
            </div>
          </div>

          <div class="field">
            <label>Ghi chú</label>
            <input id="f-note" class="input" type="text" placeholder="Ví dụ: Ca tăng cường, đổi ca..." value="${escapeHtml(draft.note)}" />
          </div>

          <div class="card" style="padding: 10px;">
            <label class="row" style="cursor:pointer;">
              <input id="f-repeat" type="checkbox" ${draft.repeatEnabled ? "checked" : ""} />
              <strong>${isEdit ? "Áp dụng lặp lại cho các tuần sau" : "Lặp lại hàng tuần"}</strong>
            </label>
            ${draft.repeatEnabled ? `
              <div class="field" style="margin-top: 8px;">
                <label>Chọn thứ lặp lại</label>
                <div class="chip-group">${repeatDayChips}</div>
              </div>
              <div class="field" style="margin-top: 8px;">
                <label>Số tuần lặp (1 - 12)</label>
                <input id="f-weeks" class="input" type="number" min="1" max="12" value="${draft.repeatWeeks}" />
              </div>
            ` : ""}
          </div>

          ${conflictText ? `<div class="conflict-banner">${escapeHtml(conflictText)}</div>` : ""}

          <button id="btn-save-shift" class="btn btn-primary btn-block" type="button">${isEdit ? "Lưu thay đổi" : "Lưu ca làm"}</button>
        </div>
      </div>
    `;

    root.querySelector("#btn-close-modal").onclick = closeModal;
    root.querySelector("#modal-backdrop").onclick = (e) => {
      if (e.target.id === "modal-backdrop") closeModal();
    };

    root.querySelector("#f-job").onchange = (e) => {
      draft.jobId = Number(e.target.value);
      draft.templateId = null;
      if (!draft.manualBonusEdited) {
        const j = jobsMap.get(draft.jobId);
        draft.bonusAmount = computeAutoAllowance(j, draft.startMinuteOfDay);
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
        if (!draft.manualBonusEdited) {
          draft.bonusAmount = computeAutoAllowance(jobsMap.get(draft.jobId), m);
        }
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

    root.querySelector("#f-bonus").oninput = (e) => {
      draft.manualBonusEdited = true;
      draft.bonusAmount = Math.max(0, Number(e.target.value) || 0);
    };

    root.querySelector("#f-note").oninput = (e) => {
      draft.note = e.target.value;
    };

    root.querySelector("#f-repeat").onchange = (e) => {
      draft.repeatEnabled = e.target.checked;
      renderModal();
    };

    const weeksInput = root.querySelector("#f-weeks");
    if (weeksInput) {
      weeksInput.onchange = (e) => {
        draft.repeatWeeks = Math.max(1, Math.min(12, Number(e.target.value) || 1));
      };
    }

    root.querySelectorAll("[data-time-preset]").forEach((btn) => {
      btn.onclick = () => {
        const [field, val] = btn.getAttribute("data-time-preset").split(":");
        draft[field] = Number(val);
        if (field === "startMinuteOfDay" && !draft.manualBonusEdited) {
          draft.bonusAmount = computeAutoAllowance(jobsMap.get(draft.jobId), draft.startMinuteOfDay);
        }
        renderModal();
      };
    });

    root.querySelectorAll("[data-step]").forEach((btn) => {
      btn.onclick = () => {
        const [field, delta] = btn.getAttribute("data-step").split(":");
        draft[field] = ((draft[field] + Number(delta)) % 1440 + 1440) % 1440;
        if (field === "startMinuteOfDay" && !draft.manualBonusEdited) {
          draft.bonusAmount = computeAutoAllowance(jobsMap.get(draft.jobId), draft.startMinuteOfDay);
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
        if (draft.repeatDays.includes(d)) {
          draft.repeatDays = draft.repeatDays.filter((x) => x !== d);
        } else {
          draft.repeatDays = [...draft.repeatDays, d];
        }
        renderModal();
      };
    });

    root.querySelectorAll("[data-apply-tpl]").forEach((btn) => {
      btn.onclick = () => {
        const tplId = Number(btn.getAttribute("data-apply-tpl"));
        const tpl = state.shiftTemplates.find((t) => t.id === tplId);
        if (!tpl) return;
        const j = jobsMap.get(tpl.jobId) || jobsMap.get(draft.jobId);
        draft.jobId = j.id;
        draft.startMinuteOfDay = tpl.startMinuteOfDay;
        draft.endMinuteOfDay = tpl.endMinuteOfDay;
        draft.multiplier = tpl.multiplier || 1.0;
        draft.bonusAmount = resolveEffectiveAllowance(j, tpl.startMinuteOfDay, tpl);
        draft.templateId = tpl.id;
        draft.manualBonusEdited = false;
        renderModal();
      };
    });

    root.querySelector("#btn-save-shift").onclick = async () => {
      if (getConflictMessage()) {
        showToast("Vui lòng xử lý trùng lịch trước khi lưu.");
        return;
      }

      const selectedJob = jobsMap.get(draft.jobId);
      const rateSnap = selectedJob && selectedJob.isPaid ? selectedJob.hourlyRate : 0;
      const effectiveEnd = getEffectiveEndMinute();

      if (isEdit) {
        shift.jobId = draft.jobId;
        shift.date = draft.date;
        shift.startMinuteOfDay = draft.startMinuteOfDay;
        shift.endMinuteOfDay = effectiveEnd;
        shift.hourlyRateSnapshot = rateSnap;
        shift.multiplier = draft.multiplier;
        shift.bonusAmount = draft.bonusAmount;
        shift.status = draft.status;
        shift.note = draft.note.trim();
        shift.templateId = draft.templateId;
      }

      let addedCount = 0;
      let skippedConflicts = 0;

      if (draft.repeatEnabled) {
        const dates = generateWeeklyDates(draft.date, new Set(draft.repeatDays), draft.repeatWeeks);
        const jobsById = Object.fromEntries(jobsMap);
        for (const d of dates) {
          if (isEdit && d === draft.date) continue;
          const nearby = state.shifts.filter((s) =>
            s.date === d || s.date === addDaysIso(d, -1) || s.date === addDaysIso(d, 1)
          );
          const conflicts = findConflicts(d, draft.startMinuteOfDay, effectiveEnd, nearby, jobsById, null);
          if (conflicts.length > 0) {
            skippedConflicts += 1;
            continue;
          }
          state.shifts.push({
            id: nextId(state.shifts),
            jobId: draft.jobId,
            date: d,
            startMinuteOfDay: draft.startMinuteOfDay,
            endMinuteOfDay: effectiveEnd,
            hourlyRateSnapshot: rateSnap,
            multiplier: draft.multiplier,
            bonusAmount: draft.bonusAmount,
            status: draft.status,
            note: draft.note.trim(),
            templateId: draft.templateId
          });
          addedCount += 1;
        }
      } else if (!isEdit) {
        state.shifts.push({
          id: nextId(state.shifts),
          jobId: draft.jobId,
          date: draft.date,
          startMinuteOfDay: draft.startMinuteOfDay,
          endMinuteOfDay: effectiveEnd,
          hourlyRateSnapshot: rateSnap,
          multiplier: draft.multiplier,
          bonusAmount: draft.bonusAmount,
          status: draft.status,
          note: draft.note.trim(),
          templateId: draft.templateId
        });
        addedCount = 1;
      }

      ui.selectedDate = draft.date;
      closeModal();
      await persistAndRender();
      if (skippedConflicts > 0) {
        showToast(`Đã lưu ${isEdit ? "cập nhật" : addedCount + " ca"}, bỏ qua ${skippedConflicts} ngày bị trùng.`);
      } else {
        showToast(isEdit ? "Đã cập nhật ca làm." : `Đã lưu ${addedCount} ca.`);
      }
    };
  }

  renderModal();
}

function openJobModal(job = null) {
  const isEdit = Boolean(job);
  let draft = {
    name: job ? job.name : "",
    hourlyRate: job ? job.hourlyRate : 25000,
    colorHex: job ? job.colorHex : JOB_COLORS[0],
    autoStart: job && job.allowanceStartMinute != null ? minuteToTimeInput(job.allowanceStartMinute) : "",
    autoEnd: job && job.allowanceEndMinute != null ? minuteToTimeInput(job.allowanceEndMinute) : "",
    autoAmount: job ? (job.allowanceAmount || 0) : 0
  };

  const root = document.getElementById("modal-root");
  root.innerHTML = `
    <div class="modal-backdrop" id="modal-backdrop">
      <div class="modal-sheet">
        <div class="row-between">
          <h2 class="card-title">${isEdit ? "Sửa công việc" : "Thêm công việc mới"}</h2>
          <button class="btn btn-sm" id="btn-close-modal" type="button">Đóng</button>
        </div>
        <div class="field">
          <label>Tên công việc hoặc loại lịch</label>
          <input id="j-name" class="input" type="text" placeholder="Ví dụ: Gia sư, Phục vụ, Lịch học" value="${escapeHtml(draft.name)}" />
        </div>
        <div class="field">
          <label>Lương mỗi giờ (VNĐ, nhập 0 nếu là lịch học hoặc cá nhân)</label>
          <input id="j-rate" class="input" type="number" min="0" step="1000" value="${draft.hourlyRate}" />
        </div>
        <div class="field">
          <label>Màu hiển thị</label>
          <div class="row wrap" id="j-colors">
            ${JOB_COLORS.map((c) => `<button class="swatch ${draft.colorHex === c ? "active" : ""}" data-color="${c}" style="background:${c}" type="button"></button>`).join("")}
          </div>
        </div>
        <div class="card" style="padding: 10px;">
          <strong style="font-size: 13px;">Phụ cấp tự điền theo khung giờ bắt đầu (tùy chọn)</strong>
          <div class="grid-2" style="margin-top: 8px;">
            <div class="field">
              <label>Từ giờ</label>
              <input id="j-auto-start" class="input" type="time" value="${draft.autoStart}" />
            </div>
            <div class="field">
              <label>Đến giờ</label>
              <input id="j-auto-end" class="input" type="time" value="${draft.autoEnd}" />
            </div>
          </div>
          <div class="field" style="margin-top: 8px;">
            <label>Số tiền phụ cấp tự động (VNĐ)</label>
            <input id="j-auto-amount" class="input" type="number" min="0" step="1000" value="${draft.autoAmount}" />
          </div>
        </div>
        <button id="btn-save-job" class="btn btn-primary btn-block" type="button">Lưu công việc</button>
      </div>
    </div>
  `;

  root.querySelector("#btn-close-modal").onclick = closeModal;
  root.querySelector("#modal-backdrop").onclick = (e) => {
    if (e.target.id === "modal-backdrop") closeModal();
  };
  root.querySelectorAll("[data-color]").forEach((btn) => {
    btn.onclick = () => {
      draft.colorHex = btn.getAttribute("data-color");
      root.querySelectorAll("[data-color]").forEach((b) => b.classList.toggle("active", b === btn));
    };
  });

  root.querySelector("#btn-save-job").onclick = async () => {
    const name = root.querySelector("#j-name").value.trim();
    if (!name) {
      showToast("Vui lòng nhập tên công việc.");
      return;
    }
    const hourlyRate = Math.max(0, Number(root.querySelector("#j-rate").value) || 0);
    const autoStartMin = timeInputToMinute(root.querySelector("#j-auto-start").value);
    const autoEndMin = timeInputToMinute(root.querySelector("#j-auto-end").value);
    const autoAmount = Math.max(0, Number(root.querySelector("#j-auto-amount").value) || 0);

    const isPaid = hourlyRate > 0;
    if (isEdit) {
      job.name = name;
      job.hourlyRate = hourlyRate;
      job.isPaid = isPaid;
      job.colorHex = draft.colorHex;
      job.allowanceStartMinute = autoStartMin;
      job.allowanceEndMinute = autoEndMin;
      job.allowanceAmount = isPaid ? autoAmount : 0;
    } else {
      state.jobs.push({
        id: nextId(state.jobs),
        name,
        hourlyRate,
        isPaid,
        colorHex: draft.colorHex,
        isActive: true,
        allowanceStartMinute: autoStartMin,
        allowanceEndMinute: autoEndMin,
        allowanceAmount: isPaid ? autoAmount : 0
      });
    }
    closeModal();
    await persistAndRender();
    showToast("Đã lưu công việc.");
  };
}

function openTemplateModal() {
  const activeJobs = state.jobs.filter((j) => j.isActive);
  if (activeJobs.length === 0) {
    showToast("Hãy tạo ít nhất 1 công việc trước.");
    return;
  }
  const root = document.getElementById("modal-root");
  root.innerHTML = `
    <div class="modal-backdrop" id="modal-backdrop">
      <div class="modal-sheet">
        <div class="row-between">
          <h2 class="card-title">Thêm mẫu ca tự điền</h2>
          <button class="btn btn-sm" id="btn-close-modal" type="button">Đóng</button>
        </div>
        <div class="field">
          <label>Tên mẫu ca</label>
          <input id="t-name" class="input" type="text" placeholder="Ví dụ: Ca 1 sáng, Ca tối" />
        </div>
        <div class="field">
          <label>Công việc</label>
          <select id="t-job">
            ${activeJobs.map((j) => `<option value="${j.id}">${escapeHtml(j.name)}</option>`).join("")}
          </select>
        </div>
        <div class="grid-2">
          <div class="field">
            <label>Giờ bắt đầu</label>
            <input id="t-start" class="input" type="time" value="07:00" />
          </div>
          <div class="field">
            <label>Giờ kết thúc</label>
            <input id="t-end" class="input" type="time" value="14:00" />
          </div>
        </div>
        <button id="btn-save-tpl" class="btn btn-primary btn-block" type="button">Lưu mẫu ca</button>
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
    if (!name || startMin == null || endMin == null) {
      showToast("Vui lòng nhập đầy đủ tên và giờ mẫu ca.");
      return;
    }
    const normalizedEnd = endMin <= startMin ? endMin + 1440 : endMin;
    state.shiftTemplates.push({
      id: nextId(state.shiftTemplates),
      name,
      jobId,
      startMinuteOfDay: startMin,
      endMinuteOfDay: normalizedEnd,
      defaultAllowance: 0
    });
    closeModal();
    await persistAndRender();
    showToast("Đã thêm mẫu ca.");
  };
}

function openAdjustmentModal() {
  const activeJobs = state.jobs.filter((j) => j.isActive);
  if (activeJobs.length === 0) {
    showToast("Hãy tạo ít nhất 1 công việc trước.");
    return;
  }
  const root = document.getElementById("modal-root");
  root.innerHTML = `
    <div class="modal-backdrop" id="modal-backdrop">
      <div class="modal-sheet">
        <div class="row-between">
          <h2 class="card-title">Thêm thưởng hoặc khấu trừ (${ui.payrollMonth})</h2>
          <button class="btn btn-sm" id="btn-close-modal" type="button">Đóng</button>
        </div>
        <div class="field">
          <label>Công việc</label>
          <select id="a-job">
            ${activeJobs.map((j) => `<option value="${j.id}">${escapeHtml(j.name)}</option>`).join("")}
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
        <button id="btn-save-adj" class="btn btn-primary btn-block" type="button">Lưu khoản điều chỉnh</button>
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

function openWallpaperModal() {
  const root = document.getElementById("modal-root");
  const jobsMap = getJobsMap();
  const monday = getMondayOfWeek(ui.selectedDate);
  let customBgImage = null;

  root.innerHTML = `
    <div class="modal-backdrop" id="modal-backdrop">
      <div class="modal-sheet">
        <div class="row-between">
          <h2 class="card-title">Tạo ảnh lịch tuần cho màn hình khóa</h2>
          <button class="btn btn-sm" id="btn-close-modal" type="button">Đóng</button>
        </div>
        <div class="muted">
          Khung lịch 7 ngày được đặt ở nửa dưới ảnh để không che đồng hồ màn hình khóa. Bạn có thể chọn ảnh nền cá nhân rồi tải ảnh PNG về máy.
        </div>
        <div class="row wrap">
          <label class="btn btn-sm" style="cursor:pointer;">
            Chọn ảnh nền của bạn
            <input id="wall-bg-input" type="file" accept="image/*" class="hidden" />
          </label>
          <button class="btn btn-primary btn-sm" id="btn-download-wall" type="button">Tải ảnh PNG</button>
        </div>
        <canvas id="wall-canvas" width="1080" height="2340" class="wall-preview"></canvas>
      </div>
    </div>
  `;

  const canvas = root.querySelector("#wall-canvas");
  const ctx = canvas.getContext("2d");

  function drawRoundedRect(x, y, w, h, r) {
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.arcTo(x + w, y, x + w, y + h, r);
    ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r);
    ctx.arcTo(x, y, x + w, y, r);
    ctx.closePath();
  }

  function renderWallpaper() {
    const W = canvas.width;
    const H = canvas.height;
    ctx.clearRect(0, 0, W, H);

    if (customBgImage) {
      const scale = Math.max(W / customBgImage.width, H / customBgImage.height);
      const dw = customBgImage.width * scale;
      const dh = customBgImage.height * scale;
      ctx.drawImage(customBgImage, (W - dw) / 2, (H - dh) / 2, dw, dh);
      ctx.fillStyle = "rgba(0, 0, 0, 0.28)";
      ctx.fillRect(0, 0, W, H);
    } else {
      const grad = ctx.createLinearGradient(0, 0, W, H);
      grad.addColorStop(0, "#102a22");
      grad.addColorStop(1, "#0b132b");
      ctx.fillStyle = grad;
      ctx.fillRect(0, 0, W, H);
    }

    const boxX = 48;
    const boxY = 1040;
    const boxW = W - 96;
    const boxH = 680;
    ctx.fillStyle = "rgba(18, 22, 28, 0.72)";
    drawRoundedRect(boxX, boxY, boxW, boxH, 32);
    ctx.fill();

    const colW = (boxW - 48) / 7;
    for (let i = 0; i < 7; i++) {
      const d = addDaysIso(monday, i);
      const cx = boxX + 24 + i * colW;
      const isToday = d === todayIso;
      if (isToday) {
        ctx.fillStyle = "rgba(255, 255, 255, 0.14)";
        drawRoundedRect(cx + 2, boxY + 18, colW - 4, boxH - 36, 18);
        ctx.fill();
      }
      ctx.fillStyle = "#cbd5e1";
      ctx.font = "bold 24px sans-serif";
      ctx.textAlign = "center";
      ctx.fillText(shortDayOfWeekVi(dayOfWeekIso(d)), cx + colW / 2, boxY + 56);

      ctx.fillStyle = "#ffffff";
      ctx.font = "bold 30px sans-serif";
      ctx.fillText(String(Number(d.slice(8, 10))), cx + colW / 2, boxY + 96);

      const dayShifts = getShiftsForDate(d).slice(0, 5);
      dayShifts.forEach((s, idx) => {
        const job = jobsMap.get(s.jobId);
        const py = boxY + 122 + idx * 104;
        ctx.fillStyle = job ? job.colorHex : "#0a6b4c";
        drawRoundedRect(cx + 6, py, colW - 12, 92, 14);
        ctx.fill();

        ctx.fillStyle = "#ffffff";
        ctx.font = "bold 20px sans-serif";
        const title = (job ? job.name : "Ca").slice(0, 9);
        ctx.fillText(title, cx + colW / 2, py + 38);
        ctx.font = "18px sans-serif";
        ctx.fillText(formatMinuteOfDay(s.startMinuteOfDay), cx + colW / 2, py + 70);
      });
    }

    const todayBoxY = boxY + boxH + 30;
    ctx.fillStyle = "rgba(18, 22, 28, 0.72)";
    drawRoundedRect(boxX, todayBoxY, boxW, 380, 32);
    ctx.fill();

    ctx.fillStyle = "#ffffff";
    ctx.font = "bold 32px sans-serif";
    ctx.textAlign = "left";
    ctx.fillText(`Hôm nay (${formatVietnameseDate(todayIso)})`, boxX + 32, todayBoxY + 56);

    const tShifts = getShiftsForDate(todayIso).slice(0, 4);
    if (tShifts.length === 0) {
      ctx.fillStyle = "#cbd5e1";
      ctx.font = "26px sans-serif";
      ctx.fillText("Không có ca làm nào hôm nay", boxX + 32, todayBoxY + 120);
    } else {
      tShifts.forEach((s, idx) => {
        const job = jobsMap.get(s.jobId);
        const y = todayBoxY + 116 + idx * 64;
        ctx.fillStyle = job ? job.colorHex : "#10b981";
        ctx.fillRect(boxX + 32, y - 24, 8, 34);
        ctx.fillStyle = "#ffffff";
        ctx.font = "bold 26px sans-serif";
        ctx.fillText(`${job ? job.name : "Ca"}: ${formatTimeRange(s.startMinuteOfDay, s.endMinuteOfDay)}`, boxX + 54, y);
      });
    }
  }

  root.querySelector("#wall-bg-input").onchange = (e) => {
    const file = e.target.files && e.target.files[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      const img = new Image();
      img.onload = () => {
        customBgImage = img;
        renderWallpaper();
      };
      img.src = reader.result;
    };
    reader.readAsDataURL(file);
  };

  root.querySelector("#btn-download-wall").onclick = () => {
    const a = document.createElement("a");
    a.href = canvas.toDataURL("image/png");
    a.download = `workpay-lich-tuan-${monday}.png`;
    a.click();
    showToast("Đã tải ảnh lịch màn hình khóa.");
  };

  root.querySelector("#btn-close-modal").onclick = closeModal;
  root.querySelector("#modal-backdrop").onclick = (e) => {
    if (e.target.id === "modal-backdrop") closeModal();
  };

  renderWallpaper();
}

function downloadTextFile(filename, content, mimeType) {
  const blob = new Blob([content], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

function bindGlobalEvents() {
  document.getElementById("btn-quick-add").onclick = () => {
    openShiftModal({ defaultDate: ui.tab === "schedule" ? ui.selectedDate : todayIso });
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

    if (action === "open-add-shift") {
      openShiftModal({ defaultDate: target.getAttribute("data-date") || ui.selectedDate });
    } else if (action === "edit-shift") {
      const id = Number(target.getAttribute("data-id"));
      const shift = state.shifts.find((s) => s.id === id);
      if (shift) openShiftModal({ shift });
    } else if (action === "complete-shift") {
      const id = Number(target.getAttribute("data-id"));
      const shift = state.shifts.find((s) => s.id === id);
      if (shift) {
        shift.status = "COMPLETED";
        await persistAndRender();
        showToast("Đã chốt ca vào bảng lương.");
      }
    } else if (action === "delete-shift") {
      const id = Number(target.getAttribute("data-id"));
      state.shifts = state.shifts.filter((s) => s.id !== id);
      await persistAndRender();
      showToast("Đã xóa ca.");
    } else if (action === "select-date") {
      ui.selectedDate = target.getAttribute("data-date");
      render();
    } else if (action === "set-schedule-mode") {
      ui.scheduleMode = target.getAttribute("data-mode");
      render();
    } else if (action === "open-wallpaper") {
      openWallpaperModal();
    } else if (action === "change-payroll-month") {
      ui.payrollMonth = shiftMonth(ui.payrollMonth, Number(target.getAttribute("data-delta")));
      render();
    } else if (action === "open-add-adjustment") {
      openAdjustmentModal();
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
      openJobModal();
    } else if (action === "edit-job") {
      const id = Number(target.getAttribute("data-id"));
      const job = state.jobs.find((j) => j.id === id);
      if (job) openJobModal(job);
    } else if (action === "toggle-job") {
      const id = Number(target.getAttribute("data-id"));
      const job = state.jobs.find((j) => j.id === id);
      if (job) {
        job.isActive = !job.isActive;
        await persistAndRender();
      }
    } else if (action === "open-add-template") {
      openTemplateModal();
    } else if (action === "delete-template") {
      const id = Number(target.getAttribute("data-id"));
      state.shiftTemplates = state.shiftTemplates.filter((t) => t.id !== id);
      await persistAndRender();
      showToast("Đã xóa mẫu ca.");
    } else if (action === "export-json") {
      const json = serializeBackup({
        ...state,
        monthlyAdjustments: state.adjustments
      });
      downloadTextFile(`workpay-backup-${todayIso}.json`, json, "application/json;charset=utf-8");
      showToast("Đã xuất file sao lưu JSON.");
    } else if (action === "export-csv") {
      const csv = generateMonthlyCsv(ui.payrollMonth, state.jobs, state.shifts, state.adjustments);
      downloadTextFile(`workpay-bang-cong-${ui.payrollMonth}.csv`, csv, "text/csv;charset=utf-8");
      showToast("Đã xuất bảng công CSV.");
    }
  });

  main.addEventListener("change", async (e) => {
    if (e.target && e.target.id === "input-import-json") {
      const file = e.target.files && e.target.files[0];
      if (!file) return;
      try {
        const text = await file.text();
        const restored = deserializeBackup(text);
        state = {
          ...state,
          schemaVersion: restored.schemaVersion,
          jobs: restored.jobs,
          shifts: restored.shifts,
          adjustments: restored.monthlyAdjustments || [],
          shiftTemplates: restored.shiftTemplates || []
        };
        await persistAndRender();
        showToast("Đã khôi phục dữ liệu thành công.");
      } catch (err) {
        showToast("File JSON không hợp lệ hoặc bị hỏng.");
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
    allowanceAmount: Number(j.allowanceAmount ?? j.autoAllowanceAmount ?? 0)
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
  applyTheme();
  bindGlobalEvents();
  render();
}

init();
