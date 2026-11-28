// One student's report: profile and risk gauge, why the model flagged them,
// a what-if simulator, the risk trend, and subject-level marks and attendance.
// Students land here for their own record; faculty open it from the list.

const page = { me: null, detail: null, history: [], baseline: null, charts: {} };

// Sliders in the what-if panel. Keys are the model's feature names.
const SLIDERS = [
  { key: 'attendance_percent', label: 'Attendance', max: 100, step: 1, unit: '%' },
  { key: 'internal3_avg', label: 'Internal 3 average', max: 20, step: 0.5, unit: '/20' },
  { key: 'study_hours_per_week', label: 'Study hours per week', max: 40, step: 1, unit: ' h' },
  { key: 'assignment_avg', label: 'Assignment average', max: 10, step: 0.5, unit: '/10' },
];

(async function start() {
  page.me = await Shell.init('student-detail');
  const isStudent = page.me.role === 'STUDENT';
  const id = UI.query('id') || (isStudent ? page.me.studentId : null);

  if (!id) {
    if (!isStudent) return location.replace('/students.html');
    document.getElementById('content').innerHTML = `<article class="card"><div class="empty">
      <strong>Your login isn't linked to a student record yet</strong>Ask your faculty or the admin to link it.</div></article>`;
    return;
  }
  if (isStudent) document.getElementById('eyebrow').textContent = 'My report';

  try {
    const [detail, history, baseline] = await Promise.all([
      API.get(`/api/students/${id}`),
      API.get(`/api/students/${id}/prediction-history`),
      API.post(`/api/students/${id}/what-if`, { changes: {} }).catch(() => null),
    ]);
    Object.assign(page, { id, detail, history, baseline });
  } catch (e) {
    document.getElementById('content').innerHTML = `<article class="card"><div class="empty">
      <strong>${e.status === 404 ? 'No such student' : e.status === 403 ? 'This report is private' : 'Could not load this report'}</strong>
      <a href="${isStudent ? '/student-detail.html' : '/students.html'}">Go back</a></div></article>`;
    return;
  }

  const content = document.getElementById('content');
  content.innerHTML = '';
  content.appendChild(document.getElementById('report').content.cloneNode(true));
  document.title = `${page.detail.student.name} · Student Performance Analytics`;

  renderProfile();
  renderWhy();
  renderTrend();
  renderWhatIf();
  renderMarks();
  renderAttendance();
  Theme.onChange(() => setTimeout(renderTrend, 0));
})();

// ---------- gauge ----------

// Half-circle gauge. The arc is drawn with stroke-dashoffset so it can sweep in.
function gauge(container, probability, level, caption = 'RISK PROBABILITY') {
  const r = 80;
  const len = Math.PI * r;
  const color = Charts.riskColor(level);
  const point = (t) => {
    const a = Math.PI * (1 - t);
    return [100 + r * Math.cos(a), 100 - r * Math.sin(a)];
  };
  // Small gaps in the track at the 35% and 65% thresholds.
  const ticks = [0.35, 0.65].map((t) => {
    const [x1, y1] = point(t).map((v, i) => (i === 0 ? 100 + (v - 100) * 0.86 : 100 - (100 - v) * 0.86));
    const [x2, y2] = point(t).map((v, i) => (i === 0 ? 100 + (v - 100) * 1.14 : 100 - (100 - v) * 1.14));
    return `<line class="g-tick" x1="${x1}" y1="${y1}" x2="${x2}" y2="${y2}"/>`;
  }).join('');
  const has = probability != null;
  const r_ = UI.risk(level);

  container.innerHTML = `
    <svg viewBox="0 0 200 118" role="img" aria-label="${has ? `${r_.label} risk, ${UI.probText(probability)}` : 'No prediction yet'}">
      <path class="g-track" d="M20 100 A80 80 0 0 1 180 100" fill="none" stroke-width="16" stroke-linecap="round"/>
      <path class="g-value" d="M20 100 A80 80 0 0 1 180 100" fill="none" stroke="${color}" stroke-width="16"
            stroke-linecap="round" stroke-dasharray="${len}" stroke-dashoffset="${len}"/>
      ${ticks}
      <text class="g-num" x="100" y="92" text-anchor="middle">${has ? UI.probText(probability) : '—'}</text>
      <text class="g-cap" x="100" y="112" text-anchor="middle">${caption}</text>
    </svg>
    <div class="gauge-meta">${has ? UI.riskBadge(level, null, 'lg') : '<span class="muted">Not predicted yet</span>'}</div>`;

  if (has) {
    const arc = container.querySelector('.g-value');
    requestAnimationFrame(() => requestAnimationFrame(() => {
      arc.style.strokeDashoffset = String(len * (1 - Math.max(0.01, probability)));
    }));
  }
}

