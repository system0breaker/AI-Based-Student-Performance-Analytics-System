// Dashboard: headline numbers, the cohort map, the "needs attention" list
// and three charts. Faculty and admins only - students go to their own report.

const state = { stats: null, students: [], charts: {} };
const LEVELS = ['HIGH', 'MEDIUM', 'LOW', 'NONE'];
const POINT_STYLE = { HIGH: 'triangle', MEDIUM: 'rectRot', LOW: 'circle', NONE: 'circle' };

(async function start() {
  const me = await Shell.init('dashboard');
  if (me.role === 'STUDENT') {
    location.replace(me.studentId ? `/student-detail.html?id=${me.studentId}` : '/student-detail.html');
    return;
  }

  const hour = new Date().getHours();
  const part = hour < 12 ? 'Good morning' : hour < 17 ? 'Good afternoon' : 'Good evening';
  document.getElementById('greeting').textContent = `${part}, ${me.fullName}`;

  Shell.mlStatus(document.getElementById('ml-status'));
  document.getElementById('run-btn').addEventListener('click', runPredictions);
  Charts.tableToggle(document.getElementById('card-risk'), riskTable);
  Charts.tableToggle(document.getElementById('card-subjects'), subjectTable);
  Theme.onChange(() => setTimeout(renderCharts, 0)); // after the CSS tokens switch

  await load();
})();

async function load() {
  const main = document.getElementById('main');
  main.classList.add('is-refreshing'); // keep the old numbers on screen while reloading
  try {
    const [stats, students] = await Promise.all([API.get('/api/analytics/dashboard'), API.allStudents()]);
    state.stats = stats;
    state.students = students;
    renderStats();
    renderCohort();
    renderAttention();
    renderCharts();
  } finally {
    main.classList.remove('is-refreshing');
  }
}

function levelOf(s) {
  return s.riskLevel || 'NONE';
}

// ---------- headline numbers ----------

function renderStats() {
  const d = state.stats;
  const total = d.totalStudents || 0;
  const share = (n) => (total ? Math.round((n / total) * 100) : 0);

  UI.countUp(document.getElementById('stat-high'), d.highRiskCount);
  UI.countUp(document.getElementById('stat-medium'), d.mediumRiskCount);
  UI.countUp(document.getElementById('stat-attendance'), d.belowAttendanceThresholdCount);
  UI.countUp(document.getElementById('stat-total'), total);

  document.getElementById('stat-high-note').textContent = `${share(d.highRiskCount)}% of the cohort`;
  document.getElementById('stat-medium-note').textContent = `${share(d.mediumRiskCount)}% of the cohort`;
  document.getElementById('stat-attendance-note').textContent = `${share(d.belowAttendanceThresholdCount)}% of the cohort`;
  document.getElementById('stat-cgpa').textContent = `Average previous CGPA ${UI.num(d.institutionAvgCgpa, 2)}`;

  requestAnimationFrame(() => {
    document.getElementById('bar-high').style.width = `${share(d.highRiskCount)}%`;
    document.getElementById('bar-medium').style.width = `${share(d.mediumRiskCount)}%`;
    document.getElementById('bar-attendance').style.width = `${share(d.belowAttendanceThresholdCount)}%`;
  });

  const lastRun = document.getElementById('last-run');
  if (d.lastPredictionAt) {
    lastRun.textContent = `${total} students · predictions last run ${UI.timeAgo(d.lastPredictionAt)}`;
  } else {
    lastRun.textContent = `${total} students · no predictions yet - press "Run predictions" to score everyone`;
  }
}

// ---------- cohort map ----------

