import {
  calculateBaseAndOtPay,
  calculateMonthlyReport,
  formatCyclePeriod,
  formatMinuteOfDay,
  toLocalIsoDate
} from './logic.js';

const STYLE_DEFAULT = 0;
const STYLE_TITLE = 1;
const STYLE_SUBTITLE = 2;
const STYLE_SECTION = 3;
const STYLE_HEADER = 4;
const STYLE_TEXT_LEFT = 5;
const STYLE_TEXT_CENTER = 6;
const STYLE_CURRENCY = 7;
const STYLE_HOURS = 8;
const STYLE_MULTIPLIER = 9;
const STYLE_INT_CENTER = 10;
const STYLE_TEXT_LEFT_ZEBRA = 11;
const STYLE_TEXT_CENTER_ZEBRA = 12;
const STYLE_CURRENCY_ZEBRA = 13;
const STYLE_HOURS_ZEBRA = 14;
const STYLE_MULTIPLIER_ZEBRA = 15;
const STYLE_INT_CENTER_ZEBRA = 16;
const STYLE_TOTAL_LABEL = 17;
const STYLE_TOTAL_INT = 18;
const STYLE_TOTAL_HOURS = 19;
const STYLE_TOTAL_CURRENCY = 20;
const STYLE_GRAND_TOTAL_CURRENCY = 21;

const CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let i = 0; i < 256; i++) {
    let c = i;
    for (let k = 0; k < 8; k++) {
      c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
    }
    table[i] = c >>> 0;
  }
  return table;
})();

function crc32(bytes) {
  let c = 0xffffffff;
  for (let i = 0; i < bytes.length; i++) {
    c = CRC_TABLE[(c ^ bytes[i]) & 0xff] ^ (c >>> 8);
  }
  return (c ^ 0xffffffff) >>> 0;
}

function buildZipBytes(entries) {
  const encoder = new TextEncoder();
  const fileRecords = [];
  let offset = 0;

  for (const entry of entries) {
    const nameBytes = encoder.encode(entry.name);
    const dataBytes = typeof entry.content === 'string' ? encoder.encode(entry.content) : entry.content;
    const crc = crc32(dataBytes);

    const localHeader = new Uint8Array(30 + nameBytes.length);
    const lv = new DataView(localHeader.buffer);
    lv.setUint32(0, 0x04034b50, true);
    lv.setUint16(4, 20, true);
    lv.setUint16(6, 0x0800, true); // UTF-8 filename flag
    lv.setUint16(8, 0, true); // STORE (no compression)
    lv.setUint16(10, 0, true);
    lv.setUint16(12, 0x5421, true);
    lv.setUint32(14, crc, true);
    lv.setUint32(18, dataBytes.length, true);
    lv.setUint32(22, dataBytes.length, true);
    lv.setUint16(26, nameBytes.length, true);
    lv.setUint16(28, 0, true);
    localHeader.set(nameBytes, 30);

    fileRecords.push({ nameBytes, dataBytes, crc, offset, localHeader });
    offset += localHeader.length + dataBytes.length;
  }

  const centralHeaders = [];
  let centralSize = 0;
  for (const rec of fileRecords) {
    const ch = new Uint8Array(46 + rec.nameBytes.length);
    const cv = new DataView(ch.buffer);
    cv.setUint32(0, 0x02014b50, true);
    cv.setUint16(4, 20, true);
    cv.setUint16(6, 20, true);
    cv.setUint16(8, 0x0800, true);
    cv.setUint16(10, 0, true);
    cv.setUint16(12, 0, true);
    cv.setUint16(14, 0x5421, true);
    cv.setUint32(16, rec.crc, true);
    cv.setUint32(20, rec.dataBytes.length, true);
    cv.setUint32(24, rec.dataBytes.length, true);
    cv.setUint16(28, rec.nameBytes.length, true);
    cv.setUint16(30, 0, true);
    cv.setUint16(32, 0, true);
    cv.setUint16(34, 0, true);
    cv.setUint16(36, 0, true);
    cv.setUint32(38, 0, true);
    cv.setUint32(42, rec.offset, true);
    ch.set(rec.nameBytes, 46);
    centralHeaders.push(ch);
    centralSize += ch.length;
  }

  const eocd = new Uint8Array(22);
  const ev = new DataView(eocd.buffer);
  ev.setUint32(0, 0x06054b50, true);
  ev.setUint16(4, 0, true);
  ev.setUint16(6, 0, true);
  ev.setUint16(8, fileRecords.length, true);
  ev.setUint16(10, fileRecords.length, true);
  ev.setUint32(12, centralSize, true);
  ev.setUint32(16, offset, true);
  ev.setUint16(20, 0, true);

  const totalLen = offset + centralSize + eocd.length;
  const out = new Uint8Array(totalLen);
  let ptr = 0;
  for (const rec of fileRecords) {
    out.set(rec.localHeader, ptr);
    ptr += rec.localHeader.length;
    out.set(rec.dataBytes, ptr);
    ptr += rec.dataBytes.length;
  }
  for (const ch of centralHeaders) {
    out.set(ch, ptr);
    ptr += ch.length;
  }
  out.set(eocd, ptr);
  return out;
}

