// AstroHealth arayüzü — Spring Boot REST API'sini düzenli aralıklarla sorgular.
const API = '/api';
const $ = id => document.getElementById(id);
const get = url => fetch(API + url).then(r => r.json());
const post = url => fetch(API + url, { method: 'POST' });
const reduceMotion = matchMedia('(prefers-reduced-motion: reduce)').matches;

const level = (v, wl, wh, cl, ch) => (v <= cl || v >= ch) ? 'critical' : (v < wl || v > wh) ? 'warning' : 'normal';
const STATUS = { NORMAL: 'Normal', WARNING: 'Caution', CRITICAL: 'Critical' };
const OVERALL = { NORMAL: 'Crew stable', WARNING: 'Attention needed', CRITICAL: 'Critical condition' };

const VITALS = [
  { k: 'Heart rate', u: 'bpm', n: 'Normal: 50–110', v: d => Math.round(d.heartRate), s: d => level(d.heartRate, 50, 110, 40, 140) },
  { k: 'Blood oxygen', u: '%', n: 'Normal: 94 or above', v: d => d.spo2.toFixed(1), s: d => d.spo2 <= 90 ? 'critical' : d.spo2 < 94 ? 'warning' : 'normal' },
  { k: 'Core body temperature', u: '°C', n: 'Normal: 35.5–37.8', v: d => d.bodyTemp.toFixed(1), s: d => level(d.bodyTemp, 35.5, 37.8, 35, 39) },
  { k: 'Blood pressure', u: 'mmHg', n: 'Normal (systolic): 90–140', v: d => `${Math.round(d.systolic)}/${Math.round(d.diastolic)}`, s: d => level(d.systolic, 90, 140, 80, 170) },
];
const OTHERS = [
  { k: 'Respiration', u: '/min', v: d => Math.round(d.respirationRate), s: d => level(d.respirationRate, 10, 22, 8, 30) },
  { k: 'Total radiation', u: 'mSv', v: d => d.radiationDose.toFixed(1), s: d => d.radiationDose >= 100 ? 'critical' : d.radiationDose > 50 ? 'warning' : 'normal' },
  { k: 'Stress', u: '/100', v: d => Math.round(d.stressLevel), s: d => d.stressLevel >= 90 ? 'critical' : d.stressLevel > 75 ? 'warning' : 'normal' },
  { k: 'Sleep', u: 'hours', v: d => d.sleepHours.toFixed(1), s: d => d.sleepHours < 5 ? 'warning' : 'normal' },
];
const CHART = {
  heartRate: { color: '#e5484d', band: [50, 110] },
  spo2: { color: '#6aa9e9', band: [94, 100], min: 80, max: 100 },
  bodyTemp: { color: '#d9a441', band: [35.5, 37.8], min: 35, max: 40 },
  radiationDose: { color: '#b48cff', band: [0, 50] },
};
const SCENARIOS = { TACHYCARDIA: 'Tachycardia', HYPOXIA: 'Low oxygen (hypoxia)', FEVER: 'High fever', SOLAR_FLARE: 'Radiation exposure', PANIC: 'Panic attack' };
const RISK = {
  LOW: { tr: 'Low', color: '#4cc38a', pct: 20 },
  MODERATE: { tr: 'Moderate', color: '#d9a441', pct: 50 },
  HIGH: { tr: 'High', color: '#e5781a', pct: 78 },
  SEVERE: { tr: 'Severe', color: '#e5484d', pct: 100 },
};

let selectedId = null, metric = 'heartRate', lastCritical = new Set();

// ---------- Bölümler ----------
document.querySelectorAll('.tabs-main button').forEach(b => b.onclick = () => {
  document.querySelectorAll('.tabs-main button').forEach(x => x.classList.toggle('on', x === b));
  document.querySelectorAll('.view').forEach(v => v.classList.toggle('on', v.id === 'view-' + b.dataset.view));
  if (b.dataset.view === 'health') loadDetail();
});