function renderCohort() {
  const box = document.getElementById('cohort');
  const byLevel = Object.fromEntries(LEVELS.map((l) => [l, []]));
  state.students.forEach((s) => byLevel[levelOf(s)].push(s));
  Object.values(byLevel).forEach((list) => list.sort((a, b) => (b.probability ?? -1) - (a.probability ?? -1)));

  let delay = 0;
  box.innerHTML = LEVELS.filter((l) => byLevel[l].length).map((level) => {
    const r = UI.risk(level);
    const tiles = byLevel[level].map((s) => {
      delay += 6;
      const label = `${s.name}, ${r.label}${s.probability != null ? ` ${UI.probText(s.probability)}` : ''}`;
      return `<a class="tile ${r.css}" href="/student-detail.html?id=${s.id}" data-id="${s.id}"
                 aria-label="${UI.esc(label)}" style="animation-delay:${Math.min(delay, 900)}ms"></a>`;
    }).join('');
    return `<div class="cohort-group">
              <h3><span class="risk ${r.css}"><span class="glyph" aria-hidden="true">${r.glyph}</span>${r.label}</span>
                  <span class="count">${byLevel[level].length}</span></h3>
              <div class="cohort-tiles">${tiles}</div>
            </div>`;
  }).join('') || '<div class="empty"><strong>No students yet</strong>Upload a students CSV to get started.</div>';

  const byId = new Map(state.students.map((s) => [String(s.id), s]));
  const tipFor = (s) => `<strong>${UI.esc(s.name)}</strong>${UI.esc(s.rollNo)} · ${UI.esc(s.branch)}<br>
      ${UI.risk(levelOf(s)).label} risk${s.probability != null ? ` · ${UI.probText(s.probability)}` : ''}<br>
      Attendance ${UI.pct(s.attendancePercent)} · Internals ${UI.num(s.avgInternal)}/20`;

  box.onpointermove = (e) => {
    const tile = e.target.closest('.tile');
    if (!tile) return UI.hideTip();
    UI.showTip(tipFor(byId.get(tile.dataset.id)), e.clientX, e.clientY);
  };
  box.onpointerleave = UI.hideTip;
  box.onfocusin = (e) => {
    const tile = e.target.closest('.tile');
    if (!tile) return;
    const r = tile.getBoundingClientRect();
    UI.showTip(tipFor(byId.get(tile.dataset.id)), r.right, r.bottom);
  };
  box.onfocusout = UI.hideTip;
}

// ---------- needs attention ----------

function renderAttention() {
  const list = document.getElementById('attention');
  const flagged = state.students
    .filter((s) => s.riskLevel === 'HIGH' || s.riskLevel === 'MEDIUM')
    .sort((a, b) => b.probability - a.probability)
    .slice(0, 6);

  if (!flagged.length) {
    list.innerHTML = `<li class="empty"><strong>Nobody flagged</strong>${state.stats.lastPredictionAt ? 'Every student is currently low risk.' : 'Run predictions to see who needs help.'}</li>`;
    return;
  }

  list.innerHTML = flagged.map((s) => {
    const reasons = (s.topFactors || []).filter((f) => f.contribution > 0).map((f) => UI.factorName(f.feature));
    const why = reasons.length ? `Mainly: ${reasons.join(', ')}` : 'Several small factors';
    return `<li><a href="/student-detail.html?id=${s.id}">
              <span class="avatar" aria-hidden="true">${UI.esc(UI.initials(s.name))}</span>
              <span style="min-width:0"><span class="name">${UI.esc(s.name)}</span><div class="why">${UI.esc(why)}</div></span>
              ${UI.riskBadge(s.riskLevel, s.probability)}
            </a></li>`;
  }).join('');
}

// ---------- charts ----------

function renderCharts() {
  if (!state.stats || !window.Chart) return;
  Object.values(state.charts).forEach((c) => c.destroy());
  state.charts = {
    risk: riskChart(),
    subjects: subjectChart(),
    scatter: scatterChart(),
  };
}

function riskCounts() {
  const d = state.stats;
  return { HIGH: d.highRiskCount, MEDIUM: d.mediumRiskCount, LOW: d.lowRiskCount, NONE: d.notPredictedCount };
}