function colLetter(idx) {
  return String.fromCharCode(65 + idx);
}

function stripInvalidXml(str) {
  return String(str ?? '').replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F]/g, '');
}

function sanitizeFormulaText(str) {
  if (!str) return '';
  const c = str[0];
  return (c === '=' || c === '+' || c === '-' || c === '@' || c === '\t' || c === '\r') ? `'${str}` : str;
}

function escapeXml(str) {
  return str.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

function textCell(col, row, style, rawText, sanitize = true) {
  const cleaned = stripInvalidXml(rawText);
  const safe = sanitize ? sanitizeFormulaText(cleaned) : cleaned;
  const escaped = escapeXml(safe);
  return `<c r="${colLetter(col)}${row}" s="${style}" t="inlineStr"><is><t xml:space="preserve">${escaped}</t></is></c>`;
}

function numberCell(col, row, style, value) {
  return `<c r="${colLetter(col)}${row}" s="${style}"><v>${value}</v></c>`;
}

function formulaCell(col, row, style, formula, cachedValue) {
  return `<c r="${colLetter(col)}${row}" s="${style}"><f>${formula}</f><v>${cachedValue}</v></c>`;
}

function blankCell(col, row, style) {
  return `<c r="${colLetter(col)}${row}" s="${style}"/>`;
}

function mergedRow(rowIdx, height, startCol, endCol, firstCellXml, fillStyle) {
  let cells = firstCellXml;
  for (let c = startCol + 1; c <= endCol; c++) {
    cells += blankCell(c, rowIdx, fillStyle);
  }
  return `<row r="${rowIdx}" ht="${height}" customHeight="1">${cells}</row>\n`;
}

function formatIsoDisplay(isoDate) {
  const parts = String(isoDate || '').split('-');
  return parts.length === 3 ? `${parts[2]}/${parts[1]}/${parts[0]}` : String(isoDate || '');
}

function buildTemplateSummaryText(countsByName, customCount) {
  const parts = Object.entries(countsByName || {}).map(([n, c]) => `${n}: ${c}`);
  if (customCount > 0) parts.push(`Ca khác: ${customCount}`);
  return parts.length > 0 ? parts.join(', ') : 'Chưa có ca chốt';
}

function buildSheetXml(yearMonth, jobs, shifts, adjustments, shiftTemplates = [], exportedIso = toLocalIsoDate(new Date())) {
  const [y, m] = yearMonth.split('-');
  const monthTitle = `${m}/${y}`;
  const cyclePeriod = formatCyclePeriod(yearMonth);

  const paidById = new Map(jobs.filter((j) => j.isPaid).map((j) => [j.id, j]));
  const monthPrefix = `${yearMonth}-`;
  const completedShifts = shifts
    .filter((s) => s.status === 'COMPLETED' && s.date.startsWith(monthPrefix) && paidById.has(s.jobId))
    .sort((a, b) => (a.date === b.date ? a.startMinuteOfDay - b.startMinuteOfDay : a.date.localeCompare(b.date)));
  const monthAdjs = adjustments.filter((a) => a.yearMonth === yearMonth && paidById.has(a.jobId));

  const report = calculateMonthlyReport(yearMonth, jobs, shifts, adjustments, shiftTemplates);

  const colWidths = [6.0, 13.0, 22.0, 10.0, 10.0, 11.0, 15.0, 11.0, 16.0, 16.0, 17.0, 26.0];
  let rowsXml = '';
  const mergeRefs = [];
  let rowIndex = 1;

  mergeRefs.push(`A${rowIndex}:L${rowIndex}`);
  rowsXml += mergedRow(rowIndex, 30, 0, 11, textCell(0, rowIndex, STYLE_TITLE, `BẢNG CHẤM CÔNG VÀ LƯƠNG THÁNG ${monthTitle}`, false), STYLE_TITLE);
  rowIndex++;

  mergeRefs.push(`A${rowIndex}:L${rowIndex}`);
  const subtitle = `Kỳ lương: ${cyclePeriod} • Ngày xuất: ${formatIsoDisplay(exportedIso)} • Danh mục tính lương: ${report.jobSummaries.length}`;
  rowsXml += mergedRow(rowIndex, 20, 0, 11, textCell(0, rowIndex, STYLE_SUBTITLE, subtitle, false), STYLE_SUBTITLE);
  rowIndex++;

  rowsXml += `<row r="${rowIndex++}" ht="10" customHeight="1"/>\n`;

  mergeRefs.push(`A${rowIndex}:L${rowIndex}`);
  rowsXml += mergedRow(rowIndex, 24, 0, 11, textCell(0, rowIndex, STYLE_SECTION, 'I. TỔNG HỢP THU NHẬP THEO CÔNG VIỆC', false), STYLE_SECTION);
  rowIndex++;

  const sumHeaderRow = rowIndex++;
  mergeRefs.push(`B${sumHeaderRow}:C${sumHeaderRow}`);
  mergeRefs.push(`K${sumHeaderRow}:L${sumHeaderRow}`);
  rowsXml += `<row r="${sumHeaderRow}" ht="28" customHeight="1">` +
    textCell(0, sumHeaderRow, STYLE_HEADER, 'STT', false) +
    textCell(1, sumHeaderRow, STYLE_HEADER, 'Công việc', false) +
    blankCell(2, sumHeaderRow, STYLE_HEADER) +
    textCell(3, sumHeaderRow, STYLE_HEADER, 'Số ca', false) +
    textCell(4, sumHeaderRow, STYLE_HEADER, 'Tổng giờ', false) +
    textCell(5, sumHeaderRow, STYLE_HEADER, 'Đơn giá/h\n(VNĐ)', false) +
    textCell(6, sumHeaderRow, STYLE_HEADER, 'Lương ca và OT\n(VNĐ)', false) +
    textCell(7, sumHeaderRow, STYLE_HEADER, 'Phụ cấp / Tip\n(VNĐ)', false) +
    textCell(8, sumHeaderRow, STYLE_HEADER, 'Thưởng / Trừ tháng\n(VNĐ)', false) +
    textCell(9, sumHeaderRow, STYLE_HEADER, 'Thực nhận\n(VNĐ)', false) +
    textCell(10, sumHeaderRow, STYLE_HEADER, 'Thống kê ca mẫu', false) +
    blankCell(11, sumHeaderRow, STYLE_HEADER) +
    '</row>\n';

  const sumStartRow = rowIndex;
  if (report.jobSummaries.length === 0) {
    mergeRefs.push(`A${rowIndex}:L${rowIndex}`);
    rowsXml += mergedRow(rowIndex, 20, 0, 11, textCell(0, rowIndex, STYLE_TEXT_CENTER, 'Chưa có công việc tính lương hoạt động trong tháng này', false), STYLE_TEXT_CENTER);
    rowIndex++;
  } else {
    report.jobSummaries.forEach((summary, idx) => {
      const r = rowIndex++;
      const isZebra = idx % 2 === 1;
      const sText = isZebra ? STYLE_TEXT_LEFT_ZEBRA : STYLE_TEXT_LEFT;
      const sInt = isZebra ? STYLE_INT_CENTER_ZEBRA : STYLE_INT_CENTER;
      const sHours = isZebra ? STYLE_HOURS_ZEBRA : STYLE_HOURS;
      const sCur = isZebra ? STYLE_CURRENCY_ZEBRA : STYLE_CURRENCY;
      const breakdownNote = buildTemplateSummaryText(summary.templateCountsByName, summary.customShiftCount);
      colWidths[2] = Math.max(colWidths[2], Math.min(34, summary.job.name.length + 3));
      colWidths[11] = Math.max(colWidths[11], Math.min(32, breakdownNote.length * 0.55));

      mergeRefs.push(`B${r}:C${r}`);
      mergeRefs.push(`K${r}:L${r}`);
      rowsXml += `<row r="${r}" ht="22" customHeight="1">` +
        numberCell(0, r, sInt, String(idx + 1)) +
        textCell(1, r, sText, summary.job.name, true) +
        blankCell(2, r, sText) +
        numberCell(3, r, sInt, String(summary.completedShiftCount)) +
        numberCell(4, r, sHours, (summary.totalMinutes / 60).toFixed(2)) +
        numberCell(5, r, sCur, String(summary.job.hourlyRate)) +
        numberCell(6, r, sCur, String(summary.baseAndOtPay)) +
        numberCell(7, r, sCur, String(summary.totalShiftBonus)) +
        numberCell(8, r, sCur, String(summary.totalAdjustments)) +
        formulaCell(9, r, sCur, `G${r}+H${r}+I${r}`, String(summary.netPay)) +
        textCell(10, r, sText, breakdownNote, true) +
        blankCell(11, r, sText) +
        '</row>\n';
    });
  }
  const sumEndRow = rowIndex - 1;

  const sumTotalRow = rowIndex++;
  mergeRefs.push(`A${sumTotalRow}:C${sumTotalRow}`);
  mergeRefs.push(`K${sumTotalRow}:L${sumTotalRow}`);
  rowsXml += `<row r="${sumTotalRow}" ht="24" customHeight="1">` +
    textCell(0, sumTotalRow, STYLE_TOTAL_LABEL, 'TỔNG CỘNG BẢNG TỔNG HỢP', false) +
    blankCell(1, sumTotalRow, STYLE_TOTAL_LABEL) +
    blankCell(2, sumTotalRow, STYLE_TOTAL_LABEL);
  if (report.jobSummaries.length > 0) {
    const totalBaseOt = report.jobSummaries.reduce((a, b) => a + b.baseAndOtPay, 0);
    const totalShiftBonus = report.jobSummaries.reduce((a, b) => a + b.totalShiftBonus, 0);
    const totalAdj = report.jobSummaries.reduce((a, b) => a + b.totalAdjustments, 0);
    rowsXml +=
      formulaCell(3, sumTotalRow, STYLE_TOTAL_INT, `SUM(D${sumStartRow}:D${sumEndRow})`, String(report.totalCompletedShifts)) +
      formulaCell(4, sumTotalRow, STYLE_TOTAL_HOURS, `SUM(E${sumStartRow}:E${sumEndRow})`, (report.totalMinutes / 60).toFixed(2)) +
      blankCell(5, sumTotalRow, STYLE_TOTAL_LABEL) +
      formulaCell(6, sumTotalRow, STYLE_TOTAL_CURRENCY, `SUM(G${sumStartRow}:G${sumEndRow})`, String(totalBaseOt)) +
      formulaCell(7, sumTotalRow, STYLE_TOTAL_CURRENCY, `SUM(H${sumStartRow}:H${sumEndRow})`, String(totalShiftBonus)) +
      formulaCell(8, sumTotalRow, STYLE_TOTAL_CURRENCY, `SUM(I${sumStartRow}:I${sumEndRow})`, String(totalAdj)) +
      formulaCell(9, sumTotalRow, STYLE_GRAND_TOTAL_CURRENCY, `SUM(J${sumStartRow}:J${sumEndRow})`, String(report.totalGrossIncome));
  } else {
    rowsXml +=
      numberCell(3, sumTotalRow, STYLE_TOTAL_INT, '0') +
      numberCell(4, sumTotalRow, STYLE_TOTAL_HOURS, '0.00') +
      blankCell(5, sumTotalRow, STYLE_TOTAL_LABEL) +
      numberCell(6, sumTotalRow, STYLE_TOTAL_CURRENCY, '0') +
      numberCell(7, sumTotalRow, STYLE_TOTAL_CURRENCY, '0') +
      numberCell(8, sumTotalRow, STYLE_TOTAL_CURRENCY, '0') +
      numberCell(9, sumTotalRow, STYLE_GRAND_TOTAL_CURRENCY, '0');
  }
  rowsXml += blankCell(10, sumTotalRow, STYLE_TOTAL_LABEL) + blankCell(11, sumTotalRow, STYLE_TOTAL_LABEL) + '</row>\n';

  rowsXml += `<row r="${rowIndex++}" ht="12" customHeight="1"/>\n`;

  mergeRefs.push(`A${rowIndex}:L${rowIndex}`);
  rowsXml += mergedRow(rowIndex, 24, 0, 11, textCell(0, rowIndex, STYLE_SECTION, 'II. CHI TIẾT CA LÀM VÀ KHOẢN ĐIỀU CHỈNH', false), STYLE_SECTION);
  rowIndex++;

  const detHeaderRow = rowIndex++;
  const detHeaders = [
    'STT', 'Ngày', 'Công việc', 'Giờ vào', 'Giờ ra', 'Số giờ',
    'Đơn giá\n(VNĐ/h)', 'Hệ số', 'Lương ca và OT\n(VNĐ)',
    'Thưởng / Điều chỉnh\n(VNĐ)', 'Thành tiền\n(VNĐ)', 'Ghi chú / Nội dung'
  ];
  rowsXml += `<row r="${detHeaderRow}" ht="28" customHeight="1">` +
    detHeaders.map((lbl, c) => textCell(c, detHeaderRow, STYLE_HEADER, lbl, false)).join('') +
    '</row>\n';

  const detStartRow = rowIndex;
  let detailCounter = 0;
  let totalDetailBaseOt = 0;
  let totalDetailAdj = 0;

  for (const s of completedShifts) {
    detailCounter++;
    const r = rowIndex++;
    const z = detailCounter % 2 === 0;
    const jobName = paidById.get(s.jobId)?.name || '';
    const durMin = Math.max(0, s.endMinuteOfDay - s.startMinuteOfDay);
    const baseOt = calculateBaseAndOtPay(s.startMinuteOfDay, s.endMinuteOfDay, s.hourlyRateSnapshot, s.multiplier);
    const bonus = Number(s.bonusAmount) || 0;
    totalDetailBaseOt += baseOt;
    totalDetailAdj += bonus;

    colWidths[2] = Math.max(colWidths[2], Math.min(34, jobName.length + 3));
    colWidths[11] = Math.max(colWidths[11], Math.min(40, (s.note || '').length + 3));

    rowsXml += `<row r="${r}" ht="21" customHeight="1">` +
      numberCell(0, r, z ? STYLE_INT_CENTER_ZEBRA : STYLE_INT_CENTER, String(detailCounter)) +
      textCell(1, r, z ? STYLE_TEXT_CENTER_ZEBRA : STYLE_TEXT_CENTER, formatIsoDisplay(s.date), false) +
      textCell(2, r, z ? STYLE_TEXT_LEFT_ZEBRA : STYLE_TEXT_LEFT, jobName, true) +
      textCell(3, r, z ? STYLE_TEXT_CENTER_ZEBRA : STYLE_TEXT_CENTER, formatMinuteOfDay(s.startMinuteOfDay), false) +
      textCell(4, r, z ? STYLE_TEXT_CENTER_ZEBRA : STYLE_TEXT_CENTER, formatMinuteOfDay(s.endMinuteOfDay), false) +
      numberCell(5, r, z ? STYLE_HOURS_ZEBRA : STYLE_HOURS, (durMin / 60).toFixed(2)) +
      numberCell(6, r, z ? STYLE_CURRENCY_ZEBRA : STYLE_CURRENCY, String(s.hourlyRateSnapshot)) +
      numberCell(7, r, z ? STYLE_MULTIPLIER_ZEBRA : STYLE_MULTIPLIER, Number(s.multiplier || 1).toFixed(1)) +
      numberCell(8, r, z ? STYLE_CURRENCY_ZEBRA : STYLE_CURRENCY, String(baseOt)) +
      numberCell(9, r, z ? STYLE_CURRENCY_ZEBRA : STYLE_CURRENCY, String(bonus)) +
      formulaCell(10, r, z ? STYLE_CURRENCY_ZEBRA : STYLE_CURRENCY, `I${r}+J${r}`, String(baseOt + bonus)) +
      textCell(11, r, z ? STYLE_TEXT_LEFT_ZEBRA : STYLE_TEXT_LEFT, s.note || '', true) +
      '</row>\n';
  }

  for (const adj of monthAdjs) {
    detailCounter++;
    const r = rowIndex++;
    const z = detailCounter % 2 === 0;
    const jobName = paidById.get(adj.jobId)?.name || '';
    const amt = Number(adj.amount) || 0;
    totalDetailAdj += amt;
    colWidths[11] = Math.max(colWidths[11], Math.min(40, (adj.title || '').length + 3));

    rowsXml += `<row r="${r}" ht="21" customHeight="1">` +
      numberCell(0, r, z ? STYLE_INT_CENTER_ZEBRA : STYLE_INT_CENTER, String(detailCounter)) +
      textCell(1, r, z ? STYLE_TEXT_CENTER_ZEBRA : STYLE_TEXT_CENTER, `Tháng ${monthTitle}`, false) +
      textCell(2, r, z ? STYLE_TEXT_LEFT_ZEBRA : STYLE_TEXT_LEFT, jobName, true) +
      textCell(3, r, z ? STYLE_TEXT_CENTER_ZEBRA : STYLE_TEXT_CENTER, '-', false) +
      textCell(4, r, z ? STYLE_TEXT_CENTER_ZEBRA : STYLE_TEXT_CENTER, '-', false) +
      numberCell(5, r, z ? STYLE_HOURS_ZEBRA : STYLE_HOURS, '0.00') +
      numberCell(6, r, z ? STYLE_CURRENCY_ZEBRA : STYLE_CURRENCY, '0') +
      numberCell(7, r, z ? STYLE_MULTIPLIER_ZEBRA : STYLE_MULTIPLIER, '1.0') +
      numberCell(8, r, z ? STYLE_CURRENCY_ZEBRA : STYLE_CURRENCY, '0') +
      numberCell(9, r, z ? STYLE_CURRENCY_ZEBRA : STYLE_CURRENCY, String(amt)) +
      formulaCell(10, r, z ? STYLE_CURRENCY_ZEBRA : STYLE_CURRENCY, `I${r}+J${r}`, String(amt)) +
      textCell(11, r, z ? STYLE_TEXT_LEFT_ZEBRA : STYLE_TEXT_LEFT, adj.title || '', true) +
      '</row>\n';
  }

  if (detailCounter === 0) {
    mergeRefs.push(`A${rowIndex}:L${rowIndex}`);
    rowsXml += mergedRow(rowIndex, 22, 0, 11, textCell(0, rowIndex, STYLE_TEXT_CENTER, 'Chưa có ca đã chốt hoặc khoản điều chỉnh nào trong tháng này', false), STYLE_TEXT_CENTER);
    rowIndex++;
  }
  const detEndRow = rowIndex - 1;

  const detTotalRow = rowIndex;
  mergeRefs.push(`A${detTotalRow}:E${detTotalRow}`);
  rowsXml += `<row r="${detTotalRow}" ht="25" customHeight="1">` +
    textCell(0, detTotalRow, STYLE_TOTAL_LABEL, 'TỔNG THU NHẬP GỘP', false) +
    blankCell(1, detTotalRow, STYLE_TOTAL_LABEL) +
    blankCell(2, detTotalRow, STYLE_TOTAL_LABEL) +
    blankCell(3, detTotalRow, STYLE_TOTAL_LABEL) +
    blankCell(4, detTotalRow, STYLE_TOTAL_LABEL);
  if (detailCounter > 0) {
    rowsXml +=
      formulaCell(5, detTotalRow, STYLE_TOTAL_HOURS, `SUM(F${detStartRow}:F${detEndRow})`, (report.totalMinutes / 60).toFixed(2)) +
      blankCell(6, detTotalRow, STYLE_TOTAL_LABEL) +
      blankCell(7, detTotalRow, STYLE_TOTAL_LABEL) +
      formulaCell(8, detTotalRow, STYLE_TOTAL_CURRENCY, `SUM(I${detStartRow}:I${detEndRow})`, String(totalDetailBaseOt)) +
      formulaCell(9, detTotalRow, STYLE_TOTAL_CURRENCY, `SUM(J${detStartRow}:J${detEndRow})`, String(totalDetailAdj)) +
      formulaCell(10, detTotalRow, STYLE_GRAND_TOTAL_CURRENCY, `SUM(K${detStartRow}:K${detEndRow})`, String(report.totalGrossIncome));
  } else {
    rowsXml +=
      numberCell(5, detTotalRow, STYLE_TOTAL_HOURS, '0.00') +
      blankCell(6, detTotalRow, STYLE_TOTAL_LABEL) +
      blankCell(7, detTotalRow, STYLE_TOTAL_LABEL) +
      numberCell(8, detTotalRow, STYLE_TOTAL_CURRENCY, '0') +
      numberCell(9, detTotalRow, STYLE_TOTAL_CURRENCY, '0') +
      numberCell(10, detTotalRow, STYLE_GRAND_TOTAL_CURRENCY, '0');
  }
  rowsXml += textCell(11, detTotalRow, STYLE_TOTAL_LABEL, `${report.totalCompletedShifts} ca đã chốt`, false) + '</row>\n';

  const colsXml = '<cols>\n' + colWidths.map((w, idx) =>
    `<col min="${idx + 1}" max="${idx + 1}" width="${Math.max(6, Math.min(42, w)).toFixed(1)}" customWidth="1"/>`
  ).join('\n') + '\n</cols>\n';

  const mergesXml = mergeRefs.length === 0 ? '' :
    `<mergeCells count="${mergeRefs.length}">\n${mergeRefs.map((r) => `<mergeCell ref="${r}"/>`).join('\n')}\n</mergeCells>\n`;

  return `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<sheetPr><pageSetUpPr fitToPage="1"/></sheetPr>
<dimension ref="A1:L${detTotalRow}"/>
<sheetViews><sheetView tabSelected="1" workbookViewId="0"/></sheetViews>
<sheetFormatPr defaultRowHeight="20"/>
${colsXml}<sheetData>
${rowsXml}</sheetData>
${mergesXml}<pageMargins left="0.4" right="0.4" top="0.5" bottom="0.5" header="0.3" footer="0.3"/>
<pageSetup orientation="landscape" paperSize="9" fitToWidth="1" fitToHeight="0"/>
</worksheet>`;
}

const CONTENT_TYPES_XML = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>`;

const ROOT_RELS_XML = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>`;

const WORKBOOK_XML = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="BangLuong" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>`;

const WORKBOOK_RELS_XML = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>`;

const STYLES_XML = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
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
</styleSheet>`;

export function generateMonthlyXlsxBytes(yearMonth, jobs, shifts, adjustments, shiftTemplates = [], exportedIso = toLocalIsoDate(new Date())) {
  const sheetXml = buildSheetXml(yearMonth, jobs, shifts, adjustments, shiftTemplates, exportedIso);
  return buildZipBytes([
    { name: '[Content_Types].xml', content: CONTENT_TYPES_XML },
    { name: '_rels/.rels', content: ROOT_RELS_XML },
    { name: 'xl/workbook.xml', content: WORKBOOK_XML },
    { name: 'xl/_rels/workbook.xml.rels', content: WORKBOOK_RELS_XML },
    { name: 'xl/styles.xml', content: STYLES_XML },
    { name: 'xl/worksheets/sheet1.xml', content: sheetXml }
  ]);
}
