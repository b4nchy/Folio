import * as XLSX from 'xlsx';
import { app, loadDocument, ready, fail, post } from './common.js';

const MAX_ROWS = 20000;
const MAX_COLS = 400;
const CHUNK = 250;

function colName(c) {
  let s = '';
  c += 1;
  while (c > 0) { const m = (c - 1) % 26; s = String.fromCharCode(65 + m) + s; c = Math.floor((c - 1) / 26); }
  return s;
}

function cellAt(ws, r, c) {
  const d = ws['!data'];
  if (d) return d[r] && d[r][c];
  return ws[XLSX.utils.encode_cell({ r, c })];
}

/** Real used area: ignores rows/columns that only carry formatting. */
function usedRange(ws) {
  const ref = ws['!ref'];
  if (!ref) return null;
  const range = XLSX.utils.decode_range(ref);
  let maxR = -1, maxC = -1;
  const d = ws['!data'];
  if (d) {
    for (let r = range.s.r; r <= range.e.r && r < d.length; r++) {
      const row = d[r];
      if (!row) continue;
      for (let c = 0; c < row.length; c++) {
        const cell = row[c];
        if (cell && (cell.v !== undefined && cell.v !== '' || cell.f)) {
          if (r > maxR) maxR = r;
          if (c > maxC) maxC = c;
        }
      }
    }
  }
  (ws['!merges'] || []).forEach((m) => { maxR = Math.max(maxR, m.e.r); maxC = Math.max(maxC, m.e.c); });
  if (maxR < 0) return null;
  return { s: { r: 0, c: 0 }, e: { r: maxR, c: maxC } };
}

function cellText(cell) {
  if (!cell) return '';
  if (cell.w !== undefined) return cell.w;
  if (cell.v === undefined || cell.v === null) return '';
  if (cell.v instanceof Date) return cell.v.toLocaleDateString();
  return String(cell.v);
}

function colWidth(ws, c) {
  const col = (ws['!cols'] || [])[c];
  if (col) {
    if (col.hidden) return 0;
    if (col.wpx) return Math.round(col.wpx);
    if (col.wch) return Math.round(col.wch * 7 + 10);
    if (col.width) return Math.round(col.width * 7 + 5);
  }
  return 88;
}

function rowHeight(ws, r) {
  const row = (ws['!rows'] || [])[r];
  if (row) {
    if (row.hidden) return 0;
    if (row.hpx) return Math.max(22, Math.round(row.hpx * 1.25));
  }
  return 0;
}

function fillColor(cell) {
  const s = cell && cell.s;
  if (!s) return null;
  const fg = s.fgColor && s.fgColor.rgb;
  if (s.patternType && s.patternType !== 'none' && fg && /^[0-9A-Fa-f]{6,8}$/.test(fg)) {
    const hex = fg.length === 8 ? fg.slice(2) : fg;
    if (hex.toUpperCase() === 'FFFFFF') return null;
    return '#' + hex;
  }
  return null;
}

let renderToken = 0;