function riskChart() {
  const c = Charts.colors();
  const counts = riskCounts();
  const levels = LEVELS.filter((l) => counts[l] > 0);
  const predicted = state.stats.totalStudents - state.stats.notPredictedCount;

  // Writes the number of scored students in the hole of the doughnut.
  const centre = {
    id: 'centre',
    afterDraw(chart) {
      const { ctx, chartArea: a } = chart;
      const x = (a.left + a.right) / 2;
      const y = (a.top + a.bottom) / 2;
      ctx.save();
      ctx.textAlign = 'center';
      ctx.fillStyle = c.ink;
      ctx.font = `800 30px ${Chart.defaults.font.family}`;
      ctx.fillText(String(predicted), x, y + 4);
      ctx.fillStyle = c.muted;
      ctx.font = `700 11px ${Chart.defaults.font.family}`;
      ctx.fillText('STUDENTS SCORED', x, y + 22);
      ctx.restore();
    },
  };

  const chart = new Chart(document.getElementById('chart-risk'), {
    type: 'doughnut',
    data: {
      labels: levels.map((l) => UI.risk(l).label),
      datasets: [{
        data: levels.map((l) => counts[l]),
        backgroundColor: levels.map(Charts.riskColor),
        borderColor: c.surface,
        borderWidth: 2,
        hoverOffset: 6,
      }],
    },
    options: {
      maintainAspectRatio: false,
      cutout: '70%',
      plugins: {
        tooltip: {
          callbacks: {
            label: (item) => ` ${item.raw} students (${Math.round((item.raw / state.stats.totalStudents) * 100)}%)`,
          },
        },
      },
      onHover: (e, items) => { e.native.target.style.cursor = items.length ? 'pointer' : 'default'; },
      onClick: (e, items) => {
        if (items.length) location.href = studentsLink(levels[items[0].index]);
      },
    },
    plugins: [centre],
  });

  document.getElementById('legend-risk').innerHTML = levels.map((l) => {
    const r = UI.risk(l);
    return `<a class="item" href="${studentsLink(l)}" style="color: var(--ink-2)">
              <span class="glyph" aria-hidden="true" style="color:${Charts.riskColor(l)}">${r.glyph}</span>
              ${r.label} <strong>${counts[l]}</strong></a>`;
  }).join('');
  return chart;
}

function studentsLink(level) {
  return level === 'NONE' ? '/students.html?risk=NONE' : `/students.html?risk=${level}`;
}

function riskTable() {
  const counts = riskCounts();
  const total = state.stats.totalStudents || 1;
  return `<table><thead><tr><th>Risk</th><th class="num">Students</th><th class="num">Share</th></tr></thead><tbody>
    ${LEVELS.map((l) => `<tr><td>${UI.riskBadge(l === 'NONE' ? null : l)}</td><td class="num">${counts[l]}</td>
      <td class="num">${Math.round((counts[l] / total) * 100)}%</td></tr>`).join('')}
  </tbody></table>`;
}

function subjectChart() {
  const c = Charts.colors();
  const subjects = state.stats.subjectAvgMarksList || [];
  // 0 means that internal hasn't been held in this subject yet - draw nothing, don't draw a zero.
  const series = [
    { label: 'Internal 1', key: 'avgInternal1' },
    { label: 'Internal 2', key: 'avgInternal2' },
    { label: 'Internal 3', key: 'avgInternal3' },
  ];

  const chart = new Chart(document.getElementById('chart-subjects'), {
    type: 'bar',
    data: {
      labels: subjects.map((s) => s.subjectCode),
      datasets: series.map((s, i) => ({
        label: s.label,
        data: subjects.map((sub) => (sub[s.key] > 0 ? sub[s.key] : null)),
        backgroundColor: c.series[i],
        borderRadius: { topLeft: 4, topRight: 4 },
        borderSkipped: 'start',
        maxBarThickness: 18,
        categoryPercentage: 0.72,
        barPercentage: 0.88,
      })),
    },
    options: {
      maintainAspectRatio: false,
      interaction: { mode: 'index', intersect: false },
      scales: {
        y: { min: 0, max: 20, ticks: { stepSize: 5 }, grid: { color: c.grid }, border: { display: false } },
        x: { grid: { display: false }, border: { color: c.axis } },
      },
      plugins: {
        tooltip: {
          callbacks: {
            title: (items) => subjects[items[0].dataIndex].subjectName,
            label: (item) => ` ${item.dataset.label}: ${item.raw == null ? 'not held yet' : `${item.raw.toFixed(1)} / 20`}`,
          },
        },
      },
    },
  });

  // Legend doubles as a filter: click a series to hide or show it.
  const legend = document.getElementById('legend-subjects');
  legend.innerHTML = series.map((s, i) => `
    <button type="button" data-i="${i}" aria-pressed="true">
      <span class="swatch" style="background:${c.series[i]}"></span>${s.label}
    </button>`).join('');
  legend.onclick = (e) => {
    const btn = e.target.closest('button');
    if (!btn) return;
    const i = Number(btn.dataset.i);
    const visible = chart.isDatasetVisible(i);
    chart.setDatasetVisibility(i, !visible);
    btn.setAttribute('aria-pressed', String(!visible));
    btn.style.opacity = visible ? 0.4 : 1;
    chart.update();
  };
  return chart;
}