// ---------- Mürettebat ----------
async function loadCrew() {
  const crew = await get('/astronauts');
  if (!selectedId && crew.length) selectedId = crew[0].id;
  $('crew').innerHTML = crew.map(a => `
    <button class="crew-btn ${a.id === selectedId ? 'on' : ''}" data-id="${a.id}" role="tab" aria-selected="${a.id === selectedId}">
      <span class="dot ${a.status.toLowerCase()}"></span>${a.name}
    </button>`).join('');
  document.querySelectorAll('.crew-btn').forEach(b => b.onclick = () => select(b.dataset.id));
  crewCache = crew;
  await renderLineup(crew);
  renderInspector();
  renderCompare(crew);

  const crit = new Set(crew.filter(a => a.status === 'CRITICAL').map(a => a.id));
  crew.filter(a => crit.has(a.id) && !lastCritical.has(a.id)).forEach(a => toast(`${a.name} is in critical condition`));
  lastCritical = crit;
}

// Sahnedeki astronotlar: seçili olan önde, diğerleri arkada. Tıklanınca yer değiştirirler.
// Isı haritası: cilt sıcaklığı (°C) -> renk
const HEAT = [[27, [47, 85, 255]], [30, [39, 196, 232]], [32.5, [61, 220, 132]], [34.5, [242, 212, 61]], [36, [245, 138, 31]], [38, [229, 48, 58]]];
// Kalp bölgesi her zaman kırmızı tonda gösterilir; sıcaklık arttıkça koyulaşır
const heartColor = t => { const k = Math.max(0, Math.min(1, (t - 36) / 2.5)); return `rgb(${Math.round(240 - 25 * k)},${Math.round(72 - 45 * k)},${Math.round(72 - 30 * k)})`; };
const regionColor = (r, t) => r === 'heart' ? heartColor(t) : heatColor(t);
function heatColor(t) {
  if (t <= HEAT[0][0]) return `rgb(${HEAT[0][1]})`;
  for (let i = 1; i < HEAT.length; i++) if (t <= HEAT[i][0]) {
    const [t0, c0] = HEAT[i - 1], [t1, c1] = HEAT[i], k = (t - t0) / (t1 - t0);
    return `rgb(${c0.map((c, j) => Math.round(c + (c1[j] - c) * k))})`;
  }
  return `rgb(${HEAT.at(-1)[1]})`;
}
const REGION_TR = [['Heart area', ['heart']], ['Head', ['head']], ['Torso', ['torso']], ['Arms', ['armL', 'armR']], ['Hands', ['handL', 'handR']], ['Legs', ['legL', 'legR']], ['Feet', ['footL', 'footR']]];
let astroSvg = null; // hologram çizimi bir kez indirilir, her astronot için sayfaya gömülür

let lineupBuilt = false;
async function renderLineup(crew) {
  const el = $('lineup');
  if (!lineupBuilt) {
    lineupBuilt = true;
    astroSvg = await fetch('img/astronaut-line.svg', { cache: 'no-store' }).then(r => r.text()); // tarayıcı eski çizimi önbellekten vermesin
    el.innerHTML = crew.map((a, i) => `
      <button class="astro" data-id="${a.id}" style="--delay:${-i * 2.7}s">
        ${astroSvg}
        <span class="tag"><i class="dot"></i>${a.name.split(' ')[0]}</span>
      </button>`).join('');
    el.querySelectorAll('.astro').forEach(b => {
      b.onclick = () => select(b.dataset.id);
      // Isı bölgelerinin üstüne görünmez bir tıklama katmanı: seçili astronotta uzuv seçmek için
      const svg = b.querySelector('svg'), heat = svg.querySelector('.heat');
      if (!heat.querySelector('[data-r="heart"]')) {   // eski bir çizim geldiyse kalp bölgesini burada ekle
        const h = document.createElementNS('http://www.w3.org/2000/svg', 'ellipse');
        h.setAttribute('data-r', 'heart'); h.setAttribute('cx', 240); h.setAttribute('cy', 214); h.setAttribute('rx', 25); h.setAttribute('ry', 23);
        heat.querySelector('[data-r="torso"]').after(h);
      }
      const hit = heat.cloneNode(true);
      hit.setAttribute('class', 'hit'); hit.removeAttribute('filter'); hit.removeAttribute('fill-opacity');
      svg.appendChild(hit);
      svg.addEventListener('click', e => {
        const part = e.target.closest('.hit [data-r]');
        if (!part || !b.classList.contains('slot-0')) return; // arkadaki astronotlarda tıklama astronotu seçer
        e.stopPropagation();
        part.dataset.r === selectedPart ? closePart() : openPart(part.dataset.r); // aynı bölgeye ikinci tıklama kapatır
      });
    });
  }
  if (!el.children.length) return; // çizim henüz yükleniyor
  let slot = 1;
  crew.forEach(a => {
    const b = el.querySelector(`[data-id="${a.id}"]`);
    b.className = `astro slot-${a.id === selectedId ? 0 : slot++} ${a.status.toLowerCase()}`;
    b.setAttribute('aria-label', `${a.name}, ${STATUS[a.status]}`);
    for (const [r, t] of Object.entries(a.thermal || {})) b.querySelector(`[data-r="${r}"]`)?.setAttribute('fill', regionColor(r, t));
    b.querySelector('.heat [data-r="heart"]')?.style.setProperty('--beat', (60 / Math.max(30, a.latest.heartRate)).toFixed(2) + 's'); // kalp bölgesi nabızla atar
    b.querySelectorAll('.hit [data-r]').forEach(h => h.classList.toggle('sel', a.id === selectedId && h.dataset.r === selectedPart));
  });
}
function select(id) { if (id !== selectedId) { selectedId = id; refresh(); } }

