import {
  addDaysIso,
  computeAlarmMinuteOfDay,
  dayOfWeekIso,
  findConflicts,
  formatMinuteOfDay,
  formatTimeRange,
  formatVietnameseDate,
  parseScheduleText,
  resolveEffectiveAlarmLead,
  resolveEffectiveAllowance,
  shortDayOfWeekVi
} from './logic.js';
import { iconSvg } from './icons.js';

const WIDGET_BG_COLORS = {
  DARK_GLASS: { label: 'Đen kính mờ', rgb: '18, 24, 22', lightText: true },
  SLATE_BLUE: { label: 'Xanh than', rgb: '21, 28, 40', lightText: true },
  WHITE_FROST: { label: 'Trắng sữa', rgb: '255, 255, 255', lightText: false }
};

function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function getMondayOfWeek(dateStr) {
  const dow = dayOfWeekIso(dateStr);
  return addDaysIso(dateStr, -(dow - 1));
}

function drawRoundedRect(ctx, x, y, w, h, r) {
  const radius = Math.min(r, w / 2, h / 2);
  ctx.beginPath();
  ctx.moveTo(x + radius, y);
  ctx.arcTo(x + w, y, x + w, y + h, radius);
  ctx.arcTo(x + w, y + h, x, y + h, radius);
  ctx.arcTo(x, y + h, x, y, radius);
  ctx.arcTo(x, y, x + w, y, radius);
  ctx.closePath();
}

