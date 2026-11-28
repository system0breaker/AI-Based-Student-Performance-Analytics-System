// Three upload cards - students, marks, attendance - each with drag and drop,
// a sample file and a result panel listing every rejected row.

const KINDS = [
  {
    type: 'students', title: 'Students', sample: 'students_sample.csv',
    columns: ['roll_no', 'name', 'branch', 'semester', 'prev_cgpa', 'backlogs', 'study_hours_per_week'],
    hint: 'One row per student. CGPA 0–10, backlogs 0–10, study hours 0–40.',
  },
  {
    type: 'marks', title: 'Marks', sample: 'marks_sample.csv',
    columns: ['roll_no', 'subject_code', 'internal1', 'internal2', 'internal3', 'assignment', 'lab_marks'],
    hint: 'One row per student per subject. Leave a cell empty if that internal hasn\'t happened yet.',
  },
  {
    type: 'attendance', title: 'Attendance', sample: 'attendance_sample.csv',
    columns: ['roll_no', 'subject_code', 'classes_held', 'classes_attended'],
    hint: 'One row per student per subject, totals so far this semester.',
  },
];
const MAX_BYTES = 5 * 1024 * 1024;

(async function start() {
  const me = await Shell.init('upload');
  if (me.role === 'STUDENT') {
    location.replace(me.studentId ? `/student-detail.html?id=${me.studentId}` : '/student-detail.html');
    return;
  }
  document.getElementById('steps').innerHTML = KINDS.map(cardHtml).join('');
  KINDS.forEach(wire);
})();

function cardHtml(k, i) {
  return `<article class="card" id="card-${k.type}">
    <div class="card-head"><div>
      <h2><span class="step-num">${i + 1}</span>${k.title}</h2>
      <p>${k.hint}</p>
    </div></div>
    <div class="cols" aria-label="Required columns">${k.columns.map((c) => `<span class="tag">${c}</span>`).join('')}</div>

    <label class="dropzone" id="drop-${k.type}" tabindex="0">
      <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M19.35 10.04A7.49 7.49 0 0012 4C9.11 4 6.6 5.64 5.35 8.04A5.994 5.994 0 000 14c0 3.31 2.69 6 6 6h13c2.76 0 5-2.24 5-5 0-2.64-2.05-4.78-4.65-4.96zM14 13v4h-4v-4H7l5-5 5 5h-3z"/></svg>
      <span class="dz-text"><b>Drop a CSV here</b> or click to choose</span>
      <span class="small muted">Up to 5 MB</span>
      <input type="file" accept=".csv,text/csv" id="file-${k.type}" class="sr-only">
    </label>

    <div class="step-actions">
      <a href="/sample-data/${k.sample}" download class="small">↓ Sample file</a>
      <button class="btn btn-primary" id="go-${k.type}" type="button" disabled>Upload</button>
    </div>
    <div id="result-${k.type}" aria-live="polite"></div>
  </article>`;
}

function wire(k) {
  const zone = document.getElementById(`drop-${k.type}`);
  const input = document.getElementById(`file-${k.type}`);
  const button = document.getElementById(`go-${k.type}`);
  let file = null;

  const choose = (f) => {
    if (!f) return;
    if (!/\.csv$/i.test(f.name)) {
      UI.toast(`"${f.name}" isn't a .csv file`, 'error');
      return;
    }
    if (f.size > MAX_BYTES) {
      UI.toast(`"${f.name}" is ${(f.size / 1048576).toFixed(1)} MB - the limit is 5 MB`, 'error');
      return;
    }
    file = f;
    zone.classList.add('has-file');
    zone.querySelector('.dz-text').innerHTML = `<span class="file-name">${UI.esc(f.name)}</span>`;
    zone.querySelector('.small').textContent = `${(f.size / 1024).toFixed(1)} KB · click to change`;
    button.disabled = false;
    document.getElementById(`result-${k.type}`).innerHTML = '';
  };

  input.addEventListener('change', () => choose(input.files[0]));
  zone.addEventListener('keydown', (e) => {
    if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); input.click(); }
  });
  ['dragenter', 'dragover'].forEach((ev) => zone.addEventListener(ev, (e) => { e.preventDefault(); zone.classList.add('over'); }));
  ['dragleave', 'drop'].forEach((ev) => zone.addEventListener(ev, (e) => { e.preventDefault(); zone.classList.remove('over'); }));
  zone.addEventListener('drop', (e) => choose(e.dataTransfer.files[0]));

  button.addEventListener('click', async () => {
    if (!file) return;
    button.disabled = true;
    button.innerHTML = '<span class="spinner" aria-hidden="true"></span> Uploading…';
    const form = new FormData();
    form.append('file', file);
    try {
      const result = await API.post(`/api/upload/${k.type}`, form);
      showResult(k, result);
      if (result.rowsInserted + result.rowsUpdated > 0) showNextStep();
    } catch (e) {
      // 422 = the file as a whole was rejected (e.g. missing columns); show why inline too.
      if (e.body && e.body.errors) showRejected(k, e.body);
    } finally {
      button.disabled = false;
      button.textContent = 'Upload again';
    }
  });
}

function showResult(k, r) {
  const box = document.getElementById(`result-${k.type}`);
  box.innerHTML = `
    <div class="result-counts">
      <div><b data-n="${r.rowsProcessed}">0</b><span>Rows</span></div>
      <div><b data-n="${r.rowsInserted}">0</b><span>Added</span></div>
      <div><b data-n="${r.rowsUpdated}">0</b><span>Updated</span></div>
      <div class="failed"><b data-n="${r.rowsFailed}">0</b><span>Failed</span></div>
    </div>
    ${r.errors.length ? errorTable(r.errors) + `<div class="step-actions"><span class="small muted">Fix these rows and upload the file again - good rows won't be duplicated.</span>
      <button class="btn btn-quiet" type="button" data-download>↓ Error list</button></div>` : ''}`;
  box.querySelectorAll('[data-n]').forEach((el) => UI.countUp(el, el.dataset.n));
  const dl = box.querySelector('[data-download]');
  if (dl) dl.onclick = () => UI.downloadCsv(`${k.type}-errors.csv`, [['row', 'reason'], ...r.errors.map((e) => [e.rowNumber, e.reason])]);

  const ok = r.rowsInserted + r.rowsUpdated;
  UI.toast(`${k.title}: ${ok} row${ok === 1 ? '' : 's'} saved${r.rowsFailed ? `, ${r.rowsFailed} rejected` : ''}`, r.rowsFailed ? 'info' : 'success');
}

function showRejected(k, body) {
  document.getElementById(`result-${k.type}`).innerHTML = `
    <div class="banner" style="margin: 1rem 0 0; background: var(--risk-high-soft); border-color: transparent">
      <span><b>File not imported.</b> ${UI.esc(body.error)}</span>
    </div>`;
}

function errorTable(errors) {
  return `<div class="errors-box"><table>
    <thead><tr><th class="num">Line</th><th>Problem</th></tr></thead>
    <tbody>${errors.map((e) => `<tr><td class="num">${e.rowNumber}</td><td>${UI.esc(e.reason)}</td></tr>`).join('')}</tbody>
  </table></div>`;
}

function showNextStep() {
  document.getElementById('after-upload').innerHTML = `<div class="banner" role="status">
    <span>Data updated. Risk scores don't change until predictions run again.</span>
    <a class="btn btn-primary" href="/dashboard.html" style="margin-left:auto">Go to dashboard to run predictions →</a>
  </div>`;
}