async function loadDetail() {
  if (!selectedId) return;
  const [a, hist] = await Promise.all([get(`/astronauts/${selectedId}`), get(`/astronauts/${selectedId}/history`)]);
  const d = a.latest;
  $('dName').textContent = a.name;
  document.querySelectorAll('.whose').forEach(w => w.textContent = a.name); // kartların kime ait olduğu
  $('dMeta').textContent = `${a.role}, ${a.nationality}. Age ${a.age}, blood type ${a.bloodType}`;
  $('dStatus').className = 'status ' + a.status.toLowerCase();
  $('dStatus').textContent = STATUS[a.status];
  $('scenario').value = a.activeScenario || '';

  const card = m => `
    <div class="vital ${m.s(d)}">
      <div class="k">${m.k}</div>
      <div class="v">${m.v(d)}<span class="u">${m.u}</span></div>
      <div class="n">${m.n}</div>
    </div>`;
  $('vitalsL').innerHTML = card(VITALS[0]) + card(VITALS[2]);
  $('vitalsR').innerHTML = card(VITALS[1]) + card(VITALS[3]);
  const avgT = keys => keys.reduce((sum, k) => sum + (a.thermal?.[k] ?? 0), 0) / keys.length;
  const hottest = REGION_TR.reduce((best, r) => avgT(r[1]) > avgT(best[1]) ? r : best)[0];
  $('skinNote').textContent = `Measured on the surface of the body. Skin is normally cooler than the core body temperature (${d.bodyTemp.toFixed(1)} °C now), most of all at the hands and feet.`;
  $('thermal').innerHTML = REGION_TR.map(([name, keys]) => {
    const t = keys.reduce((sum, k) => sum + (a.thermal?.[k] ?? 0), 0) / keys.length;
    const pct = Math.max(4, Math.min(100, (t - 27) / 11 * 100));
    const col = regionColor(keys[0], t);
    return `<div><i style="background:${col}"></i><span>${name}${name === hottest ? ' <em>warmest</em>' : ''}</span><u class="bar"><em style="width:${pct}%;background:${col}"></em></u><b>${t.toFixed(1)}°</b></div>`;
  }).join('');
  renderDiagnosis(a.diagnosis);
  $('others').innerHTML = OTHERS.map(m =>
    `<div class="${m.s(d)}"><span>${m.k}</span><b>${m.v(d)} <small>${m.u}</small></b></div>`).join('');

  if ($('view-health').classList.contains('on')) drawChart($('chart'), hist.map(h => h[metric]), CHART[metric]);
}

// ---------- Uzuv inceleme: tıklanan bölge solda büyütülür ----------
// Anahtarlardaki L/R ekrandaki taraftır; astronot bize dönük olduğu için ekranın solu onun sağ tarafıdır.
const PARTS = {
  heart: { name: 'Heart area', base: 37.1, box: [170, 150, 140, 130] },
  head:  { name: 'Head',       base: 34.6, box: [100, 10, 220, 170] },
  torso: { name: 'Torso',      base: 35.0, box: [105, 150, 210, 300] },
  armL:  { name: 'Right arm',  base: 33.2, box: [28, 168, 150, 300],  pair: 'armR' },
  armR:  { name: 'Left arm',   base: 33.2, box: [242, 168, 150, 300], pair: 'armL' },
  handL: { name: 'Right hand', base: 31.3, box: [30, 420, 120, 140],  pair: 'handR' },
  handR: { name: 'Left hand',  base: 31.3, box: [270, 420, 120, 140], pair: 'handL' },
  legL:  { name: 'Right leg',  base: 32.6, box: [110, 390, 120, 330], pair: 'legR' },
  legR:  { name: 'Left leg',   base: 32.6, box: [190, 390, 120, 330], pair: 'legL' },
  footL: { name: 'Right foot', base: 29.8, box: [110, 680, 120, 110], pair: 'footR' },
  footR: { name: 'Left foot',  base: 29.8, box: [190, 680, 120, 110], pair: 'footL' },
};
let selectedPart = null, crewCache = [];