// ---------- profile ----------

function renderProfile() {
  const s = page.detail.student;
  const p = page.detail.latestPrediction;
  document.getElementById('p-avatar').textContent = UI.initials(s.name);
  document.getElementById('p-name').textContent = s.name;
  document.getElementById('p-facts').innerHTML = [
    ['Roll no', UI.esc(s.rollNo)],
    ['Branch', UI.esc(s.branch)],
    ['Semester', s.semester],
    ['CGPA', UI.num(s.prevCgpa, 2)],
    ['Backlogs', s.backlogs],
    ['Study', `${s.studyHoursPerWeek} h/week`],
    ['Attendance', UI.pct(s.attendancePercent)],
    ['Avg internal', `${UI.num(s.avgInternal)}/20`],
  ].map(([k, v]) => `<span>${k} <b>${v}</b></span>`).join('');

  const g = document.getElementById('p-gauge');
  gauge(g, p ? Number(p.probability) : null, p ? p.riskLevel : null);
  if (p) {
    const meta = g.querySelector('.gauge-meta');
    const source = p.source === 'MODEL' ? 'ML model' : 'Rule-based (model was offline)';
    meta.insertAdjacentHTML('beforeend', `<span>${source} · ${UI.timeAgo(p.predictedAt)}</span>`);
  }
}

// ---------- why ----------

// The value behind a factor, in words - "59%", "6.5/20", "not held yet".
function describeValue(feature) {
  const f = page.baseline && page.baseline.features;
  if (!f || f[feature] == null) return '';
  const v = f[feature];
  switch (feature) {
    case 'attendance_percent': return `${v.toFixed(0)}%`;
    case 'internal1_avg': case 'internal2_avg': case 'internal3_avg': case 'lab_avg':
      return v === 0 && feature === 'internal3_avg' ? 'not held yet' : `${v.toFixed(1)}/20`;
    case 'assignment_avg': return `${v.toFixed(1)}/10`;
    case 'prev_cgpa': return v.toFixed(2);
    case 'backlogs': return `${v}`;
    case 'study_hours_per_week': return `${v} h/week`;
    default: return '';
  }
}