function subjectTable() {
  const fmt = (v) => (v > 0 ? v.toFixed(1) : '<span class="not-held">—</span>');
  return `<table><thead><tr><th>Subject</th><th class="num">Int. 1</th><th class="num">Int. 2</th><th class="num">Int. 3</th><th class="num">Overall</th></tr></thead><tbody>
    ${(state.stats.subjectAvgMarksList || []).map((s) => `<tr>
      <td><strong>${UI.esc(s.subjectCode)}</strong> <span class="muted small">${UI.esc(s.subjectName)}</span></td>
      <td class="num">${fmt(s.avgInternal1)}</td><td class="num">${fmt(s.avgInternal2)}</td>
      <td class="num">${fmt(s.avgInternal3)}</td><td class="num"><strong>${fmt(s.avgInternal)}</strong></td></tr>`).join('')}
  </tbody></table>`;
}

function scatterChart() {
  const c = Charts.colors();
  const byId = new Map(state.students.map((s) => [s.id, s]));
  const points = state.stats.attendanceMarksPairs || [];
  const minX = Math.max(0, Math.floor(Math.min(100, ...points.map((p) => p.attendancePercent)) / 10) * 10 - 5);

  const datasets = LEVELS.map((level) => ({
    label: UI.risk(level).label,
    level,
    data: points.filter((p) => (p.riskLevel || 'NONE') === level)
      .map((p) => ({ x: p.attendancePercent, y: p.avgMarks, id: p.studentId, name: p.studentName })),
    pointStyle: POINT_STYLE[level],
    backgroundColor: Charts.riskColor(level),
    borderColor: c.surface,
    borderWidth: 1.5,
    pointRadius: level === 'HIGH' ? 6 : 5,
    pointHoverRadius: 9,
    pointHitRadius: 10,
  })).filter((d) => d.data.length);

  // Thin reference lines at the 75% attendance rule and 40% marks (8/20),
  // with the "both low" corner lightly tinted.
  const guides = {
    id: 'guides',
    beforeDatasetsDraw(chart) {
      const { ctx, chartArea: a, scales: { x, y } } = chart;
      const gx = x.getPixelForValue(75);
      const gy = y.getPixelForValue(8);
      ctx.save();
      ctx.fillStyle = c.high;
      ctx.globalAlpha = 0.06;
      ctx.fillRect(a.left, gy, gx - a.left, a.bottom - gy);
      ctx.globalAlpha = 1;
      ctx.strokeStyle = c.axis;
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(gx, a.top); ctx.lineTo(gx, a.bottom);
      ctx.moveTo(a.left, gy); ctx.lineTo(a.right, gy);
      ctx.stroke();
      ctx.fillStyle = c.muted;
      ctx.font = `700 11px ${Chart.defaults.font.family}`;
      ctx.fillText('75% attendance', gx + 6, a.top + 12);
      ctx.fillText('40% marks', a.right - 62, gy - 6);
      ctx.restore();
    },
  };

  const chart = new Chart(document.getElementById('chart-scatter'), {
    type: 'scatter',
    data: { datasets },
    options: {
      maintainAspectRatio: false,
      interaction: { mode: 'nearest', intersect: false }, // the closest point wins - no pixel hunting
      scales: {
        x: { min: minX, max: 100, title: { display: true, text: 'Attendance %', color: c.muted }, grid: { color: c.grid }, border: { color: c.axis } },
        y: { min: 0, max: 20, title: { display: true, text: 'Average internal (/20)', color: c.muted }, grid: { color: c.grid }, border: { display: false } },
      },
      plugins: {
        tooltip: {
          callbacks: {
            title: (items) => items[0].raw.name,
            label: (item) => {
              const s = byId.get(item.raw.id);
              const prob = s && s.probability != null ? ` (${UI.probText(s.probability)})` : '';
              return [` ${item.dataset.label} risk${prob}`, ` Attendance ${item.raw.x}% · Internals ${item.raw.y}/20`];
            },
          },
        },
      },
      onHover: (e, items) => { e.native.target.style.cursor = items.length ? 'pointer' : 'default'; },
      onClick: (e, items) => {
        if (!items.length) return;
        const p = chart.data.datasets[items[0].datasetIndex].data[items[0].index];
        location.href = `/student-detail.html?id=${p.id}`;
      },
    },
    plugins: [guides],
  });

  document.getElementById('legend-scatter').innerHTML = datasets.map((d) => {
    const r = UI.risk(d.level);
    return `<span class="item"><span class="glyph" aria-hidden="true" style="color:${Charts.riskColor(d.level)}">${r.glyph}</span>
              ${r.label} <strong>${d.data.length}</strong></span>`;
  }).join('') + '<a class="item" href="/students.html" style="margin-left:auto">Open as a table →</a>';
  return chart;
}

