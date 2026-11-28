// Student list. Everything is loaded once and filtered, sorted and paged in
// the browser, so search reacts on every keystroke. Filters live in the URL,
// which makes links like /students.html?risk=HIGH from the dashboard work and
// lets people bookmark a view.

const PAGE_SIZE = 15;
const RISK_ORDER = ['HIGH', 'MEDIUM', 'LOW', 'NONE'];

const view = {
  all: [],
  q: UI.query('q') || '',
  semester: UI.query('semester') || '',
  branch: UI.query('branch') || '',
  risk: (UI.query('risk') || '').toUpperCase(),
  sort: UI.query('sort') === 'attendance' ? { key: 'attendancePercent', dir: 1 } : { key: 'probability', dir: -1 },
  page: 0,
};

(async function start() {
  const me = await Shell.init('students');
  if (me.role === 'STUDENT') {
    location.replace(me.studentId ? `/student-detail.html?id=${me.studentId}` : '/student-detail.html');
    return;
  }

  view.all = await API.allStudents();
  fillSelect('f-semester', [...new Set(view.all.map((s) => s.semester))].sort((a, b) => a - b), (v) => `Semester ${v}`);
  fillSelect('f-branch', [...new Set(view.all.map((s) => s.branch))].sort(), (v) => v);
  wireControls();
  render();
})();

function fillSelect(id, values, label) {
  const select = document.getElementById(id);
  select.insertAdjacentHTML('beforeend', values.map((v) => `<option value="${UI.esc(v)}">${UI.esc(label(v))}</option>`).join(''));
}

function wireControls() {
  const search = document.getElementById('search');
  const semester = document.getElementById('f-semester');
  const branch = document.getElementById('f-branch');
  search.value = view.q;
  semester.value = view.semester;
  branch.value = view.branch;

  search.addEventListener('input', () => { view.q = search.value; view.page = 0; render(); });
  semester.addEventListener('change', () => { view.semester = semester.value; view.page = 0; render(); });
  branch.addEventListener('change', () => { view.branch = branch.value; view.page = 0; render(); });

  document.getElementById('risk-chips').addEventListener('click', (e) => {
    const chip = e.target.closest('.chip');
    if (!chip) return;
    view.risk = chip.dataset.risk === view.risk ? '' : chip.dataset.risk;
    view.page = 0;
    render();
  });

  document.querySelectorAll('th[data-sort] button').forEach((btn) => btn.addEventListener('click', () => {
    const key = btn.parentElement.dataset.sort;
    // Numbers people care about most when they're high start descending.
    const descFirst = ['probability', 'backlogs'].includes(key);
    view.sort = view.sort.key === key ? { key, dir: -view.sort.dir } : { key, dir: descFirst ? -1 : 1 };
    render();
  }));

  const rows = document.getElementById('rows');
  const open = (tr) => tr && tr.dataset.id && (location.href = `/student-detail.html?id=${tr.dataset.id}`);
  rows.addEventListener('click', (e) => open(e.target.closest('tr')));
  rows.addEventListener('keydown', (e) => { if (e.key === 'Enter') open(e.target.closest('tr')); });

  document.getElementById('prev').addEventListener('click', () => { view.page--; render(); });
  document.getElementById('next').addEventListener('click', () => { view.page++; render(); });
  document.getElementById('export').addEventListener('click', exportCsv);

  // "/" jumps to search from anywhere, Esc clears it.
  document.addEventListener('keydown', (e) => {
    if (e.key === '/' && document.activeElement !== search && !e.target.closest('input, select, textarea')) {
      e.preventDefault();
      search.focus();
    } else if (e.key === 'Escape' && document.activeElement === search && search.value) {
      search.value = '';
      view.q = '';
      render();
    }
  });
}

// Everything except the risk chip - the chip counts are computed from this.
function baseFiltered() {
  const q = view.q.trim().toLowerCase();
  return view.all.filter((s) =>
    (!view.semester || String(s.semester) === view.semester)
    && (!view.branch || s.branch === view.branch)
    && (!q || s.name.toLowerCase().includes(q) || s.rollNo.toLowerCase().includes(q)));
}

function filtered() {
  const list = baseFiltered().filter((s) => !view.risk || (s.riskLevel || 'NONE') === view.risk);
  const { key, dir } = view.sort;
  const value = (s) => {
    const v = s[key];
    if (key === 'probability') return v ?? -1;
    return typeof v === 'string' ? v.toLowerCase() : Number(v ?? -1);
  };
  return list.sort((a, b) => (value(a) > value(b) ? dir : value(a) < value(b) ? -dir : 0));
}