function renderWhy() {
  const box = document.getElementById('why');
  const p = page.detail.latestPrediction;
  const isStudent = page.me.role === 'STUDENT';

  if (!p) {
    box.innerHTML = `<div class="empty"><strong>No prediction yet</strong>${isStudent
      ? 'Your faculty has not run predictions yet.'
      : 'Run predictions from the dashboard to score this student.'}</div>`;
    return;
  }

  if (p.source === 'FALLBACK') {
    document.getElementById('why-sub').textContent = 'The ML model was offline, so simple rules were used. These rules fired:';
    const cut = p.riskLevel === 'HIGH' ? { att: 75, marks: 40 } : { att: 85, marks: 55 };
    const text = {
      attendance_percent: `<b>Attendance</b> is below ${cut.att}%`,
      internal_avg: `<b>Average internal marks</b> are below ${cut.marks}%`,
      backlogs: p.riskLevel === 'HIGH' ? '<b>Two or more backlogs</b>' : '<b>One backlog</b>',
    };
    box.innerHTML = p.topFactors.length
      ? `<ul class="reasons">${p.topFactors.map((f) => `<li><span class="dir up" aria-hidden="true">↑</span><span>${text[f.feature] || UI.esc(UI.factorName(f.feature))}</span></li>`).join('')}</ul>`
      : '<div class="empty"><strong>No rule fired</strong>Attendance, marks and backlogs are all in a healthy range.</div>';
    return;
  }

  const factors = p.topFactors || [];
  box.innerHTML = `<div class="chart-box short" style="height:170px"><canvas id="chart-why" role="img" aria-label="Contribution of each factor to the risk score"></canvas></div>
    <ul class="reasons" id="reasons"></ul>`;

  const biggest = factors[0];
  document.getElementById('reasons').innerHTML = factors.map((f) => {
    const up = f.contribution > 0;
    const value = describeValue(f.feature);
    const what = `<b>${UI.factorName(f.feature)}</b>${value ? ` (${UI.esc(value)})` : ''}`;
    const lead = f === biggest ? ' - the biggest single factor' : '';
    return `<li><span class="dir ${up ? 'up' : 'down'}" aria-hidden="true">${up ? '↑' : '↓'}</span>
      <span>${what} ${up ? 'pushes the risk <b>up</b>' : 'pulls the risk <b>down</b>'}${lead}.</span></li>`;
  }).join('');

  const c = Charts.colors();
  const reach = Math.ceil(Math.max(...factors.map((f) => Math.abs(f.contribution)), 0.5) * 2) / 2;
  page.charts.why = new Chart(document.getElementById('chart-why'), {
    type: 'bar',
    data: {
      labels: factors.map((f) => `${f.contribution > 0 ? '↑' : '↓'} ${UI.factorName(f.feature)}`),
      datasets: [{
        data: factors.map((f) => f.contribution),
        // Spec: red for factors pushing towards risk, green for those pulling away.
        backgroundColor: factors.map((f) => (f.contribution > 0 ? c.high : c.low)),
        borderRadius: 4,
        borderSkipped: false,
        maxBarThickness: 18,
      }],
    },
    options: {
      indexAxis: 'y',
      maintainAspectRatio: false,
      scales: {
        x: { min: -reach, max: reach, grid: { color: (ctx) => (ctx.tick.value === 0 ? c.axis : c.grid) }, border: { display: false },
             title: { display: true, text: '← lowers risk · raises risk →', color: c.muted } },
        y: { grid: { display: false }, ticks: { color: c.ink2, font: { weight: '700' } }, border: { display: false } },
      },
      plugins: {
        tooltip: { callbacks: { label: (item) => ` ${item.raw > 0 ? '+' : ''}${item.raw.toFixed(2)} on the log-odds scale` } },
      },
    },
  });
}

// ---------- trend ----------

