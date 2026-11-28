// Sign-in page. Spring Security handles the actual login; this file only
// adds the CSRF token, the messages and a few conveniences.

const form = document.getElementById('login-form');
const email = document.getElementById('email');
const password = document.getElementById('password');
const banner = document.getElementById('login-message');

// Spring Security sends us back here with ?error or ?logout in the URL.
const params = new URLSearchParams(location.search);
if (params.has('error')) {
  banner.textContent = 'Wrong email or password. Please try again.';
  banner.className = 'login-message error';
} else if (params.has('logout')) {
  banner.textContent = 'You have been signed out.';
  banner.className = 'login-message ok';
}

// The server put a CSRF token in the XSRF-TOKEN cookie when this page loaded.
// The form has to send it back, so copy it in right before submitting.
form.addEventListener('submit', () => {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  document.getElementById('csrf').value = match ? decodeURIComponent(match[1]) : '';
  const submit = document.getElementById('submit');
  submit.disabled = true;
  submit.textContent = 'Signing in…';
});

// Demo chips fill the form so nobody has to type passwords during a demo.
document.querySelectorAll('[data-email]').forEach((chip) => chip.addEventListener('click', () => {
  email.value = chip.dataset.email;
  password.value = chip.dataset.password;
  document.getElementById('submit').focus();
}));

const toggle = document.getElementById('pw-toggle');
toggle.addEventListener('click', () => {
  const show = password.type === 'password';
  password.type = show ? 'text' : 'password';
  toggle.textContent = show ? 'Hide' : 'Show';
  toggle.setAttribute('aria-pressed', String(show));
});

password.addEventListener('keyup', (e) => {
  document.getElementById('caps').hidden = !(e.getModifierState && e.getModifierState('CapsLock'));
});

// The decorative cohort on the left: mostly green, some amber, a few red,
// each square breathing at its own pace. Seeded so it looks the same every visit.
(function drawCohort() {
  const grid = document.getElementById('art-grid');
  let seed = 7;
  const rand = () => (seed = (seed * 16807) % 2147483647) / 2147483647;
  const cells = [];
  for (let i = 0; i < 14 * 6; i++) {
    const r = rand();
    const cls = r < 0.1 ? 'high' : r < 0.26 ? 'medium' : r < 0.85 ? 'low' : '';
    cells.push(`<i class="${cls}" style="animation-delay:${(rand() * 6).toFixed(2)}s"></i>`);
  }
  grid.innerHTML = cells.join('');
}());