function openPart(key) {
  selectedPart = key;
  const el = $('inspector');
  el.classList.remove('hidden', 'enter');
  void el.offsetWidth;            // animasyonu yeniden başlat
  el.classList.add('enter');
  renderInspector();
  document.querySelectorAll('.hit [data-r]').forEach(h =>
    h.classList.toggle('sel', h.dataset.r === key && !!h.closest('.slot-0')));
}
function closePart() {
  selectedPart = null;
  $('inspector').classList.add('hidden');
  document.querySelectorAll('.hit .sel').forEach(h => h.classList.remove('sel'));
}

function renderInspector() {
  const el = $('inspector');
  const a = crewCache.find(x => x.id === selectedId), p = PARTS[selectedPart];
  if (!p || !a || !a.thermal) return;
  const t = a.thermal[selectedPart], v = a.latest, diff = t - p.base;
  const state = diff < -1.5 ? 'Colder than usual' : diff > 1.5 ? 'Warmer than usual' : 'Normal';
  const row = (k, val, cls = '') => `<div class="${cls}"><dt>${k}</dt><dd>${val}</dd></div>`;
  const rows = [
    row(selectedPart === 'heart' ? 'Temperature' : 'Skin temperature', `<b style="color:${regionColor(selectedPart, t)}">${t.toFixed(1)} °C</b>`),
    row('Typical here', `${p.base.toFixed(1)} °C`),
    row('Reading', state, diff < -1.5 || diff > 1.5 ? 'warning' : ''),
  ];
  if (p.pair) {
    const d = t - a.thermal[p.pair];
    rows.push(row('Difference from other side', `${d >= 0 ? '+' : '−'}${Math.abs(d).toFixed(1)} °C`, Math.abs(d) > 1.5 ? 'warning' : ''));
    rows.push(row('Blood flow (estimated)', diff > -1 ? 'Good' : diff > -2.5 ? 'Reduced' : 'Poor', diff > -1 ? '' : diff > -2.5 ? 'warning' : 'critical'));
  }
  const key = selectedPart.replace(/[LR]$/, '');
  if (key === 'head') rows.push(row('Core body temperature', `${v.bodyTemp.toFixed(1)} °C`, VITALS[2].s(v)), row('Stress', `${Math.round(v.stressLevel)}/100`, OTHERS[2].s(v)));
  if (key === 'torso') rows.push(row('Heart rate', `${Math.round(v.heartRate)} bpm`, VITALS[0].s(v)), row('Respiration', `${Math.round(v.respirationRate)}/min`, OTHERS[0].s(v)), row('Blood pressure', `${Math.round(v.systolic)}/${Math.round(v.diastolic)}`, VITALS[3].s(v)));
  if (key === 'heart') rows.push(row('Heart rate', `${Math.round(v.heartRate)} bpm`, VITALS[0].s(v)), row('Blood pressure', `${Math.round(v.systolic)}/${Math.round(v.diastolic)}`, VITALS[3].s(v)));
  if (key === 'arm') rows.push(row('Blood pressure (arm cuff)', `${Math.round(v.systolic)}/${Math.round(v.diastolic)}`, VITALS[3].s(v)));
  if (key === 'hand') rows.push(row('Blood oxygen (finger sensor)', `${v.spo2.toFixed(1)}%`, VITALS[1].s(v)));

  // Seçili astronotun çiziminden bu bölgeyi kırpıp büyüt
  const src = document.querySelector('.astro.slot-0 svg');
  let fig = '';
  if (src) {
    const svg = src.cloneNode(true);
    svg.querySelector('.hit')?.remove();
    svg.setAttribute('viewBox', p.box.join(' '));
    svg.removeAttribute('style');
    fig = svg.outerHTML;
  }
  el.innerHTML = `
    <div class="insp-head"><h3>${p.name}</h3><button class="insp-close" aria-label="Close">×</button></div>
    <div class="insp-fig">${fig}</div>
    <dl class="insp-vals">${rows.join('')}</dl>`;
  el.querySelector('.insp-close').onclick = closePart;
}