function renderTrend() {
  const canvas = document.getElementById('chart-trend');
  if (!canvas || !window.Chart) return;
  if (page.charts.trend) page.charts.trend.destroy();
  const c = Charts.colors();
  const h = page.history;

  if (h.length < 2) {
    document.getElementById('trend-sub').textContent = h.length
      ? 'Only one prediction so far - the trend appears after the next run.'
      : 'No predictions yet.';
  }

  // Background bands for the three risk zones.
  const bands = {
    id: 'bands',
    beforeDatasetsDraw(chart) {
      const { ctx, chartArea: a, scales: { y } } = chart;
      ctx.save();
      [[0, 35, c.low], [35, 65, c.medium], [65, 100, c.high]].forEach(([from, to, color]) => {
        ctx.fillStyle = color;
        ctx.globalAlpha = 0.07;
        ctx.fillRect(a.left, y.getPixelForValue(to), a.right - a.left, y.getPixelForValue(from) - y.getPixelForValue(to));
      });
      ctx.restore();
    },
  };

  const styleOf = { HIGH: 'triangle', MEDIUM: 'rectRot', LOW: 'circle' };
  page.charts.trend = new Chart(canvas, {
    type: 'line',
    data: {
      labels: h.map((p) => new Date(p.predictedAt).toLocaleString(undefined, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })),
      datasets: [{
        data: h.map((p) => Math.round(Number(p.probability) * 1000) / 10),
        borderColor: c.ink2,
        borderWidth: 2,
        tension: 0.25,
        pointStyle: h.map((p) => styleOf[p.riskLevel]),
        pointBackgroundColor: h.map((p) => Charts.riskColor(p.riskLevel)),
        pointBorderColor: c.surface,
        pointBorderWidth: 2,
        pointRadius: 6,
        pointHoverRadius: 8,
      }],
    },
    options: {
      maintainAspectRatio: false,
      interaction: { mode: 'index', intersect: false },
      scales: {
        y: { min: 0, max: 100, ticks: { stepSize: 25, callback: (v) => `${v}%` }, grid: { color: c.grid }, border: { display: false } },
        x: { grid: { display: false }, border: { color: c.axis }, ticks: { maxRotation: 0, autoSkipPadding: 16 } },
      },
      plugins: {
        tooltip: {
          callbacks: {
            label: (item) => {
              const p = h[item.dataIndex];
              return ` ${UI.risk(p.riskLevel).label} · ${item.raw}% · ${p.source === 'MODEL' ? 'ML model' : 'rules'}`;
            },
          },
        },
      },
    },
    plugins: [bands],
  });

  document.getElementById('legend-trend').innerHTML = ['LOW', 'MEDIUM', 'HIGH'].map((l) => {
    const r = UI.risk(l);
    const range = { LOW: 'under 35%', MEDIUM: '35–65%', HIGH: '65% and up' }[l];
    return `<span class="item"><span class="glyph" aria-hidden="true" style="color:${Charts.riskColor(l)}">${r.glyph}</span>${r.label} <span class="muted">${range}</span></span>`;
  }).join('');
}

// ---------- what-if ----------

function renderWhatIf() {
  const card = document.getElementById('whatif-card');
  if (!page.baseline) {
    card.querySelector('.whatif').innerHTML = '<div class="empty"><strong>Simulator unavailable</strong>Could not score this student right now.</div>';
    return;
  }
  if (page.me.role === 'STUDENT') {
    document.getElementById('whatif-sub').textContent = 'See how your risk could change if you attend more or study more. Nothing is saved.';
  }

  const start = page.baseline.features;
  document.getElementById('sliders').innerHTML = SLIDERS.map((s) => {
    const v = start[s.key];
    return `<div class="slider-row">
      <label for="s-${s.key}">${s.label}<output id="o-${s.key}" for="s-${s.key}">${fmt(v, s)}</output></label>
      <input type="range" id="s-${s.key}" data-key="${s.key}" min="0" max="${s.max}" step="${s.step}" value="${v}">
    </div>`;
  }).join('');

  showWhatIf(page.baseline, false);

  let timer;
  let latest = 0;
  document.getElementById('sliders').addEventListener('input', (e) => {
    const s = SLIDERS.find((x) => x.key === e.target.dataset.key);
    const value = Number(e.target.value);
    const was = start[s.key];
    document.getElementById(`o-${s.key}`).innerHTML = value === was
      ? fmt(value, s)
      : `<span class="was">${fmt(was, s)} →</span>${fmt(value, s)}`;

    clearTimeout(timer);
    timer = setTimeout(async () => {
      const changes = {};
      document.querySelectorAll('#sliders input').forEach((input) => {
        if (Number(input.value) !== start[input.dataset.key]) changes[input.dataset.key] = Number(input.value);
      });
      const ticket = ++latest;
      try {
        const result = await API.post(`/api/students/${page.id}/what-if`, { changes });
        if (ticket === latest) showWhatIf(result, Object.keys(changes).length > 0); // ignore out-of-order answers
      } catch { /* toast already shown */ }
    }, 220);
  });

  document.getElementById('whatif-reset').addEventListener('click', () => {
    SLIDERS.forEach((s) => {
      document.getElementById(`s-${s.key}`).value = start[s.key];
      document.getElementById(`o-${s.key}`).textContent = fmt(start[s.key], s);
    });
    latest++;
    showWhatIf(page.baseline, false);
  });
}