export function openWallpaperStudioModal({
  state,
  todayIso,
  selectedDate,
  iconStyle,
  onSaveSettings,
  onToast,
  onClose
}) {
  const root = document.getElementById('modal-root');
  if (!root) return;

  const jobsMap = new Map(state.jobs.map((j) => [j.id, j]));
  const monday = getMondayOfWeek(selectedDate);
  const settings = state.settings || {};

  let cfg = {
    centerXRatio: Number.isFinite(settings.wallCenterXRatio) ? settings.wallCenterXRatio : 0.5,
    topRatio: Number.isFinite(settings.wallTopRatio) ? settings.wallTopRatio : 0.45,
    widthFraction: Number.isFinite(settings.wallWidthFraction) ? settings.wallWidthFraction : 0.92,
    widgetBgColor: WIDGET_BG_COLORS[settings.widgetBgColor] ? settings.widgetBgColor : 'DARK_GLASS',
    widgetOpacityPercent: Number.isFinite(settings.widgetOpacityPercent) ? settings.widgetOpacityPercent : 60,
    showTodayCard: settings.wallShowToday !== false
  };
  let customBgImage = null;

  function clampConfig() {
    const halfW = cfg.widthFraction / 2;
    cfg.centerXRatio = Math.max(halfW + 0.02, Math.min(1 - halfW - 0.02, cfg.centerXRatio));
    cfg.topRatio = Math.max(0.22, Math.min(0.76, cfg.topRatio));
    cfg.widthFraction = Math.max(0.68, Math.min(0.96, cfg.widthFraction));
  }
  clampConfig();

  function getShiftsForDate(dateStr) {
    return state.shifts
      .filter((s) => s.date === dateStr)
      .sort((a, b) => a.startMinuteOfDay - b.startMinuteOfDay);
  }

  function paintWallpaperCanvas(canvas, showMockLockClock) {
    const ctx = canvas.getContext('2d');
    const W = canvas.width;
    const H = canvas.height;
    ctx.clearRect(0, 0, W, H);

    if (customBgImage) {
      const scale = Math.max(W / customBgImage.width, H / customBgImage.height);
      const dw = customBgImage.width * scale;
      const dh = customBgImage.height * scale;
      ctx.drawImage(customBgImage, (W - dw) / 2, (H - dh) / 2, dw, dh);
      ctx.fillStyle = 'rgba(0, 0, 0, 0.22)';
      ctx.fillRect(0, 0, W, H);
    } else {
      const grad = ctx.createLinearGradient(0, 0, W, H);
      grad.addColorStop(0, '#0f2c23');
      grad.addColorStop(0.55, '#122238');
      grad.addColorStop(1, '#0b101b');
      ctx.fillStyle = grad;
      ctx.fillRect(0, 0, W, H);
    }

    if (showMockLockClock) {
      ctx.save();
      ctx.fillStyle = 'rgba(255,255,255,0.88)';
      ctx.textAlign = 'center';
      ctx.font = '700 156px sans-serif';
      ctx.fillText('15:45', W / 2, H * 0.16);
      ctx.font = '500 34px sans-serif';
      ctx.fillStyle = 'rgba(255,255,255,0.72)';
      ctx.fillText(`${formatVietnameseDate(todayIso)} (vị trí đồng hồ mẫu)`, W / 2, H * 0.205);
      ctx.restore();
    }

    const bgTheme = WIDGET_BG_COLORS[cfg.widgetBgColor] || WIDGET_BG_COLORS.DARK_GLASS;
    const alpha = Math.max(0, Math.min(1, cfg.widgetOpacityPercent / 100));
    const fgPrimary = bgTheme.lightText ? '#ffffff' : '#111827';
    const fgSecondary = bgTheme.lightText ? '#cbd5e1' : '#475569';

    let maxDayShifts = 1;
    for (let i = 0; i < 7; i++) {
      maxDayShifts = Math.max(maxDayShifts, Math.min(4, getShiftsForDate(addDaysIso(monday, i)).length));
    }

    const boxW = W * cfg.widthFraction;
    const boxX = W * cfg.centerXRatio - boxW / 2;
    const boxY = H * cfg.topRatio;
    const rowH = 88;
    const boxH = 132 + maxDayShifts * (rowH + 10);

    if (alpha > 0) {
      ctx.fillStyle = `rgba(${bgTheme.rgb}, ${alpha.toFixed(2)})`;
      drawRoundedRect(ctx, boxX, boxY, boxW, boxH, 34);
      ctx.fill();
    }
    ctx.strokeStyle = bgTheme.lightText ? 'rgba(255,255,255,0.18)' : 'rgba(15,23,42,0.14)';
    ctx.lineWidth = 2;
    drawRoundedRect(ctx, boxX, boxY, boxW, boxH, 34);
    ctx.stroke();

    const innerPad = 20;
    const colW = (boxW - innerPad * 2) / 7;
    for (let i = 0; i < 7; i++) {
      const d = addDaysIso(monday, i);
      const cx = boxX + innerPad + i * colW;
      const isToday = d === todayIso;
      if (isToday) {
        ctx.fillStyle = bgTheme.lightText ? 'rgba(255,255,255,0.16)' : 'rgba(10,107,76,0.14)';
        drawRoundedRect(ctx, cx + 2, boxY + 14, colW - 4, boxH - 28, 18);
        ctx.fill();
      }
      ctx.fillStyle = fgSecondary;
      ctx.font = '700 22px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(shortDayOfWeekVi(dayOfWeekIso(d)), cx + colW / 2, boxY + 46);

      ctx.fillStyle = fgPrimary;
      ctx.font = '800 28px sans-serif';
      ctx.fillText(String(Number(d.slice(8, 10))), cx + colW / 2, boxY + 84);

      const dayShifts = getShiftsForDate(d).slice(0, 4);
      dayShifts.forEach((s, idx) => {
        const job = jobsMap.get(s.jobId);
        const py = boxY + 106 + idx * (rowH + 10);
        ctx.fillStyle = job ? job.colorHex : '#0a6b4c';
        drawRoundedRect(ctx, cx + 5, py, colW - 10, rowH, 14);
        ctx.fill();

        ctx.fillStyle = '#ffffff';
        ctx.font = '700 18px sans-serif';
        const title = (job ? job.name : 'Ca').slice(0, 8);
        ctx.fillText(title, cx + colW / 2, py + 36);
        ctx.font = '600 17px sans-serif';
        ctx.fillText(formatMinuteOfDay(s.startMinuteOfDay), cx + colW / 2, py + 66);
      });
    }

    if (cfg.showTodayCard) {
      const tShifts = getShiftsForDate(todayIso).slice(0, 3);
      const todayBoxY = Math.min(H - 360, boxY + boxH + 24);
      const todayBoxH = 100 + Math.max(1, tShifts.length) * 58;
      if (alpha > 0) {
        ctx.fillStyle = `rgba(${bgTheme.rgb}, ${alpha.toFixed(2)})`;
        drawRoundedRect(ctx, boxX, todayBoxY, boxW, todayBoxH, 30);
        ctx.fill();
      }
      ctx.strokeStyle = bgTheme.lightText ? 'rgba(255,255,255,0.16)' : 'rgba(15,23,42,0.12)';
      drawRoundedRect(ctx, boxX, todayBoxY, boxW, todayBoxH, 30);
      ctx.stroke();

      ctx.fillStyle = fgPrimary;
      ctx.font = '800 28px sans-serif';
      ctx.textAlign = 'left';
      ctx.fillText(`Hôm nay (${formatVietnameseDate(todayIso)})`, boxX + 26, todayBoxY + 48);

      if (tShifts.length === 0) {
        ctx.fillStyle = fgSecondary;
        ctx.font = '500 23px sans-serif';
        ctx.fillText('Không có lịch làm nào hôm nay', boxX + 26, todayBoxY + 98);
      } else {
        tShifts.forEach((s, idx) => {
          const job = jobsMap.get(s.jobId);
          const y = todayBoxY + 98 + idx * 54;
          ctx.fillStyle = job ? job.colorHex : '#10b981';
          drawRoundedRect(ctx, boxX + 26, y - 22, 8, 30, 4);
          ctx.fill();

          ctx.fillStyle = fgPrimary;
          ctx.font = '700 23px sans-serif';
          const line = `${job ? job.name : 'Ca'} (${formatTimeRange(s.startMinuteOfDay, s.endMinuteOfDay)})`;
          ctx.fillText(line.slice(0, 38), boxX + 46, y);
        });
      }
    }
  }

  root.innerHTML = `
    <div class="modal-backdrop" id="modal-backdrop">
      <div class="modal-sheet">
        <div class="sheet-handle"></div>
        <div class="row-between">
          <h2 class="card-title" style="font-size:17px;">${iconSvg('wallpaper', iconStyle, 18)} Căn chỉnh lịch màn hình khóa</h2>
          <button class="btn btn-sm" id="btn-close-modal" type="button">Đóng</button>
        </div>

        <div class="muted">
          Kéo trực tiếp khung xem trước hoặc chỉnh thanh trượt bên dưới để tránh đồng hồ màn hình khóa, sau đó tải ảnh PNG về máy đặt làm hình nền khóa.
        </div>

        <div class="wall-stage" id="wall-stage">
          <canvas id="wall-canvas" width="1080" height="2340" class="wall-preview-canvas"></canvas>
        </div>

        <div class="grid-2">
          <div class="field">
            <label>Vị trí dọc (<span id="lbl-top">${Math.round(cfg.topRatio * 100)}%</span>)</label>
            <input id="rng-top" type="range" min="22" max="76" value="${Math.round(cfg.topRatio * 100)}" />
          </div>
          <div class="field">
            <label>Độ rộng khung (<span id="lbl-width">${Math.round(cfg.widthFraction * 100)}%</span>)</label>
            <input id="rng-width" type="range" min="68" max="96" value="${Math.round(cfg.widthFraction * 100)}" />
          </div>
        </div>

        <div class="field">
          <label>Màu nền khung lịch</label>
          <div class="chip-group" id="bg-color-chips">
            ${Object.entries(WIDGET_BG_COLORS).map(([k, v]) =>
              `<button class="chip ${cfg.widgetBgColor === k ? 'active' : ''}" data-wbg="${k}" type="button">${v.label}</button>`
            ).join('')}
          </div>
        </div>

        <div class="field">
          <label>Độ mờ nền khung</label>
          <div class="chip-group" id="opacity-chips">
            ${[0, 35, 60, 80].map((pct) =>
              `<button class="chip ${cfg.widgetOpacityPercent === pct ? 'active' : ''}" data-wop="${pct}" type="button">${pct === 0 ? 'Trong suốt' : `Mờ ${pct}%`}</button>`
            ).join('')}
          </div>
        </div>

        <label class="row" style="cursor:pointer;">
          <input id="chk-wall-today" type="checkbox" ${cfg.showTodayCard ? 'checked' : ''} />
          <span style="font-size:13.5px;font-weight:600;">Hiện thêm thẻ "Hôm nay" bên dưới khung tuần</span>
        </label>

        <div class="grid-2">
          <label class="btn" style="cursor:pointer;">
            ${iconSvg('camera', iconStyle, 17)} Chọn ảnh nền
            <input id="wall-bg-input" type="file" accept="image/*" class="hidden" />
          </label>
          <button class="btn" id="btn-reset-wall" type="button">Đặt lại mặc định</button>
        </div>

        <button class="btn btn-primary btn-block" id="btn-download-wall" type="button">
          ${iconSvg('download', iconStyle, 18)} Lưu bố cục và Tải ảnh PNG
        </button>
      </div>
    </div>
  `;

  const previewCanvas = root.querySelector('#wall-canvas');
  const stage = root.querySelector('#wall-stage');

  function redrawPreview() {
    clampConfig();
    paintWallpaperCanvas(previewCanvas, true);
  }

  let dragging = false;
  let startPtr = null;
  stage.onpointerdown = (e) => {
    dragging = true;
    stage.setPointerCapture(e.pointerId);
    startPtr = { x: e.clientX, y: e.clientY, cx: cfg.centerXRatio, ty: cfg.topRatio };
  };
  stage.onpointermove = (e) => {
    if (!dragging || !startPtr) return;
    const rect = stage.getBoundingClientRect();
    if (!rect.width || !rect.height) return;
    cfg.centerXRatio = startPtr.cx + (e.clientX - startPtr.x) / rect.width;
    cfg.topRatio = startPtr.ty + (e.clientY - startPtr.y) / rect.height;
    clampConfig();
    root.querySelector('#rng-top').value = String(Math.round(cfg.topRatio * 100));
    root.querySelector('#lbl-top').textContent = `${Math.round(cfg.topRatio * 100)}%`;
    redrawPreview();
  };
  stage.onpointerup = () => { dragging = false; startPtr = null; };
  stage.onpointercancel = () => { dragging = false; startPtr = null; };

  root.querySelector('#rng-top').oninput = (e) => {
    cfg.topRatio = Number(e.target.value) / 100;
    root.querySelector('#lbl-top').textContent = `${e.target.value}%`;
    redrawPreview();
  };

  root.querySelector('#rng-width').oninput = (e) => {
    cfg.widthFraction = Number(e.target.value) / 100;
    root.querySelector('#lbl-width').textContent = `${e.target.value}%`;
    redrawPreview();
  };

  root.querySelectorAll('[data-wbg]').forEach((btn) => {
    btn.onclick = () => {
      cfg.widgetBgColor = btn.getAttribute('data-wbg');
      root.querySelectorAll('[data-wbg]').forEach((b) => b.classList.toggle('active', b === btn));
      redrawPreview();
    };
  });

  root.querySelectorAll('[data-wop]').forEach((btn) => {
    btn.onclick = () => {
      cfg.widgetOpacityPercent = Number(btn.getAttribute('data-wop'));
      root.querySelectorAll('[data-wop]').forEach((b) => b.classList.toggle('active', b === btn));
      redrawPreview();
    };
  });

  root.querySelector('#chk-wall-today').onchange = (e) => {
    cfg.showTodayCard = e.target.checked;
    redrawPreview();
  };

  root.querySelector('#btn-reset-wall').onclick = () => {
    cfg.centerXRatio = 0.5;
    cfg.topRatio = 0.45;
    cfg.widthFraction = 0.92;
    root.querySelector('#rng-top').value = '45';
    root.querySelector('#lbl-top').textContent = '45%';
    root.querySelector('#rng-width').value = '92';
    root.querySelector('#lbl-width').textContent = '92%';
    redrawPreview();
  };

  root.querySelector('#wall-bg-input').onchange = (e) => {
    const file = e.target.files && e.target.files[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      const img = new Image();
      img.onload = () => {
        customBgImage = img;
        redrawPreview();
      };
      img.src = reader.result;
    };
    reader.readAsDataURL(file);
  };

  root.querySelector('#btn-download-wall').onclick = async () => {
    const exportCanvas = document.createElement('canvas');
    exportCanvas.width = 1080;
    exportCanvas.height = 2340;
    paintWallpaperCanvas(exportCanvas, false);

    const a = document.createElement('a');
    a.href = exportCanvas.toDataURL('image/png');
    a.download = `workpay-man-hinh-khoa-${monday}.png`;
    a.click();

    await onSaveSettings({
      wallCenterXRatio: cfg.centerXRatio,
      wallTopRatio: cfg.topRatio,
      wallWidthFraction: cfg.widthFraction,
      widgetBgColor: cfg.widgetBgColor,
      widgetOpacityPercent: cfg.widgetOpacityPercent,
      wallShowToday: cfg.showTodayCard
    });
    onToast('Đã lưu bố cục và tải ảnh nền màn hình khóa PNG.');
  };

  root.querySelector('#btn-close-modal').onclick = onClose;
  root.querySelector('#modal-backdrop').onclick = (e) => {
    if (e.target.id === 'modal-backdrop') onClose();
  };

  redrawPreview();
}