// ---------- run predictions ----------

async function runPredictions() {
  const btn = document.getElementById('run-btn');
  const label = btn.querySelector('span');
  const before = state.stats ? { ...riskCounts() } : null;
  btn.disabled = true;
  label.textContent = 'Scoring students…';
  btn.querySelector('svg').outerHTML = '<span class="spinner" aria-hidden="true"></span>';

  try {
    // One run per semester present, each a single batched call on the server.
    const semesters = [...new Set(state.students.map((s) => s.semester))].sort();
    let scored = 0;
    let fromModel = 0;
    for (const semester of semesters) {
      const res = await API.post('/api/predictions/run', { semester });
      scored += res.studentsProcessed;
      fromModel += res.modelPredictions;
    }
    await load();
    showRunBanner(scored, fromModel, before, riskCounts());
    Shell.mlStatus(document.getElementById('ml-status'));
  } catch {
    // the API layer already showed the error
  } finally {
    btn.disabled = false;
    label.textContent = 'Run predictions';
    btn.querySelector('.spinner').outerHTML = '<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M8 5v14l11-7z"/></svg>';
  }
}

function showRunBanner(scored, fromModel, before, after) {
  const fallback = scored - fromModel;
  const how = fallback === 0
    ? 'all with the ML model'
    : fromModel === 0
      ? '<b>using the fallback rules</b> - the ML service is offline'
      : `${fromModel} with the ML model, ${fallback} with the fallback rules`;

  let change = '';
  if (before && before.HIGH + before.MEDIUM + before.LOW > 0) {
    const diff = after.HIGH - before.HIGH;
    change = diff === 0
      ? ' High-risk count unchanged.'
      : ` High risk ${diff > 0 ? 'up' : 'down'} by <b>${Math.abs(diff)}</b> (${before.HIGH} → ${after.HIGH}).`;
  }

  const banner = document.getElementById('run-banner');
  banner.innerHTML = `<div class="banner" role="status">
      <span>✓ Scored <b>${scored}</b> students, ${how}.${change}</span>
      <button class="btn btn-quiet close" type="button" aria-label="Dismiss">✕</button>
    </div>`;
  banner.querySelector('.close').onclick = () => { banner.innerHTML = ''; };
  UI.toast(`Predictions updated for ${scored} students`, 'success');
}
