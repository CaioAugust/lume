/* Olhos: as duas formas da marca que viram o que o Lume está fazendo.
   Cada figura tem exatamente duas peças, uma por olho. Olhos.mount(host, 'olhos') → .to('timer') */
{
const NS = 'http://www.w3.org/2000/svg', N = 220, calm = matchMedia('(prefers-reduced-motion: reduce)');
const rr = (x, y, w, h, r) => `M${x + r} ${y}H${x + w - r}A${r} ${r} 0 0 1 ${x + w} ${y + r}V${y + h - r}A${r} ${r} 0 0 1 ${x + w - r} ${y + h}H${x + r}A${r} ${r} 0 0 1 ${x} ${y + h - r}V${y + r}A${r} ${r} 0 0 1 ${x + r} ${y}Z`;
const eyes = (x, y, k = 1) => [-1, 1].map(s => `<rect x="${x + s * 13 * k - 5 * k}" y="${y - 9 * k}" width="${10 * k}" height="${18 * k}" rx="${5 * k}"/>`).join('');
const smile = x => `M${x - 21} 12A21 25 0 0 1 ${x + 21} 12Q${x + 21} 19 ${x + 15} 19Q${x + 10} 19 ${x + 9} 13A9 12 0 0 0 ${x - 9} 13Q${x - 10} 19 ${x - 15} 19Q${x - 21} 19 ${x - 21} 12Z`;
const s = Math.sin, turn = (a, x, y) => `rotate(${a} ${x} ${y})`;
const body = Lume.Mascot().querySelector('.shape').getAttribute('d');
/* a, b: as peças. cut: recortes que aparecem na cor do fundo. live(t): o gesto de cada peça, em segundos. */
const FORMS = {
  olhos: { a: rr(-60, -36, 38, 72, 19), b: rr(22, -36, 38, 72, 19) },
  feliz: { a: smile(-41), b: smile(41), live: t => { const y = -Math.abs(s(t * 4)) * 6; return [`translate(0 ${y})`, `translate(0 ${y})`]; } },
  musica: { a: 'M-42 -40H-28V46A25 19.5 0 1 1 -42 28.5Z', b: 'M-42 -43Q-42 -50 -35 -51.6L47 -70Q56 -72 56 -63V27A25 19.5 0 1 1 42 9.5V-42.9L-42 -24Z', live: t => { const y = -Math.abs(s(t * 3.6)) * 9; return [`translate(0 ${y}) ${turn(s(t * 3.6) * 4, 0, 60)}`, `translate(0 ${y}) ${turn(s(t * 3.6) * 4, 0, 60)}`]; } },
  timer: { a: 'M-42 -70H42Q54 -70 50 -58L9 -8Q0 0 -9 -8L-50 -58Q-54 -70 -42 -70Z', b: 'M-42 70H42Q54 70 50 58L9 8Q0 0 -9 8L-50 58Q-54 70 -42 70Z',
    live: t => { const p = t % 2.6 / 2.6, k = p < .62 ? 0 : (p - .62) / .38, e = k * k * (3 - 2 * k); return [turn(180 * e, 0, 0), turn(180 * e, 0, 0)]; } },
  cronometro: { a: rr(-56, -44, 112, 112, 56), b: rr(-15, -74, 30, 19, 7), cut: '<rect x="-4.5" y="-28" width="9" height="46" rx="4.5"/>', live: t => [turn(t * 90, 0, 12), `translate(0 ${t % 1 < .12 ? 4 : 0})`] },
  alarme: { a: 'M-46 28Q-52 28 -51 20A51 54 0 0 1 51 20Q52 28 46 28Z', b: rr(-74, 40, 148, 17, 8.5), cut: eyes(0, 2, 1.35), live: t => [`translate(0 ${s(t * 1.8) * 6})`, ''] },
  lembrete: { a: 'M0 -66C32 -66 41 -38 43 -10C44 12 52 20 58 31Q62 42 51 42H-51Q-62 42 -58 31C-52 20 -44 12 -43 -10C-41 -38 -32 -66 0 -66Z', b: 'M-18 52H18Q17 71 0 71Q-17 71 -18 52Z',
    live: t => { const k = Math.max(0, 1 - t % 2.2 / 1.5), a = s(t * 17) * 13 * k; return [turn(a, 0, -66), `translate(${-a * .9} 0)`]; } },
  agente: { a: { d: body, at: 'translate(-94 60) scale(.68)' }, b: 'M34 -42L42 -50Q46 -54 50 -50L58 -41L79 -66Q83 -70 88 -66L91 -63Q95 -59 91 -54L64 -21Q58 -15 52 -21L34 -34Q30 -38 34 -42Z',
    cut: [-1, 1].map(k => `<rect x="${-35.5 + k * 19 - 9.2}" y="-34.5" width="18.4" height="35.4" rx="9.2"/>`).join(''),
    live: t => { const y = -Math.abs(s(t * 3)) * 5; return [`translate(0 ${y})`, turn(s(t * 3) * 7, 62, -40)]; } },
  tela: { a: rr(-82, -56, 164, 96, 18), b: rr(-34, 52, 68, 13, 6.5), cut: eyes(0, -9, 1.5), live: t => [`translate(0 ${s(t * 2) * 2})`, ''] },
  microfone: { a: rr(-23, -74, 46, 86, 23), b: 'M-46 -14Q-46 -20 -40 -20Q-34 -20 -34 -14A34 34 0 0 0 34 -14Q34 -20 40 -20Q46 -20 46 -14A46 46 0 0 1 6 31.5V54H20Q26 54 26 60Q26 66 20 66H-20Q-26 66 -26 60Q-26 54 -20 54H-6V31.5A46 46 0 0 1 -46 -14Z', live: t => [`translate(0 ${-Math.abs(s(t * 5) * s(t * 2.1)) * 8})`, ''] },
  falante: { a: 'M-66 -24H-38L-8 -52Q2 -58 2 -46V46Q2 58 -8 52L-38 24H-66Q-76 24 -76 14V-14Q-76 -24 -66 -24Z', b: 'M22 -40Q27 -46 33 -41A56 56 0 0 1 33 41Q27 46 22 40Q18 34 23 29A40 40 0 0 0 23 -29Q18 -34 22 -40Z', live: t => ['', `translate(${Math.abs(s(t * 4)) * 9} 0)`] },
  cadeado: { a: rr(-52, -12, 104, 82, 24), b: 'M-36 0V-32A36 36 0 0 1 36 -32V0H21V-32A21 21 0 0 0 -21 -32V0Z', cut: eyes(0, 28, 1.3), live: t => [`translate(0 ${s(t * 1.6) * 1.5})`, `translate(0 ${s(t * 1.6) * 1.5 - (t < .5 ? (0.5 - t) * 36 : 0)})`] }
};
const probe = document.createElementNS(NS, 'svg'); probe.style.cssText = 'position:absolute;width:0;height:0;overflow:hidden'; document.body.append(probe);
/* Pontos no mesmo sentido e a partir do topo, para uma forma escorrer para a outra sem torcer. */
function points(d) {
  const at = d.d && d.at; d = d.d || d;
  const g = document.createElementNS(NS, 'g'), p = document.createElementNS(NS, 'path'); p.setAttribute('d', d); if (at) p.setAttribute('transform', at); g.append(p); probe.append(g);
  const m = at && p.transform.baseVal.consolidate().matrix, L = p.getTotalLength(); let out = [];
  for (let i = 0; i < N; i++) { let q = p.getPointAtLength(L * i / N); if (m) q = q.matrixTransform(m); out.push([q.x, q.y]); }
  g.remove();
  const area = out.reduce((a, [x, y], i) => { const [u, v] = out[(i + 1) % N]; return a + x * v - u * y; }, 0); if (area < 0) out.reverse();
  const xs = out.map(q => q[0]), cx = (Math.min(...xs) + Math.max(...xs)) / 2; let first = 0, best = 1e9;
  out.forEach(([x, y], i) => { const k = y + Math.abs(x - cx) * .35; if (k < best) { best = k; first = i; } });
  return out.slice(first).concat(out.slice(0, first));
}
const cache = {}, shape = n => cache[n] ||= [points(FORMS[n].a), points(FORMS[n].b)];
const write = pts => 'M' + pts.map(p => p[0].toFixed(1) + ' ' + p[1].toFixed(1)).join('L') + 'Z';
/* Mola em forma fechada, a mesma ideia da pílula: passa um pouco do ponto e volta. */
const spring = t => t <= 0 ? 0 : 1 - Math.exp(-7.2 * t) * (Math.cos(10 * t) + .72 * Math.sin(10 * t));

function mount(host, start = 'olhos') {
  const svg = document.createElementNS(NS, 'svg'); svg.setAttribute('viewBox', '-110 -92 220 184'); svg.setAttribute('aria-hidden', 'true'); svg.classList.add('olhos');
  svg.innerHTML = '<g class="todo"><g><path/></g><g><path/></g><g class="cut"></g></g>'; host.append(svg);
  const [g1, g2, cut] = svg.querySelector('.todo').children, paths = [g1.firstChild, g2.firstChild], all = svg.querySelector('.todo');
  let name = start, now = shape(start).map(s => s.map(p => [...p])), from = now, t0 = -9, on = false, look = [0, 0], gaze = [0, 0], blink = 2, raf = 0;
  const live = (n, t) => calm.matches || !FORMS[n].live ? ['', ''] : FORMS[n].live(t);
  function draw(ms) {
    const T = ms / 1000, t = T - t0, to = shape(name), done = t > 1.4;
    paths.forEach((p, k) => {
      const e = done ? 1 : spring(t - k * .07);
      if (!done || p.name !== name) { now[k] = from[k].map(([x, y], i) => [x + (to[k][i][0] - x) * e, y + (to[k][i][1] - y) * e]); p.setAttribute('d', write(now[k])); p.name = done ? name : ''; }
    });
    const eyesOn = name === 'olhos';
    let lid = 1; if (eyesOn && !calm.matches) { if (T > blink + .16) blink = T + 1.8 + Math.random() * 3; if (T > blink) lid = Math.abs((T - blink) / .08 - 1) * .92 + .08; }
    look[0] += ((eyesOn ? gaze[0] : 0) - look[0]) * .12; look[1] += ((eyesOn ? gaze[1] : 0) - look[1]) * .12;
    const [a, b] = t > .35 ? live(name, t - .35) : ['', ''];
    g1.setAttribute('transform', a); g2.setAttribute('transform', b);
    const c = FORMS[name].cut; if (cut.name !== name) { cut.name = name; cut.innerHTML = c || ''; }
    cut.style.opacity = c ? Math.max(0, Math.min(1, (t - .3) * 6)) : 0; if (c) cut.setAttribute('transform', a);
    /* Ao trocar, encolhe e estica como o mascote quando pula. */
    const q = done || calm.matches ? 0 : Math.sin(Math.min(1, t / .45) * Math.PI) * .12;
    all.setAttribute('transform', `translate(${look[0] * 13} ${look[1] * 9}) scale(${1 + q} ${(1 - q) * lid})`);
  }
  const loop = ms => { raf = 0; if (!on) return; draw(ms); if (!calm.matches) raf = requestAnimationFrame(loop); };
  new IntersectionObserver(e => { on = e[e.length - 1].isIntersecting; if (on && !raf) raf = requestAnimationFrame(loop); }).observe(svg);
  addEventListener('pointermove', e => { if (!on) return; const r = svg.getBoundingClientRect(), x = e.clientX - r.left - r.width / 2, y = e.clientY - r.top - r.height / 2, d = Math.max(220, Math.hypot(x, y)); gaze = [x / d, y / d]; }, { passive: true });
  draw(performance.now());
  return { svg, get name() { return name; }, to(n) { if (n === name) return; from = now.map(s => s.map(p => [...p])); name = n; const ms = performance.now(); t0 = calm.matches ? -9 : ms / 1000; if (calm.matches) draw(ms); } };
}
window.Olhos = { mount, forms: Object.keys(FORMS) };
}
