// Shared by every page after login: the fetch wrapper, the app shell
// (sidebar, user card, theme switch), and small helpers for formatting,
// risk badges and chart colours.

const API = (() => {
  async function request(url, options = {}) {
    const isForm = options.body instanceof FormData;
    const res = await fetch(url, {
      credentials: 'same-origin',
      ...options,
      headers: isForm ? {} : { 'Content-Type': 'application/json', Accept: 'application/json' },
    });

    if (res.status === 401) {
      location.href = '/login.html';
      return new Promise(() => {}); // the page is going away; don't let callers continue
    }

    const text = await res.text();
    const body = text ? safeJson(text) : null;
    if (!res.ok) {
      const message = (body && body.error) || `Request failed (${res.status})`;
      UI.toast(message, 'error');
      const err = new Error(message);
      err.status = res.status;
      err.body = body;
      throw err;
    }
    return body;
  }

  function safeJson(text) {
    try { return JSON.parse(text); } catch { return null; }
  }

  const get = (url) => request(url);
  const post = (url, data) => request(url, { method: 'POST', body: data instanceof FormData ? data : JSON.stringify(data ?? {}) });

  // The student list is paged; most pages want everyone, so follow the pages.
  async function allStudents() {
    const all = [];
    for (let page = 0; ; page++) {
      const res = await get(`/api/students?size=200&page=${page}`);
      all.push(...res.content);
      if (page + 1 >= res.totalPages) return all;
    }
  }

  return { get, post, allStudents };
})();