// ---------- Otomatik değerlendirme ----------
function renderDiagnosis(d) {
  const el = $('diagnosis');
  if (!d) { el.innerHTML = ''; return; }
  const st = d.severity.toLowerCase();
  el.className = 'panel diagnosis ' + st;
  el.innerHTML = `
    <div>
      <p class="label">Automatic assessment</p>
      <h2>${d.headline}</h2>
      <p class="dx-find">${d.findings}</p>
      ${d.notes.length ? `<p class="hint">Also noted: ${d.notes.join(', ').toLowerCase()}.</p>` : ''}
    </div>
    ${d.actions.length ? `<div>
      <p class="label">Recommended actions</p>
      <ul class="dx-actions">${d.actions.map(a => `<li>${a}</li>`).join('')}</ul>
    </div>` : ''}`;
}

// ---------- Mürettebat karşılaştırması ----------
const SEV = { NORMAL: 0, WARNING: 1, CRITICAL: 2, normal: 0, warning: 1, critical: 2 };
function renderCompare(crew) {
  const cols = [...VITALS, ...OTHERS];
  const rows = crew.filter(a => a.latest).map(a => {
    const cells = cols.map(m => ({ v: m.v(a.latest), u: m.u, s: m.s(a.latest) }));
    const risk = cells.reduce((sum, c) => sum + SEV[c.s], 0) + SEV[a.status] * 2;
    return { a, cells, risk };
  }).sort((x, y) => y.risk - x.risk);

  $('compare').innerHTML = `
    <thead><tr><th>Astronaut</th>${cols.map(m => `<th>${m.k}</th>`).join('')}</tr></thead>
    <tbody>${rows.map((r, i) => `
      <tr data-id="${r.a.id}" tabindex="0">
        <th>
          <span class="status ${r.a.status.toLowerCase()}">${STATUS[r.a.status]}</span>
          <b>${r.a.name}</b>${i === 0 && r.risk > 0 ? ' <em>most at risk</em>' : ''}
          <small>${r.a.diagnosis ? r.a.diagnosis.headline : ''}</small>
        </th>
        ${r.cells.map(c => `<td class="${c.s}">${c.v}<small>${c.u}</small></td>`).join('')}
      </tr>`).join('')}</tbody>`;
  document.querySelectorAll('#compare tbody tr').forEach(tr => {
    const open = () => { selectedId = tr.dataset.id; document.querySelector('.tabs-main button[data-view=health]').click(); refresh(); };
    tr.onclick = open;
    tr.onkeydown = e => { if (e.key === 'Enter') open(); };
  });
}

// ---------- Görev ----------
async function loadMission() {
  const m = await get('/mission');
  $('missionLine').textContent = `${m.missionName} mission, ${m.spacecraft}`;
  $('factDay').textContent = m.missionDay;
  $('overallStatus').className = 'status ' + m.overallStatus.toLowerCase();
  $('overallStatus').textContent = OVERALL[m.overallStatus];
}

// ---------- NASA DONKI: uzay hava durumundan hesaplanan radyasyon riski ----------
async function loadWeather() {
  const w = await get('/space-weather');
  const r = RISK[w.riskLevel];
  $('factRisk').textContent = r.tr;
  $('factRisk').style.color = r.color;
  $('factRisk').title = w.live ? 'From live NASA DONKI space weather data' : 'NASA could not be reached. Based on sample data';
}

// ---------- Uyarılar ----------
async function loadAlerts() {
  const all = await get('/alerts?active=true');
  $('alertBadge').textContent = all.length;
  $('alertBadge').classList.toggle('hidden', !all.length);
  $('factAlerts').textContent = all.length;
  $('alertList').innerHTML = all.length ? all.slice(0, 12).map(a => `
    <li class="${a.severity.toLowerCase()}">
      <div class="msg">${a.message}<small>${a.astronautName}, ${new Date(a.timestamp).toLocaleTimeString('en-GB')}</small></div>
      <button class="btn" onclick="ack(${a.id})">Acknowledge</button>
    </li>`).join('') : '<li class="empty">No active alerts. All crew are stable.</li>';
}
window.ack = async id => { await post(`/alerts/${id}/ack`); loadAlerts(); };