function render() {
  syncUrl();
  renderChips();
  renderSortHeaders();

  const list = filtered();
  const pages = Math.max(1, Math.ceil(list.length / PAGE_SIZE));
  view.page = Math.min(Math.max(view.page, 0), pages - 1);
  const pageRows = list.slice(view.page * PAGE_SIZE, (view.page + 1) * PAGE_SIZE);

  const rows = document.getElementById('rows');
  rows.innerHTML = pageRows.length ? pageRows.map(rowHtml).join('') : `
    <tr><td colspan="8"><div class="empty"><strong>No students match</strong>Try clearing a filter or the search.</div></td></tr>`;

  const from = list.length ? view.page * PAGE_SIZE + 1 : 0;
  document.getElementById('page-info').textContent = `Showing ${from}–${view.page * PAGE_SIZE + pageRows.length} of ${list.length}`;
  document.getElementById('prev').disabled = view.page === 0;
  document.getElementById('next').disabled = view.page >= pages - 1;

  const high = view.all.filter((s) => s.riskLevel === 'HIGH').length;
  document.getElementById('summary').textContent = `${view.all.length} students · ${high} currently high risk`;
}

function rowHtml(s) {
  const att = s.attendancePercent;
  return `<tr class="clickable" tabindex="0" data-id="${s.id}">
    <td class="num" style="text-align:left">${UI.esc(s.rollNo)}</td>
    <td class="cell-name"><strong>${UI.esc(s.name)}</strong><span>Sem ${s.semester}<span class="opt-inline"> · ${UI.esc(s.branch)}</span></span></td>
    <td class="opt">${UI.esc(s.branch)}</td>
    <td class="num">
      <div class="minibar">
        <span>${UI.pct(att, 0)}</span>
        <span class="track" aria-hidden="true"><span class="fill ${att < 75 ? 'warn' : ''}" style="display:block;width:${Math.min(100, att)}%"></span><span class="tick" style="left:75%"></span></span>
      </div>
    </td>
    <td class="num">${UI.num(s.avgInternal)}<span class="muted small"> /20</span></td>
    <td class="num opt">${UI.num(s.prevCgpa, 2)}</td>
    <td class="num">${s.backlogs}</td>
    <td>${UI.riskBadge(s.riskLevel, s.probability)}</td>
  </tr>`;
}

function renderChips() {
  const base = baseFiltered();
  const count = (level) => base.filter((s) => (s.riskLevel || 'NONE') === level).length;
  const chip = (level, label, glyph) => `
    <button class="chip" type="button" data-risk="${level}" aria-pressed="${view.risk === level}">
      ${glyph ? `<span class="glyph ${level.toLowerCase()}" aria-hidden="true">${glyph}</span>` : ''}${label}
      <span class="count">${level ? count(level) : base.length}</span>
    </button>`;
  document.getElementById('risk-chips').innerHTML = chip('', 'All', '')
    + RISK_ORDER.map((l) => chip(l, UI.risk(l).label, UI.risk(l).glyph)).join('');
  // "All" is pressed when no risk filter is set.
  document.querySelector('#risk-chips [data-risk=""]').setAttribute('aria-pressed', String(!view.risk));
}

function renderSortHeaders() {
  document.querySelectorAll('th[data-sort]').forEach((th) => {
    const active = th.dataset.sort === view.sort.key;
    th.setAttribute('aria-sort', active ? (view.sort.dir > 0 ? 'ascending' : 'descending') : 'none');
    th.querySelector('.arrow').textContent = active ? (view.sort.dir > 0 ? '↑' : '↓') : '↕';
  });
}

function syncUrl() {
  const params = new URLSearchParams();
  if (view.q) params.set('q', view.q);
  if (view.semester) params.set('semester', view.semester);
  if (view.branch) params.set('branch', view.branch);
  if (view.risk) params.set('risk', view.risk);
  const qs = params.toString();
  history.replaceState(null, '', qs ? `?${qs}` : location.pathname);
}

function exportCsv() {
  const header = ['roll_no', 'name', 'branch', 'semester', 'attendance_percent', 'avg_internal', 'prev_cgpa', 'backlogs', 'risk_level', 'probability'];
  const rows = filtered().map((s) => [s.rollNo, s.name, s.branch, s.semester, s.attendancePercent, s.avgInternal,
    s.prevCgpa, s.backlogs, s.riskLevel || '', s.probability ?? '']);
  UI.downloadCsv(`students${view.risk ? `-${view.risk.toLowerCase()}` : ''}.csv`, [header, ...rows]);
  UI.toast(`Exported ${rows.length} students`, 'success');
}