const UI = (() => {
  // Anything that came from a CSV (names, roll numbers) goes through this
  // before it touches innerHTML.
  const esc = (value) => String(value ?? '').replace(/[&<>"']/g, (c) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;',
  })[c]);

  const RISK = {
    HIGH: { label: 'High', glyph: '▲', css: 'high' },
    MEDIUM: { label: 'Medium', glyph: '◆', css: 'medium' },
    LOW: { label: 'Low', glyph: '●', css: 'low' },
    NONE: { label: 'Not predicted', glyph: '○', css: 'none' },
  };
  const risk = (level) => RISK[level] || RISK.NONE;

  function riskBadge(level, probability, size = '') {
    const r = risk(level);
    const prob = probability != null ? ` <span class="prob">${probText(Number(probability))}</span>` : '';
    return `<span class="risk ${r.css} ${size}"><span class="glyph" aria-hidden="true">${r.glyph}</span>${r.label}${prob}</span>`;
  }

  // Human names for the model's features (and the fallback rules' "internal_avg").
  const FACTORS = {
    attendance_percent: 'Attendance',
    internal1_avg: 'Internal 1',
    internal2_avg: 'Internal 2',
    internal3_avg: 'Internal 3',
    internal_avg: 'Internal marks',
    assignment_avg: 'Assignments',
    lab_avg: 'Lab work',
    prev_cgpa: 'Previous CGPA',
    backlogs: 'Backlogs',
    study_hours_per_week: 'Study hours',
  };
  const factorName = (f) => FACTORS[f] || f;

  // 0.997 would round to "100%", which claims a certainty no model has.
  const probText = (p) => (p == null ? '—' : p >= 0.995 ? '>99%' : p < 0.005 ? '<1%' : `${Math.round(p * 100)}%`);

  const pct = (v, digits = 1) => (v == null || Number.isNaN(v) ? '—' : `${Number(v).toFixed(digits)}%`);
  const num = (v, digits = 1) => (v == null || Number.isNaN(Number(v)) ? '—' : Number(v).toFixed(digits));

  function timeAgo(iso) {
    if (!iso) return 'never';
    const seconds = (Date.now() - new Date(iso).getTime()) / 1000;
    if (seconds < 60) return 'just now';
    const units = [[86400 * 30, 'month'], [86400, 'day'], [3600, 'hour'], [60, 'minute']];
    for (const [size, name] of units) {
      if (seconds >= size) {
        const n = Math.floor(seconds / size);
        return `${n} ${name}${n > 1 ? 's' : ''} ago`;
      }
    }
    return 'just now';
  }

  const initials = (name) => String(name || '?').replace(/^(prof|dr|mr|ms|mrs)\.?\s+/i, '')
    .split(/\s+/).filter(Boolean).slice(0, 2).map((w) => w[0].toUpperCase()).join('');

  const reducedMotion = () => matchMedia('(prefers-reduced-motion: reduce)').matches;

  // Numbers roll up to their value - small thing, makes the dashboard feel alive.
  function countUp(el, to, { decimals = 0, suffix = '' } = {}) {
    const target = Number(to) || 0;
    if (reducedMotion()) {
      el.textContent = target.toFixed(decimals) + suffix;
      return;
    }
    const start = performance.now();
    const duration = 700;
    const from = Number(el.dataset.value || 0);
    el.dataset.value = target;
    const step = (now) => {
      const t = Math.min(1, (now - start) / duration);
      const eased = 1 - Math.pow(1 - t, 3);
      el.textContent = (from + (target - from) * eased).toFixed(decimals) + suffix;
      if (t < 1) requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
  }

  function toast(message, type = 'info') {
    let box = document.getElementById('toasts');
    if (!box) {
      box = document.createElement('div');
      box.id = 'toasts';
      box.setAttribute('role', 'status');
      box.setAttribute('aria-live', 'polite');
      document.body.appendChild(box);
    }
    const t = document.createElement('div');
    t.className = `toast ${type}`;
    const icon = document.createElement('span');
    icon.className = 'ico';
    icon.textContent = type === 'error' ? '!' : type === 'success' ? '✓' : 'i';
    const text = document.createElement('span');
    text.textContent = message;
    t.append(icon, text);
    box.appendChild(t);
    setTimeout(() => t.remove(), type === 'error' ? 6000 : 4000);
  }

  // A single floating tooltip shared by everything that needs one.
  let tipEl;
  function showTip(html, x, y) {
    if (!tipEl) {
      tipEl = document.createElement('div');
      tipEl.className = 'float-tip';
      document.body.appendChild(tipEl);
    }
    tipEl.innerHTML = html;
    const pad = 14;
    const w = tipEl.offsetWidth;
    const h = tipEl.offsetHeight;
    const left = Math.min(x + pad, innerWidth - w - 8);
    const top = y + pad + h > innerHeight ? y - h - pad : y + pad;
    tipEl.style.left = `${Math.max(8, left)}px`;
    tipEl.style.top = `${Math.max(8, top)}px`;
    tipEl.classList.add('show');
  }
  const hideTip = () => tipEl && tipEl.classList.remove('show');

  function downloadCsv(filename, rows) {
    const csv = rows.map((r) => r.map((cell) => {
      const s = String(cell ?? '');
      return /[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
    }).join(',')).join('\n');
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv' }));
    const a = Object.assign(document.createElement('a'), { href: url, download: filename });
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  }

  const query = (name) => new URLSearchParams(location.search).get(name);

  return { esc, risk, riskBadge, factorName, probText, pct, num, timeAgo, initials, countUp, toast, showTip, hideTip, downloadCsv, query, reducedMotion };
})();


// Light / dark. The choice is remembered per browser; without one we follow the OS.
const Theme = (() => {
  const listeners = [];
  const current = () => document.documentElement.dataset.theme
    || (matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light');

  function set(theme) {
    document.documentElement.dataset.theme = theme;
    try { localStorage.setItem('sps-theme', theme); } catch { /* private mode - fine */ }
    listeners.forEach((fn) => fn(theme));
  }

  matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => {
    if (!document.documentElement.dataset.theme) listeners.forEach((fn) => fn(current()));
  });

  return { current, toggle: () => set(current() === 'dark' ? 'light' : 'dark'), onChange: (fn) => listeners.push(fn) };
})();


// Chart.js defaults pulled from the CSS tokens, so charts match the theme.
const Charts = (() => {
  const css = (name) => getComputedStyle(document.documentElement).getPropertyValue(name).trim();

  function colors() {
    return {
      ink: css('--ink'), ink2: css('--ink-2'), muted: css('--muted'),
      surface: css('--surface'), grid: css('--grid'), axis: css('--axis'),
      high: css('--risk-high'), medium: css('--risk-medium'), low: css('--risk-low'), none: css('--risk-none'),
      series: [css('--series-1'), css('--series-2'), css('--series-3')],
    };
  }

  function applyDefaults() {
    if (!window.Chart) return;
    const c = colors();
    Chart.defaults.font.family = getComputedStyle(document.body).fontFamily;
    Chart.defaults.font.size = 12;
    Chart.defaults.color = c.muted;
    Chart.defaults.borderColor = c.grid;
    Chart.defaults.animation.duration = UI.reducedMotion() ? 0 : 700;
    Chart.defaults.plugins.legend.display = false; // we draw our own legends in HTML
    Object.assign(Chart.defaults.plugins.tooltip, {
      backgroundColor: c.ink, titleColor: c.surface, bodyColor: c.surface,
      padding: 10, cornerRadius: 10, boxPadding: 4, usePointStyle: true,
      titleFont: { weight: '700' }, bodyFont: { weight: '600' },
    });
  }

  const riskColor = (level) => {
    const c = colors();
    return { HIGH: c.high, MEDIUM: c.medium, LOW: c.low }[level] || c.none;
  };

  // A chart card can flip between the chart and a plain table of the same
  // numbers - the accessible twin of every chart, and handy for copying.
  function tableToggle(card, renderTable) {
    const seg = card.querySelector('.seg');
    if (!seg) return;
    const chartPart = card.querySelector('[data-view="chart"]');
    const tablePart = card.querySelector('[data-view="table"]');
    seg.addEventListener('click', (e) => {
      const btn = e.target.closest('button');
      if (!btn) return;
      seg.querySelectorAll('button').forEach((b) => b.setAttribute('aria-pressed', String(b === btn)));
      const showTable = btn.dataset.show === 'table';
      chartPart.hidden = showTable;
      tablePart.hidden = !showTable;
      if (showTable) tablePart.innerHTML = renderTable();
    });
  }

  return { colors, applyDefaults, riskColor, tableToggle };
})();


// Sidebar, user card, ML status pill, theme switch and logout.
const Shell = (() => {
  const icons = {
    dashboard: '<path d="M3 13h8V3H3v10zm0 8h8v-6H3v6zm10 0h8V11h-8v10zm0-18v6h8V3h-8z"/>',
    students: '<path d="M16 11c1.66 0 2.99-1.34 2.99-3S17.66 5 16 5s-3 1.34-3 3 1.34 3 3 3zm-8 0c1.66 0 2.99-1.34 2.99-3S9.66 5 8 5 5 6.34 5 8s1.34 3 3 3zm0 2c-2.33 0-7 1.17-7 3.5V19h14v-2.5C15 14.17 10.33 13 8 13zm8 0c-.29 0-.62.02-.97.05 1.16.84 1.97 1.97 1.97 3.45V19h6v-2.5c0-2.33-4.67-3.5-7-3.5z"/>',
    upload: '<path d="M19 15v4H5v-4H3v4a2 2 0 002 2h14a2 2 0 002-2v-4h-2zM11 5.83V16h2V5.83l3.59 3.58L18 8l-6-6-6 6 1.41 1.41L11 5.83z"/>',
    report: '<path d="M14 2H6a2 2 0 00-2 2v16a2 2 0 002 2h12a2 2 0 002-2V8l-6-6zm2 16H8v-2h8v2zm0-4H8v-2h8v2zm-3-5V3.5L18.5 9H13z"/>',
    moon: '<path d="M21 12.8A9 9 0 1111.2 3a7 7 0 009.8 9.8z"/>',
    sun: '<path d="M12 7a5 5 0 100 10 5 5 0 000-10zm0-5l1.5 3h-3L12 2zm0 20l-1.5-3h3L12 22zM2 12l3-1.5v3L2 12zm20 0l-3 1.5v-3L22 12zM4.9 4.9l3.2 1.1-2.1 2.1-1.1-3.2zm14.2 14.2l-3.2-1.1 2.1-2.1 1.1 3.2zM4.9 19.1l1.1-3.2 2.1 2.1-3.2 1.1zM19.1 4.9L18 8.1 15.9 6l3.2-1.1z"/>',
    logout: '<path d="M10 17l1.4-1.4L8.8 13H20v-2H8.8l2.6-2.6L10 7l-5 5 5 5zM4 5h8V3H4a2 2 0 00-2 2v14a2 2 0 002 2h8v-2H4V5z"/>',
  };
  const svg = (name) => `<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">${icons[name]}</svg>`;

  function csrfToken() {
    const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
    return match ? decodeURIComponent(match[1]) : '';
  }

  // Logout must be a POST with the CSRF token - a GET link would let any
  // other site log people out.
  function logout() {
    const form = Object.assign(document.createElement('form'), { method: 'POST', action: '/logout' });
    const input = Object.assign(document.createElement('input'), { type: 'hidden', name: '_csrf', value: csrfToken() });
    form.appendChild(input);
    document.body.appendChild(form);
    form.submit();
  }

  function renderSidebar(page) {
    const el = document.getElementById('sidebar');
    el.innerHTML = `
      <a class="brand" href="/dashboard.html" aria-label="Student Performance Analytics home">
        <span class="brand-mark" aria-hidden="true">${'<i></i>'.repeat(9)}</span>
        <span class="brand-name">Student Performance<small>EARLY WARNING</small></span>
      </a>
      <nav class="nav" aria-label="Main">
        <a href="/dashboard.html" data-page="dashboard" data-staff>${svg('dashboard')}<span>Dashboard</span></a>
        <a href="/students.html" data-page="students" data-staff>${svg('students')}<span>Students</span></a>
        <a href="/upload.html" data-page="upload" data-staff>${svg('upload')}<span>Upload data</span></a>
        <a href="/student-detail.html" data-page="my-report" data-student hidden>${svg('report')}<span>My report</span></a>
      </nav>
      <div class="sidebar-foot">
        <button class="btn btn-quiet theme-toggle" id="theme-toggle" type="button"></button>
        <div class="user-card">
          <span class="avatar" id="user-avatar" aria-hidden="true">··</span>
          <span class="who"><strong id="user-name">&nbsp;</strong><span id="user-role">&nbsp;</span></span>
          <button class="btn btn-quiet btn-icon" id="logout" type="button" aria-label="Sign out" title="Sign out">${svg('logout')}</button>
        </div>
      </div>`;
    const current = el.querySelector(`[data-page="${page}"]`);
    if (current) current.setAttribute('aria-current', 'page');

    const themeBtn = el.querySelector('#theme-toggle');
    const paintThemeBtn = () => {
      const dark = Theme.current() === 'dark';
      themeBtn.innerHTML = `${svg(dark ? 'sun' : 'moon')}<span>${dark ? 'Light theme' : 'Dark theme'}</span>`;
      themeBtn.setAttribute('aria-label', dark ? 'Switch to light theme' : 'Switch to dark theme');
    };
    paintThemeBtn();
    themeBtn.addEventListener('click', Theme.toggle);
    Theme.onChange(paintThemeBtn);
    el.querySelector('#logout').addEventListener('click', logout);
  }

  async function mlStatus(target) {
    if (!target) return;
    const paint = (state) => {
      const text = { up: 'ML model online', down: 'Fallback mode', checking: 'Checking model…' }[state];
      target.className = `pill ${state}`;
      target.innerHTML = `<span class="dot" aria-hidden="true"></span>${text}`;
      target.title = state === 'down'
        ? 'The ML service is unreachable. Predictions use simple rules until it is back.'
        : 'Predictions come from the trained model.';
    };
    paint('checking');
    try {
      const h = await API.get('/api/analytics/ml-health');
      paint(h.status === 'UP' ? 'up' : 'down');
    } catch {
      paint('down');
    }
  }

  /** Call first on every signed-in page. Resolves with the current user. */
  async function init(page) {
    renderSidebar(page);
    Charts.applyDefaults();
    Theme.onChange(Charts.applyDefaults);

    const me = await API.post('/api/auth/me');
    document.getElementById('user-name').textContent = me.fullName;
    document.getElementById('user-role').textContent = me.role;
    document.getElementById('user-avatar').textContent = UI.initials(me.fullName);

    const isStudent = me.role === 'STUDENT';
    document.querySelectorAll('[data-staff]').forEach((n) => { n.hidden = isStudent; });
    document.querySelectorAll('[data-student]').forEach((n) => { n.hidden = !isStudent; });
    if (isStudent && me.studentId) {
      const link = document.querySelector('[data-page="my-report"]');
      link.href = `/student-detail.html?id=${me.studentId}`;
      if (page === 'student-detail') link.setAttribute('aria-current', 'page');
    }
    return me;
  }

  return { init, mlStatus };
})();