// ---------- Kontroller ----------
$('ackAll').onclick = async () => { await post('/alerts/ack-all'); loadAlerts(); };
$('scenario').innerHTML += Object.entries(SCENARIOS).map(([k, t]) => `<option value="${k}">${t}</option>`).join('');
$('scenario').onchange = async e => { await post(`/astronauts/${selectedId}/scenario?scenario=${e.target.value || 'CLEAR'}`); refresh(); };
document.querySelectorAll('#metricSwitch button').forEach(b => b.onclick = () => {
  document.querySelectorAll('#metricSwitch button').forEach(x => x.classList.toggle('on', x === b));
  metric = b.dataset.k; loadDetail();
});

// ---------- Grafik ----------
function drawChart(canvas, data, opt) {
  const dpr = devicePixelRatio || 1, w = canvas.clientWidth, h = canvas.clientHeight;
  canvas.width = w * dpr; canvas.height = h * dpr;
  const ctx = canvas.getContext('2d'); ctx.scale(dpr, dpr); ctx.clearRect(0, 0, w, h);
  if (!data.length) return;
  let min = opt.min ?? Math.min(...data, opt.band[0]), max = opt.max ?? Math.max(...data, opt.band[1]);
  const pad = (max - min) * 0.08 || 1; min -= pad; max += pad;
  const L = 44, y = v => 8 + (h - 16) * (1 - (v - min) / (max - min)), x = i => L + (w - L - 10) * i / (data.length - 1 || 1);

  ctx.fillStyle = 'rgba(61,220,151,.10)';
  ctx.fillRect(L, y(opt.band[1]), w - L - 10, y(opt.band[0]) - y(opt.band[1]));
  ctx.font = '14px "IBM Plex Sans", sans-serif'; ctx.fillStyle = '#9aa6bf'; ctx.textAlign = 'right';
  ctx.strokeStyle = 'rgba(180,192,227,.15)';
  for (let i = 0; i <= 3; i++) {
    const v = min + pad + (max - min - 2 * pad) * i / 3, yy = y(v);
    ctx.beginPath(); ctx.moveTo(L, yy); ctx.lineTo(w - 10, yy); ctx.stroke();
    ctx.fillText(v.toFixed(max - min < 12 ? 1 : 0), L - 8, yy + 5);
  }
  ctx.beginPath(); data.forEach((v, i) => i ? ctx.lineTo(x(i), y(v)) : ctx.moveTo(x(i), y(v)));
  ctx.strokeStyle = opt.color; ctx.lineWidth = 3; ctx.lineJoin = 'round'; ctx.stroke();
  ctx.beginPath(); ctx.arc(x(data.length - 1), y(data.at(-1)), 6, 0, 7); ctx.fillStyle = opt.color; ctx.fill();
}

// ---------- Hero yıldızları (durağan, hafif parıltı) ----------
(function stars() {
  const c = $('stars'), ctx = c.getContext('2d'); let pts = [];
  const init = () => {
    c.width = c.clientWidth; c.height = c.clientHeight;
    pts = Array.from({ length: 160 }, () => ({ x: Math.random() * c.width, y: Math.random() * c.height, r: Math.random() * 1.3 + .2, a: Math.random() }));
  };
  const draw = () => {
    ctx.clearRect(0, 0, c.width, c.height);
    for (const p of pts) {
      if (!reduceMotion) p.a = Math.min(1, Math.max(.2, p.a + (Math.random() - .5) * .03));
      ctx.fillStyle = `rgba(230,236,255,${p.a})`; ctx.beginPath(); ctx.arc(p.x, p.y, p.r, 0, 7); ctx.fill();
    }
    if (!reduceMotion) requestAnimationFrame(draw);
  };
  addEventListener('resize', init); init(); draw();
})();

function toast(msg) {
  const t = $('toast'); t.textContent = msg; t.classList.add('show');
  clearTimeout(t._h); t._h = setTimeout(() => t.classList.remove('show'), 3500);
}

async function refresh() {
  try { await loadCrew(); await Promise.all([loadDetail(), loadMission(), loadAlerts()]); }
  catch (e) { console.error('API error:', e); }
}
refresh(); loadWeather();
setInterval(refresh, 2000);
setInterval(loadWeather, 60000);