function renderSheet(wb, idx, host, info) {
  const token = ++renderToken;
  const ws = wb.Sheets[wb.SheetNames[idx]];
  host.innerHTML = '';
  host.scrollTo(0, 0);
  const range = usedRange(ws);
  if (!range) {
    host.innerHTML = '<div class="empty-sheet">This sheet is empty</div>';
    return;
  }
  const lastR = Math.min(range.e.r, MAX_ROWS - 1);
  const lastC = Math.min(range.e.c, MAX_COLS - 1);

  // Merged cells: anchor -> span, covered cells -> skip.
  const anchors = new Map();
  const covered = new Set();
  (ws['!merges'] || []).forEach((m) => {
    if (m.s.r > lastR || m.s.c > lastC) return;
    const er = Math.min(m.e.r, lastR), ec = Math.min(m.e.c, lastC);
    anchors.set(m.s.r + ':' + m.s.c, { rs: er - m.s.r + 1, cs: ec - m.s.c + 1 });
    for (let r = m.s.r; r <= er; r++) for (let c = m.s.c; c <= ec; c++) if (r !== m.s.r || c !== m.s.c) covered.add(r + ':' + c);
  });

  const table = document.createElement('table');
  table.className = 'sheet';
  const colgroup = document.createElement('colgroup');
  const rh = document.createElement('col');
  rh.style.width = (String(lastR + 1).length * 9 + 22) + 'px';
  colgroup.appendChild(rh);
  for (let c = 0; c <= lastC; c++) {
    const col = document.createElement('col');
    col.style.width = colWidth(ws, c) + 'px';
    colgroup.appendChild(col);
  }
  table.appendChild(colgroup);

  const thead = document.createElement('thead');
  const htr = document.createElement('tr');
  const corner = document.createElement('th');
  corner.className = 'corner';
  htr.appendChild(corner);
  for (let c = 0; c <= lastC; c++) {
    const th = document.createElement('th');
    th.textContent = colName(c);
    if (colWidth(ws, c) === 0) th.className = 'hidden';
    htr.appendChild(th);
  }
  thead.appendChild(htr);
  table.appendChild(thead);
  const tbody = document.createElement('tbody');
  table.appendChild(tbody);
  host.appendChild(table);

  let r = 0;
  const step = () => {
    if (token !== renderToken) return;
    const frag = document.createDocumentFragment();
    const end = Math.min(lastR, r + CHUNK - 1);
    for (; r <= end; r++) {
      const tr = document.createElement('tr');
      const h = rowHeight(ws, r);
      if (h === 0 && ws['!rows'] && ws['!rows'][r] && ws['!rows'][r].hidden) tr.className = 'hidden';
      else if (h) tr.style.height = h + 'px';
      const th = document.createElement('th');
      th.textContent = r + 1;
      tr.appendChild(th);
      for (let c = 0; c <= lastC; c++) {
        const key = r + ':' + c;
        if (covered.has(key)) continue;
        const td = document.createElement('td');
        const span = anchors.get(key);
        if (span) { if (span.rs > 1) td.rowSpan = span.rs; if (span.cs > 1) td.colSpan = span.cs; }
        const cell = cellAt(ws, r, c);
        if (cell) {
          const text = cellText(cell);
          if (text) td.textContent = text;
          if (cell.t === 'n' || cell.t === 'd') td.className = 'num';
          else if (cell.t === 'b') td.className = 'bool';
          else if (cell.t === 'e') td.className = 'err';
          const fill = fillColor(cell);
          if (fill) { td.style.background = fill; td.classList.add('filled'); }
        }
        tr.appendChild(td);
      }
      frag.appendChild(tr);
    }
    tbody.appendChild(frag);
    if (r <= lastR) requestAnimationFrame(step);
    else if (range.e.r > lastR || range.e.c > lastC) {
      const note = document.createElement('div');
      note.className = 'sheet-note';
      note.textContent = 'Showing the first ' + (lastR + 1).toLocaleString() + ' rows and ' + (lastC + 1) + ' columns.';
      host.appendChild(note);
    }
  };
  step();
  if (info) post({ type: 'sheet', index: idx, name: wb.SheetNames[idx] });
}

(async () => {
  try {
    const buf = await loadDocument();
    const wb = XLSX.read(buf, { type: 'array', dense: true, cellStyles: true, cellDates: true, cellNF: true });
    // The sheet scrolls inside its own box so a wide table never widens the page
    // (which would make Chrome rescale everything and break sticky headers).
    document.body.classList.add('sheet-mode');
    const host = document.createElement('div');
    host.className = 'sheet-host';
    app().appendChild(host);

    const visible = wb.SheetNames.map((n, i) => i).filter((i) => {
      const meta = wb.Workbook && wb.Workbook.Sheets && wb.Workbook.Sheets[i];
      return !meta || !meta.Hidden;
    });

    if (visible.length > 1) {
      document.body.classList.add('has-tabs');
      const bar = document.createElement('nav');
      bar.className = 'sheet-tabs';
      visible.forEach((i, k) => {
        const b = document.createElement('button');
        b.textContent = wb.SheetNames[i];
        if (k === 0) b.classList.add('active');
        b.addEventListener('click', () => {
          if (b.classList.contains('active')) return;
          bar.querySelectorAll('button').forEach((x) => x.classList.remove('active'));
          b.classList.add('active');
          b.scrollIntoView({ behavior: 'smooth', inline: 'center', block: 'nearest' });
          host.classList.add('switching');
          setTimeout(() => {
            renderSheet(wb, i, host, true);
            requestAnimationFrame(() => host.classList.remove('switching'));
          }, 120);
        });
        bar.appendChild(b);
      });
      document.body.appendChild(bar);
    }
    renderSheet(wb, visible[0] || 0, host, false);
    ready({ pages: 0, sheets: visible.length });
  } catch (e) {
    fail(e);
  }
})();