function fmt(v, s) {
  const n = Number(v);
  return `${Number.isInteger(n) ? n : n.toFixed(1)}${s.unit}`;
}

function showWhatIf(result, changed) {
  const prob = Number(result.probability);
  gauge(document.getElementById('whatif-gauge'), prob, result.riskLevel, changed ? 'WITH CHANGES' : 'RIGHT NOW');
  const verdict = document.getElementById('whatif-verdict');
  const offline = result.source === 'FALLBACK' ? ' <span class="muted">(rule-based estimate - the ML model is offline)</span>' : '';

  if (!changed) {
    verdict.innerHTML = `Move a slider to see how the risk would change.${offline}`;
    return;
  }
  const now = Number(page.baseline.probability);
  const diff = Math.round((prob - now) * 100);
  const level = UI.risk(result.riskLevel).label.toLowerCase();
  const move = diff === 0
    ? 'about the same as now'
    : `<span class="${diff < 0 ? 'delta-down' : 'delta-up'}">${Math.abs(diff)} points ${diff < 0 ? 'lower' : 'higher'}</span> than now`;
  verdict.innerHTML = `Risk would be <b>${level}</b> at ${UI.probText(prob)} - ${move}.${offline}`;
}

// ---------- tables ----------

function renderMarks() {
  const rows = page.detail.marks;
  if (!rows.length) {
    document.getElementById('marks').innerHTML = '<div class="empty"><strong>No marks yet</strong>Upload a marks CSV to fill this in.</div>';
    return;
  }
  const cell = (v, max) => {
    if (v == null) return '<td class="num not-held" title="Not held yet">—</td>';
    const n = Number(v);
    return `<td class="num ${n < max * 0.4 ? 'mark-low' : ''}">${n.toFixed(1)}</td>`;
  };
  document.getElementById('marks').innerHTML = `<table>
    <thead><tr><th>Subject</th><th class="num">Int. 1</th><th class="num">Int. 2</th><th class="num">Int. 3</th><th class="num">Assign.</th><th class="num">Lab</th></tr></thead>
    <tbody>${rows.map((m) => `<tr>
      <td class="cell-name"><strong>${UI.esc(m.subjectCode)}</strong><span>${UI.esc(m.subjectName)}</span></td>
      ${cell(m.internal1, 20)}${cell(m.internal2, 20)}${cell(m.internal3, 20)}${cell(m.assignment, 10)}${cell(m.labMarks, 20)}
    </tr>`).join('')}</tbody></table>`;
}

function renderAttendance() {
  const rows = page.detail.attendance;
  if (!rows.length) {
    document.getElementById('attendance').innerHTML = '<div class="empty"><strong>No attendance yet</strong>Upload an attendance CSV to fill this in.</div>';
    return;
  }
  document.getElementById('attendance').innerHTML = `<table>
    <thead><tr><th>Subject</th><th class="num">Held</th><th class="num">Attended</th><th class="num">Attendance</th></tr></thead>
    <tbody>${rows.map((a) => `<tr>
      <td class="cell-name"><strong>${UI.esc(a.subjectCode)}</strong><span>${UI.esc(a.subjectName)}</span></td>
      <td class="num">${a.classesHeld}</td><td class="num">${a.classesAttended}</td>
      <td class="num"><div class="minibar"><span>${UI.pct(a.attendancePercent, 0)}</span>
        <span class="track" aria-hidden="true"><span class="fill ${a.attendancePercent < 75 ? 'warn' : ''}" style="display:block;width:${Math.min(100, a.attendancePercent)}%"></span><span class="tick" style="left:75%"></span></span>
      </div></td>
    </tr>`).join('')}</tbody></table>`;
}