export function openScheduleScanModal({
  state,
  anchorDate,
  iconStyle,
  onImportShifts,
  onToast,
  onClose
}) {
  const root = document.getElementById('modal-root');
  if (!root) return;

  const activeJobs = state.jobs.filter((j) => j.isActive);
  if (activeJobs.length === 0) {
    onToast('Hãy tạo ít nhất 1 công việc hoặc lịch học trước.');
    return;
  }

  const jobsById = Object.fromEntries(state.jobs.map((j) => [j.id, j]));
  const monday = getMondayOfWeek(anchorDate);
  let rawText = '';
  let photoImg = null;
  let rotationDeg = 0;
  let defaultWorkJobId = (activeJobs.find((j) => j.isPaid) || activeJobs[0]).id;
  let defaultSchoolJobId = (activeJobs.find((j) => !j.isPaid) || activeJobs[0]).id;
  let draftRows = [];
  let seqId = 1;

  function makeRow(date, startMin, endMin, jobId, note) {
    return {
      tempId: seqId++,
      selected: true,
      date,
      startMinuteOfDay: startMin,
      endMinuteOfDay: endMin,
      jobId,
      note: note || ''
    };
  }

  function refreshConflicts() {
    for (const row of draftRows) {
      const nearby = state.shifts.filter((s) =>
        s.date === row.date || s.date === addDaysIso(row.date, -1) || s.date === addDaysIso(row.date, 1)
      );
      row.conflicts = findConflicts(row.date, row.startMinuteOfDay, row.endMinuteOfDay, nearby, jobsById, null);
    }
  }

  function runParseText(text) {
    const res = parseScheduleText(text, monday);
    const chosenDefault = res.looksLikeSchoolSchedule ? defaultSchoolJobId : defaultWorkJobId;
    draftRows = res.items.map((item) =>
      makeRow(item.date, item.startMinuteOfDay, item.endMinuteOfDay, chosenDefault, item.note)
    );
    refreshConflicts();
  }

  function renderPhotoPreview() {
    const canvas = root.querySelector('#scan-photo-canvas');
    if (!canvas || !photoImg) return;
    const swap = rotationDeg % 180 !== 0;
    const maxW = 480;
    const srcW = swap ? photoImg.height : photoImg.width;
    const srcH = swap ? photoImg.width : photoImg.height;
    const scale = Math.min(1, maxW / srcW);
    canvas.width = Math.round(srcW * scale);
    canvas.height = Math.round(srcH * scale);
    const ctx = canvas.getContext('2d');
    ctx.save();
    ctx.translate(canvas.width / 2, canvas.height / 2);
    ctx.rotate((rotationDeg * Math.PI) / 180);
    const drawW = photoImg.width * scale;
    const drawH = photoImg.height * scale;
    ctx.drawImage(photoImg, -drawW / 2, -drawH / 2, drawW, drawH);
    ctx.restore();
  }

  function renderModal() {
    refreshConflicts();
    const validSelected = draftRows.filter((r) => r.selected && (!r.conflicts || r.conflicts.length === 0));
    const hasNativeTextDetector = typeof window !== 'undefined' && 'TextDetector' in window;

    root.innerHTML = `
      <div class="modal-backdrop" id="modal-backdrop">
        <div class="modal-sheet">
          <div class="sheet-handle"></div>
          <div class="row-between">
            <h2 class="card-title" style="font-size:17px;">${iconSvg('camera', iconStyle, 18)} Quét và nhập nhanh lịch tuần</h2>
            <button class="btn btn-sm" id="btn-close-modal" type="button">Đóng</button>
          </div>

          <div class="muted">
            Mở ảnh bảng ca / thời khóa biểu để đối chiếu (có nút xoay 90°), hoặc dán chữ sao chép từ ảnh / Zalo / cổng trường để hệ thống tự tách ngày và khung giờ ngoại tuyến.
          </div>

          <div class="grid-2">
            <label class="btn btn-soft" style="cursor:pointer;">
              ${iconSvg('camera', iconStyle, 17)} Chọn ảnh lịch
              <input id="scan-file" type="file" accept="image/*" class="hidden" />
            </label>
            <button class="btn" id="btn-rotate-photo" type="button" ${photoImg ? '' : 'disabled'}>
              ${iconSvg('rotate', iconStyle, 17)} Xoay 90°
            </button>
          </div>

          ${photoImg ? `
            <div style="background:#0b0f0e;border-radius:14px;padding:8px;text-align:center;">
              <canvas id="scan-photo-canvas" style="max-width:100%;max-height:240px;border-radius:10px;"></canvas>
              ${hasNativeTextDetector ? `<button class="btn btn-sm btn-primary" id="btn-native-ocr" style="margin-top:8px;" type="button">Thử đọc chữ tự động từ ảnh</button>` : ''}
            </div>
          ` : ''}

          <div class="field">
            <label>Dán văn bản lịch làm hoặc thời khóa biểu</label>
            <textarea id="scan-text" class="input" rows="4" placeholder="Ví dụ:&#10;Thứ 2 14/12: 14h-21h Phục vụ Cafe&#10;Thứ 4: 06:45 - 09:15 Lập trình Web (Phòng B304)">${escapeHtml(rawText)}</textarea>
          </div>

          <div class="row-between wrap">
            <button class="btn btn-soft btn-sm" id="btn-parse-text" type="button">Tách lịch từ văn bản</button>
            <button class="btn btn-sm" id="btn-add-blank-row" type="button">+ Thêm 1 dòng tay</button>
          </div>

          ${draftRows.length > 0 ? `
            <div class="divider"></div>
            <div class="row-between">
              <strong>Danh sách chờ nhập (${draftRows.length} buổi)</strong>
              <span class="muted">Hợp lệ: ${validSelected.length}</span>
            </div>
            <div class="stack-sm">
              ${draftRows.map((row, idx) => `
                <div class="card" style="padding:10px;">
                  <div class="row-between">
                    <label class="row" style="cursor:pointer;">
                      <input type="checkbox" data-row-chk="${idx}" ${row.selected ? 'checked' : ''} />
                      <strong>${escapeHtml(formatVietnameseDate(row.date))}</strong>
                    </label>
                    <button class="btn btn-danger btn-sm" data-row-del="${idx}" type="button">Xóa</button>
                  </div>
                  <div class="grid-2" style="margin-top:6px;">
                    <select data-row-job="${idx}">
                      ${activeJobs.map((j) => `<option value="${j.id}" ${j.id === row.jobId ? 'selected' : ''}>${escapeHtml(j.name)}</option>`).join('')}
                    </select>
                    <input class="input" type="date" data-row-date="${idx}" value="${row.date}" />
                  </div>
                  <div class="grid-2" style="margin-top:6px;">
                    <input class="input" type="time" data-row-start="${idx}" value="${formatMinuteOfDay(row.startMinuteOfDay).slice(0, 5)}" />
                    <input class="input" type="time" data-row-end="${idx}" value="${formatMinuteOfDay(row.endMinuteOfDay % 1440).slice(0, 5)}" />
                  </div>
                  <input class="input" style="margin-top:6px;" type="text" data-row-note="${idx}" placeholder="Ghi chú môn học / ca..." value="${escapeHtml(row.note)}" />
                  ${row.conflicts && row.conflicts.length > 0 ? `
                    <div class="conflict-banner" style="margin-top:6px;">
                      ${iconSvg('warning', iconStyle, 16)}
                      <span>Trùng với "${escapeHtml(row.conflicts[0].conflictingJobName)}" (${formatTimeRange(row.conflicts[0].conflictingShift.startMinuteOfDay, row.conflicts[0].conflictingShift.endMinuteOfDay)})</span>
                    </div>
                  ` : ''}
                </div>
              `).join('')}
            </div>
            <button class="btn btn-primary btn-block" id="btn-import-confirm" type="button" ${validSelected.length === 0 ? 'disabled' : ''}>
              ${iconSvg('check', iconStyle, 18)} Lưu ${validSelected.length} lịch hợp lệ vào Tuần
            </button>
          ` : ''}
        </div>
      </div>
    `;

    if (photoImg) renderPhotoPreview();

    root.querySelector('#btn-close-modal').onclick = onClose;
    root.querySelector('#modal-backdrop').onclick = (e) => {
      if (e.target.id === 'modal-backdrop') onClose();
    };

    root.querySelector('#scan-file').onchange = (e) => {
      const file = e.target.files && e.target.files[0];
      if (!file) return;
      const reader = new FileReader();
      reader.onload = () => {
        const img = new Image();
        img.onload = () => {
          photoImg = img;
          rotationDeg = 0;
          renderModal();
        };
        img.src = reader.result;
      };
      reader.readAsDataURL(file);
    };

    const btnRotate = root.querySelector('#btn-rotate-photo');
    if (btnRotate) {
      btnRotate.onclick = () => {
        rotationDeg = (rotationDeg + 90) % 360;
        renderPhotoPreview();
      };
    }

    const btnNativeOcr = root.querySelector('#btn-native-ocr');
    if (btnNativeOcr && 'TextDetector' in window) {
      btnNativeOcr.onclick = async () => {
        try {
          const detector = new window.TextDetector();
          const canvas = root.querySelector('#scan-photo-canvas');
          const detected = await detector.detect(canvas);
          rawText = detected.map((d) => d.rawValue).filter(Boolean).join('\n');
          runParseText(rawText);
          renderModal();
          onToast(`Đã đọc ${detected.length} dòng chữ từ ảnh.`);
        } catch {
          onToast('Trình duyệt chưa hỗ trợ bộ đọc chữ ngoại tuyến trên thiết bị này.');
        }
      };
    }

    root.querySelector('#scan-text').oninput = (e) => {
      rawText = e.target.value;
    };

    root.querySelector('#btn-parse-text').onclick = () => {
      runParseText(rawText);
      if (draftRows.length === 0) {
        onToast('Chưa nhận thấy khung giờ (VD: 14h-21h hoặc 06:45 - 09:15) trong đoạn chữ.');
      }
      renderModal();
    };

    root.querySelector('#btn-add-blank-row').onclick = () => {
      draftRows.push(makeRow(anchorDate, 420, 840, defaultWorkJobId, ''));
      renderModal();
    };

    root.querySelectorAll('[data-row-chk]').forEach((el) => {
      el.onchange = () => {
        draftRows[Number(el.getAttribute('data-row-chk'))].selected = el.checked;
        renderModal();
      };
    });

    root.querySelectorAll('[data-row-del]').forEach((el) => {
      el.onclick = () => {
        draftRows.splice(Number(el.getAttribute('data-row-del')), 1);
        renderModal();
      };
    });

    root.querySelectorAll('[data-row-job]').forEach((el) => {
      el.onchange = () => {
        draftRows[Number(el.getAttribute('data-row-job'))].jobId = Number(el.value);
        renderModal();
      };
    });

    root.querySelectorAll('[data-row-date]').forEach((el) => {
      el.onchange = () => {
        draftRows[Number(el.getAttribute('data-row-date'))].date = el.value;
        renderModal();
      };
    });

    root.querySelectorAll('[data-row-start]').forEach((el) => {
      el.onchange = () => {
        const [h, m] = el.value.split(':').map(Number);
        const row = draftRows[Number(el.getAttribute('data-row-start'))];
        if (Number.isInteger(h) && Number.isInteger(m)) {
          row.startMinuteOfDay = h * 60 + m;
          if (row.endMinuteOfDay <= row.startMinuteOfDay) row.endMinuteOfDay = (row.endMinuteOfDay % 1440) + 1440;
          renderModal();
        }
      };
    });

    root.querySelectorAll('[data-row-end]').forEach((el) => {
      el.onchange = () => {
        const [h, m] = el.value.split(':').map(Number);
        const row = draftRows[Number(el.getAttribute('data-row-end'))];
        if (Number.isInteger(h) && Number.isInteger(m)) {
          const raw = h * 60 + m;
          row.endMinuteOfDay = raw <= row.startMinuteOfDay ? raw + 1440 : raw;
          renderModal();
        }
      };
    });

    root.querySelectorAll('[data-row-note]').forEach((el) => {
      el.oninput = () => {
        draftRows[Number(el.getAttribute('data-row-note'))].note = el.value;
      };
    });

    const btnImport = root.querySelector('#btn-import-confirm');
    if (btnImport) {
      btnImport.onclick = async () => {
        const toInsert = draftRows
          .filter((r) => r.selected && (!r.conflicts || r.conflicts.length === 0))
          .map((r) => {
            const job = jobsById[r.jobId];
            const lead = resolveEffectiveAlarmLead(job, null);
            return {
              jobId: r.jobId,
              date: r.date,
              startMinuteOfDay: r.startMinuteOfDay,
              endMinuteOfDay: r.endMinuteOfDay,
              hourlyRateSnapshot: job && job.isPaid ? job.hourlyRate : 0,
              multiplier: 1.0,
              bonusAmount: resolveEffectiveAllowance(job, r.startMinuteOfDay, null),
              status: 'PLANNED',
              note: r.note.trim(),
              alarmMinuteOfDay: lead != null ? computeAlarmMinuteOfDay(r.startMinuteOfDay, lead) : null
            };
          });
        await onImportShifts(toInsert);
      };
    }
  }

  renderModal();
}
