/* Relógios do Lume em canvas, na mesma área de 700 × 250 do app. window.Relogios */
{
const PEARL = '#f5f3ff', VIOLET = '#9271ff', PINK = '#ff728a', AQUA = '#65f5dd', TAU = Math.PI * 2;
const { sin, cos, abs, floor, PI, min, max, exp } = Math;
const glide = x => { x = min(1, max(0, x)); return x * x * (3 - 2 * x); };
const settle = x => x >= 1 ? 1 : x <= 0 ? 0 : 1 - exp(-6.2 * x) * cos(8.2 * x);
const fade = (c, x0, y0, x1, y1, stops) => { const g = c.createLinearGradient(x0, y0, x1, y1); stops.forEach(([p, t]) => g.addColorStop(p, t)); return g; };
const ball = (c, x, y, r, stops, x1 = x, y1 = y, r1 = 0) => { const g = c.createRadialGradient(x1, y1, r1, x, y, r); stops.forEach(([p, t]) => g.addColorStop(p, t)); return g; };
const even = (...t) => t.map((x, i) => [i / (t.length - 1), x]);
function text(c, v, size, x = 0, y = 0, stroke, weight = 480) {
  c.font = `${weight} ${size}px Manrope, system-ui, sans-serif`; c.textAlign = 'center';
  if ('letterSpacing' in c) c.letterSpacing = -.045 * size + 'px';
  c[stroke ? 'strokeText' : 'fillText'](v, x - .022 * size, y + size * .355);
}
const dot = (c, x, y, r, tint) => { c.fillStyle = tint; c.beginPath(); c.arc(x, y, r, 0, TAU); c.fill(); };
const oval = (c, rx, ry, a = 0, b = TAU) => { c.beginPath(); c.ellipse(0, 0, rx, ry, 0, a, b); };
function star(c, x, y, r, tint) {
  c.fillStyle = tint; c.beginPath(); c.moveTo(x, y - r);
  c.quadraticCurveTo(x, y, x + r, y); c.quadraticCurveTo(x, y, x, y + r); c.quadraticCurveTo(x, y, x - r, y); c.quadraticCurveTo(x, y, x, y - r); c.fill();
}

/* Cada desenho recebe: c, m = { time, before, change, minute (com fração), t }, a = cor do tema */
const draw = {
  Saturno(c, m, a) {
    c.fillStyle = PEARL; text(c, m.time.slice(0, 2), 166, -220); text(c, m.time.slice(3), 166, 220);
    star(c, -76, -67, 14, a); star(c, 77, 60, 9, PEARL); dot(c, 32, -95, 3, PEARL); dot(c, -42, 91, 4, VIOLET);
    c.save(); c.rotate(-24 * PI / 180);
    const rings = fade(c, -112, 0, 112, 0, even(VIOLET, PEARL, a)), th = m.minute * PI / 30, moon = () => dot(c, 108 * cos(th), 24 * sin(th), 7, PEARL);
    c.lineCap = 'round'; c.strokeStyle = rings; c.lineWidth = 6; oval(c, 108, 24); c.stroke();
    if (sin(th) < 0) moon();
    dot(c, 0, 0, 66, ball(c, -25, -44, 114, [[0, PEARL], [.27, a], [.61, PINK], [.87, '#723cd5'], [1, '#241645']]));
    c.strokeStyle = 'rgba(43,18,64,.33)'; c.lineWidth = 12; oval(c, 107, 24, 53 * PI / 180, 127 * PI / 180); c.stroke();
    c.strokeStyle = rings; c.lineWidth = 6; oval(c, 108, 24, 0, PI); c.stroke();
    c.lineWidth = 1.5; oval(c, 116, 30, .09, 3.05); c.stroke();
    if (sin(th) >= 0) moon();
    c.restore();
  },
  Aurora(c, m, a) {
    c.strokeStyle = fade(c, -346, 0, 346, 0, [[0, 'rgba(107,95,255,0)'], [.16, VIOLET], [.39, '#347ffc'], [.65, AQUA], [.83, a], [1, 'rgba(255,168,170,0)']]);
    const sway = 20 * sin(m.minute * PI / 30) + 14 * sin(m.t / 2600), roll = 12 * sin(m.t / 3400);
    for (let i = 0; i <= 36; i++) {
      const t = i / 36; c.beginPath(); c.moveTo(-348, 108 - 152 * t);
      c.bezierCurveTo(-226, -260 + 348 * t + roll, -100, 126 - 74 * t, 0, 80 + 20 * t); c.bezierCurveTo(130, 20 + 142 * t, 218, -191 - sway + 190 * t, 348, 75 - 138 * t);
      c.lineWidth = i % 6 ? 1.35 : 2.4; c.globalAlpha = (215 - 120 * sin(PI * t)) / 255; c.stroke();
    }
    c.globalAlpha = 1; c.save(); c.translate(0, -17); c.scale(1, .52); dot(c, 0, 0, 267, ball(c, 0, 0, 267, [[0, '#000'], [.58, 'rgba(0,0,0,.91)'], [1, 'rgba(0,0,0,0)']])); c.restore();
    c.fillStyle = PEARL; text(c, m.time, 163, 0, -15);
  },
  Horizonte(c, m, a) {
    c.save(); c.translate(202, 0);
    const y = -16 + 10 * cos(m.minute * PI / 30);
    dot(c, 0, y, 98, ball(c, 0, y, 98, [[0, 'rgba(255,65,56,.73)'], [1, 'rgba(255,58,119,0)']]));
    c.save(); c.beginPath(); c.arc(0, y, 78, 0, TAU); c.clip();
    c.fillStyle = fade(c, 0, y - 77, 0, y + 60, even(a, '#ff8751', PINK, VIOLET)); c.fillRect(-80, y - 80, 160, 160);
    c.fillStyle = '#000'; for (let i = 0; i < 7; i++) c.fillRect(-79, y - 23 + i * 13, 158, 1 + i); c.restore();
    [['#7953aa', -120, 11, -86, -12, -37, 21, -11, 10, 31, 35, 87, -26, 129, 19], ['#462c78', -140, 31, -103, 2, -23, 42, 12, 26, 33, 33, 78, 6, 125, 24], ['#17152e', -142, 40, -117, 26, -51, 45, 33, 47, 96, 18, 118, 23]].forEach(([tint, ...p]) => {
      c.fillStyle = tint; c.beginPath(); c.moveTo(-163, 50); for (let i = 0; i < p.length; i += 2) c.lineTo(p[i], p[i + 1]); c.lineTo(145, 50); c.fill();
    });
    c.lineCap = 'round'; c.lineWidth = 4;
    for (let i = 0; i < 9; i++) {
      const w = i ? 77 - i * 8 : 136, x = i ? sin(i * 3.4 + m.t / 1500) * 15 : 0;
      c.strokeStyle = fade(c, x - w, 0, x + w, 0, even('rgba(42,64,175,0)', VIOLET, PINK, a, PINK, VIOLET, 'rgba(42,64,175,0)'));
      c.beginPath(); c.moveTo(x - w, 52 + i * 8); c.lineTo(x + w, 52.01 + i * 8); c.stroke();
    }
    c.restore(); c.fillStyle = PEARL; text(c, m.time, 145, -140);
  },
  Eclipse(c, m, a) {
    dot(c, 0, 0, 125, ball(c, 0, 0, 125, [[0, '#050311'], [.57, '#191029'], [.725, VIOLET], [.755, PEARL], [.776, a], [.839, 'rgba(251,95,89,.47)'], [1, 'rgba(236,70,101,0)']]));
    dot(c, -2, 5, 94, '#000');
    c.save(); c.rotate(-11 * PI / 180); c.lineWidth = 1.8;
    c.strokeStyle = fade(c, -337, 0, 337, 0, even('rgba(175,167,255,0)', 'rgba(175,167,255,.67)', 'rgba(71,60,159,.13)', 'rgba(255,211,144,.67)', 'rgba(255,211,144,0)')); oval(c, 325, 57); c.stroke();
    const th = m.minute * PI / 30 + m.t / 9000; dot(c, 302 * cos(th), 57 * sin(th), 6, a); c.restore();
    for (let i = 0; i < 68; i++) {
      const x = i * 137 % 662 - 331, y = i * i * 39 % 223 - 111;
      if (abs(x) > 214 || abs(y) > 69 && abs(x) > 107) { c.globalAlpha = .55 + .45 * sin(m.t / 700 + i * 2.1); dot(c, x, y, i % 4 ? 1.3 : 2.5, i % 3 ? 'rgba(227,221,255,.7)' : a); }
    }
    c.globalAlpha = 1; star(c, -257, -22, 16, PEARL); star(c, 252, 33, 13, a); star(c, 182, -88, 8, PEARL);
    c.fillStyle = fade(c, 0, -90, 0, 90, [[0, 'rgba(0,0,0,0)'], [.22, 'rgba(0,0,0,.94)'], [.78, 'rgba(0,0,0,.94)'], [1, 'rgba(0,0,0,0)']]); c.fillRect(-170, -90, 340, 180);
    c.fillStyle = PEARL; text(c, m.time, 154);
  },
  Prisma(c, m, a) {
    c.save(); c.transform(1, 0, -.12, 1, 0, 0); c.lineJoin = 'round';
    const s = fade(c, -229, 0, 213, 0, even(AQUA, VIOLET, PINK, a));
    for (let i = 5; i >= 0; i--) {
      const x = (i - 2.5) * (8 + 1.5 * sin(m.t / 1700)), y = (i - 2.5) * (9 + 1.5 * cos(m.t / 2100));
      if (i) { c.strokeStyle = s; c.lineWidth = 3.6; c.globalAlpha = 1 - .098 * i; text(c, m.time, 204, x, y, true); c.globalAlpha = 1; }
      c.fillStyle = i ? '#000' : PEARL; text(c, m.time, 204, x, y);
    }
    c.restore();
  },
  Fluido(c, m, a) {
    [0, 1, 3, 4].forEach((i, slot) => {
      const from = STROKES[m.before[i]], to = STROKES[m.time[i]], e = m.change < 1 ? settle(m.change * 1.3 - slot * .06) : 1;
      const x0 = (i - 2) * 152 + (i < 2 ? 1 : -1) * 152 * .28 - 50, off = m.t / 20 % 700;
      c.save(); c.translate(x0, -80); c.lineWidth = 19; c.lineCap = c.lineJoin = 'round';
      const g = c.createLinearGradient(-x0 - 1050 + off, -120, -x0 + 1050 + off, 240); even('#f1f0f7', a, '#f1f0f7', a, '#f1f0f7', a, '#f1f0f7').forEach(([p, t]) => g.addColorStop(p, t));
      c.strokeStyle = g; c.beginPath();
      to.forEach((p, k) => { const x = from[k][0] + (p[0] - from[k][0]) * e, y = from[k][1] + (p[1] - from[k][1]) * e; k ? c.lineTo(x, y) : c.moveTo(x, y); });
      c.stroke(); c.restore();
    });
    const b = 1 + .22 * exp(-(m.t % 1000) / 240); dot(c, 0, -30, 9.5 * b, a); dot(c, 0, 30, 9.5 * b, a);
  },
  Líquido(c, m, a, scale) {
    const w = 700 * scale | 0, hh = 250 * scale | 0, k = LAYER.getContext('2d');
    if (LAYER.width !== w || LAYER.height !== hh) { LAYER.width = w; LAYER.height = hh; }
    k.setTransform(scale, 0, 0, scale, w / 2, hh / 2); k.clearRect(-350, -125, 700, 250);
    k.globalCompositeOperation = 'source-over'; k.fillStyle = PEARL; text(k, m.time, 214, 0, 0, false, 800);
    k.globalCompositeOperation = 'source-in'; k.fillStyle = '#2a2b33'; k.fillRect(-350, -125, 700, 250);
    k.globalCompositeOperation = 'source-atop';
    const s = m.seconds / 60, y = 84 - 172 * (m.change < 1 ? 1 - glide(m.change) * (1 - s) : s), swell = 1 + (m.change < 1 ? 1.6 * sin(m.change * PI) : 0);
    [[-34, -7, .43], [52, 0, 1]].forEach(([v, lift, o]) => {
      k.globalAlpha = o; k.fillStyle = a; k.beginPath(); k.moveTo(-350, 130);
      for (let x = -350; x <= 350; x += 6) k.lineTo(x, y + lift + 11 * swell * sin((x - m.t / 1000 * v) / 240 * TAU));
      k.lineTo(350, 130); k.fill();
    });
    k.globalAlpha = 1; c.drawImage(LAYER, -350, -125, 700, 250);
  }
};
const LAYER = document.createElement('canvas');
/* Cada número é um traço só, com 72 pontos: assim um vira o outro. */
const STROKES = ['M50,0C88,0 100,40 100,80C100,120 88,160 50,160C12,160 0,120 0,80C0,40 12,0 50,0', 'M24,32L62,0L62,160', 'M6,44C6,14 26,0 50,0C78,0 96,18 96,46C96,78 60,104 4,160L100,160',
  'M8,20C18,6 32,0 50,0C76,0 92,16 92,40C92,64 74,76 46,76C78,76 98,92 98,118C98,144 78,160 50,160C28,160 12,152 2,136', 'M72,160L72,0L0,112L104,112', 'M90,0L20,0L12,70C24,60 36,57 50,57C80,57 98,78 98,108C98,140 78,160 48,160C28,160 12,152 2,138',
  'M84,12C74,4 64,0 52,0C18,0 2,36 2,92C2,136 20,160 50,160C80,160 98,138 98,110C98,80 80,62 52,62C26,62 6,80 3,104', 'M2,0L98,0L36,160', 'M50,76C22,76 8,58 8,38C8,14 26,0 50,0C74,0 92,14 92,38C92,58 78,76 50,76C18,76 2,94 2,118C2,144 22,160 50,160C78,160 98,144 98,118C98,94 82,76 50,76',
  'M97,56C94,80 74,98 48,98C20,98 2,80 2,50C2,22 20,0 50,0C80,0 98,26 98,70C98,124 82,160 48,160C36,160 26,156 16,148'].map(d => {
  const p = document.createElementNS('http://www.w3.org/2000/svg', 'path'); p.setAttribute('d', d); const n = p.getTotalLength();
  return Array.from({ length: 72 }, (_, k) => { const q = p.getPointAtLength(n * k / 71); return [q.x, q.y]; });
});

function paint(canvas, name, m, accent, still) {
  const w = canvas.clientWidth; if (!w) return;
  const d = min(devicePixelRatio || 1, 2), W = Math.round(w * d), H = Math.round(w * d * 250 / 700);
  if (canvas.width !== W || canvas.height !== H) { canvas.width = W; canvas.height = H; }
  const c = canvas.getContext('2d'), s = W / 700;
  c.setTransform(1, 0, 0, 1, 0, 0); c.clearRect(0, 0, W, H); c.setTransform(s * .97, 0, 0, s * .97, W / 2, H / 2); c.globalAlpha = 1;
  draw[name](c, m, accent, s);
}
window.Relogios = { names: Object.keys(draw), paint };
}
