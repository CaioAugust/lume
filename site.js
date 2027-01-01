/* Site do Lume. Depende de lume.js (componentes), telas.js e relogios.js. */
{
const $ = id => document.getElementById(id), root = document.documentElement;
const { h, at, face, fit, make, now, big } = Telas, { icon } = Lume;
const calm = matchMedia('(prefers-reduced-motion: reduce)');
const wait = ms => new Promise(r => setTimeout(r, calm.matches ? 0 : ms));
const clamp = (x, a = 0, b = 1) => Math.min(b, Math.max(a, x)), mix = (a, b, t) => a + (b - a) * t;
const choose = (box, items, start, build, pick) => {
  const all = items.map(it => {
    const b = document.createElement('button'); b.type = 'button'; build(b, it);
    b.onclick = () => { all.forEach(o => o.setAttribute('aria-pressed', o === b)); pick(it, b); };
    b.setAttribute('aria-pressed', it === start); box.append(b); return b;
  });
  return all;
};
/* Só trabalha quando está à vista. */
const seen = (node, f, margin = '0px') => new IntersectionObserver(e => f(e[e.length - 1].isIntersecting), { rootMargin: margin }).observe(node);

const li = (tag, cls, ...k) => { const n = document.createElement(tag); if (cls) n.className = cls; n.append(...k); return n; };

/* ---------- Cor e rostos ---------- */
const NAMES = Object.fromEntries(Lume.themes), ORDER = ['Coral', 'Laranja', 'Mel', 'Limão', 'Verde', 'Menta', 'Turquesa', 'Azul', 'Céu', 'Lavanda', 'Lilás', 'Rosa', 'Branco'];
let accent = NAMES.Lavanda;
function paintAll(hex) {
  accent = hex; Lume.applyTheme(root, hex);
  document.querySelector('meta[name=theme-color]').content = Lume.palette(hex).background;
  waveInk = hex; drawFaces();
}
/* A cor nova se espalha a partir do toque. */
function spill(hex, from) {
  if (!document.startViewTransition || calm.matches) return paintAll(hex);
  const r = from.getBoundingClientRect(), x = r.left + r.width / 2, y = r.top + r.height / 2, far = Math.hypot(Math.max(x, innerWidth - x), Math.max(y, innerHeight - y));
  root.classList.add('onda');
  const v = document.startViewTransition(() => paintAll(hex));
  v.ready.then(() => root.animate({ clipPath: [`circle(0 at ${x}px ${y}px)`, `circle(${far}px at ${x}px ${y}px)`] }, { duration: 720, easing: 'cubic-bezier(.45, 0, .2, 1)', pseudoElement: '::view-transition-new(root)' })).catch(() => {});
  v.finished.finally(() => root.classList.remove('onda'));
}
/* Um avatar que só começa a existir quando chega perto da tela. */
function mascot(bot, o = {}) {
  const n = h('bot'), eye = new IntersectionObserver(e => { if (e[e.length - 1].isIntersecting) { eye.disconnect(); n.m = Motor.mount(n, { bot, scene: n.want || 'REST', props: false, ...o }); } }, { rootMargin: '160px' });
  eye.observe(n); return n;
}
const play = (n, scene) => { n.want = scene; n.m?.play(scene); };

/* ---------- Topo ---------- */
/* O nome vivo: o m é o mascote com os pés escondidos. Ele pisca, olha o mouse, espia e pula para fora do nome. */
const GESTURES = {
  pula: [[0, {}], [.14, { squash: .2 }], [.36, { sink: 0, y: -34, squash: -.1, happy: 1 }], [.56, { sink: 0, squash: .14, happy: 1 }], [.7, { sink: 0, happy: 1 }], [1.15, { sink: 0, happy: 1 }], [1.3, { sink: 0, squash: .1 }], [1.62, { squash: .1 }], [1.8, {}]],
  espia: [[0, {}], [.3, { sink: 0, dx: -13, lean: -5 }], [1, { sink: 0, dx: -13, lean: -5 }], [1.35, { sink: 0, dx: 13, lean: 5 }], [2.05, { sink: 0, dx: 13, lean: 5 }], [2.4, {}]],
  cochila: [[0, {}], [.5, { lid: .45, squash: .04 }], [1, { lid: 0, squash: .1 }], [2.2, { lid: 0, squash: .06 }], [2.3, { lid: 1.1, squash: -.08, y: -8 }], [2.6, {}]]
};
function alive(svg, host) {
  const glyphs = [...svg.querySelectorAll('.letter')], hero = svg.querySelector('.hero'), base = { sink: 1, squash: 0, lean: 0, y: 0, dx: 0, lid: 1, happy: 0 };
  let act = null, t0 = 0, look = 0, to = 0, blink = -1, raf = 0, on = false, tilt = 0, tiltTo = 0;
  glyphs.forEach(g => g.classList.add('pe'));
  const tick = ms => {
    raf = 0; const T = ms / 1000; let p = { ...base };
    if (act) {
      const t = T - t0, k = act.findIndex(f => f[0] > t);
      if (k < 1) { if (k < 0) act = null; }
      else { const [a, A] = act[k - 1], [b, B] = act[k], x = (t - a) / (b - a), e = x * x * (3 - 2 * x); for (const n in base) p[n] = mix(A[n] ?? base[n], B[n] ?? base[n], e); p.happy = p.happy > .5; }
    }
    look += (to - look) * .16; tilt += (tiltTo - tilt) * .14; tiltTo *= .9; p.dx += look; p.lean += tilt;
    if (blink > 0) { const x = (T - blink) / .17; if (x >= 1) blink = -1; else p.lid *= Math.abs(x * 2 - 1); }
    svg.pose(p);
    if (on && (act || blink > 0 || Math.abs(to - look) > .1 || Math.abs(tilt) > .05)) wake();
  };
  const wake = () => { if (!raf && !calm.matches) raf = requestAnimationFrame(tick); };
  const hop = (g, i = 0) => calm.matches || g.animate([{ translate: '0 0', scale: '1 1' }, { translate: '0 0', scale: '1.06 .88', offset: .2 }, { translate: '0 -20px', scale: '.96 1.05', offset: .5 }, { translate: '0 0', scale: '1.05 .93', offset: .8 }, { translate: '0 0', scale: '1 1' }], { duration: 600, delay: i * 80, easing: 'ease-in-out' });
  const play_ = n => { if (act || calm.matches) return; act = GESTURES[n]; t0 = performance.now() / 1000; wake(); };
  /* As letras fazem uma onda e o m sai no meio dela. */
  const cheer = () => { if (act || calm.matches) return; hop(glyphs[0]); hop(glyphs[1], 1); setTimeout(() => play_('pula'), 110); glyphs.slice(2).forEach(g => hop(g, 4)); };
  seen(svg, v => { on = v; if (v) wake(); });
  addEventListener('pointermove', e => { if (!on) return; const r = hero.getBoundingClientRect(); to = clamp((e.clientX - r.left - r.width / 2) / 380, -1, 1) * 13; wake(); }, { passive: true });
  host.addEventListener('pointerenter', cheer); host.addEventListener('focus', cheer);
  const nod = () => { if (on && !document.hidden) { blink = performance.now() / 1000; wake(); } setTimeout(nod, 2400 + Math.random() * 3000); }; setTimeout(nod, 1500);
  let turn = 0; const idle = () => { if (on && !document.hidden) play_(['espia', 'pula', 'cochila'][turn++ % 3]); setTimeout(idle, 9000 + Math.random() * 5000); }; setTimeout(idle, 7000);
  return { cheer, lean(v) { tiltTo = clamp(v, -5, 5); if (on) wake(); } };
}
const topMark = Lume.Logo({ height: 30 }); $('logo').append(topMark); const topLife = alive(topMark, $('logo'));
/* Rolou, ele se inclina com o embalo da página. */
{ let y = scrollY; addEventListener('scroll', () => { const d = scrollY - y; y = scrollY; topLife.lean(d * .35); }, { passive: true }); }
$('burger').onclick = () => { const on = $('bar').classList.toggle('open'); $('burger').setAttribute('aria-expanded', on); };
$('nav').onclick = () => { $('bar').classList.remove('open'); $('burger').setAttribute('aria-expanded', false); };

/* ---------- Abertura: o nome acorda e vai para o lugar dele no topo ---------- */
if (root.classList.contains('abrindo')) {
  const box = $('abre'); let out = false;
  const leave = () => {
    if (out) return; out = true; try { sessionStorage.lume = 1; } catch {}
    const name = Lume.Logo({ height: 30 }), to = $('logo').firstChild.getBoundingClientRect(), svg = boot.getBoundingClientRect(), k = svg.width / 480;
    /* O nome parado do boot e o do topo são o mesmo desenho: só muda a escala. */
    const w = 511 * .62 * k, x = svg.left + 81.59 * k, y = svg.top + (186 - 156 * .62) * k;
    name.style.cssText = `position:fixed;left:0;top:0;height:${to.height}px;width:${to.width}px;max-width:none;transform-origin:0 0`; box.append(name); boot.remove();
    root.classList.add('abriu');
    /* A página nunca fica presa atrás da abertura, mesmo que o navegador atrase a animação. */
    let ended = false; const end = () => { if (ended) return; ended = true; root.classList.remove('abrindo', 'abriu'); box.remove(); setTimeout(topLife.cheer, 250); };
    setTimeout(end, 1100);
    name.animate([{ transform: `translate(${x}px, ${y}px) scale(${w / to.width})` }, { transform: `translate(${to.left}px, ${to.top}px)` }], { duration: 760, easing: 'cubic-bezier(.6, 0, .1, 1)', fill: 'forwards' })
      .finished.then(end, end);
  };
  const boot = Lume.Boot({ loops: 0, fps: 48, onEnd: leave }); box.append(boot);
  for (const e of ['pointerdown', 'wheel', 'keydown', 'touchmove']) addEventListener(e, leave, { once: true, passive: true });
  setTimeout(leave, 5000);
}

/* ---------- Demonstração: o motor da pílula, igual ao do app ---------- */
const ASKS = [['weather', 'Que tempo faz agora?'], ['timer', 'Timer de nove minutos para o macarrão'], ['music', 'Toque Fim de tarde'], ['reminder', 'Me lembre de ligar para a Ana amanhã'], ['tasks', 'Quais são as minhas tarefas?'], ['alarm', 'Me acorde às seis e meia'], ['volume', 'Volume em cinquenta por cento'], ['ring', 'Ver um timer tocar']];
const APPS = { 'Relógio': 'Alarme', Agenda: 'Agenda', 'Música': 'Música', Tempo: 'Tempo', Aplicativos: 'Aplicativos', 'Aparência': null, Ajustes: null, 'o teclado': 'Conversa' };
const stage = Lume.Stage($('stage'), {
  onApp(name) {
    if (name === 'Aparência') return window.lenis.scrollTo('#seu');
    const it = APPS[name]; if (!it) return;
    stage.cancel(); const over = h('over', make[it]()); over.addEventListener('click', e => { e.stopPropagation(); if (e.target.closest('.back, [aria-label=Aplicativos]')) over.remove(); });
    stage.stage.querySelector('.over')?.remove(); stage.stage.append(over);
  }
});
const askKeys = choose($('asks'), ASKS, null, (b, [, t]) => { b.textContent = t; }, ([id], b) => {
  played = true; stage.stage.querySelector('.over')?.remove();
  id === 'ring' ? (stage.almost(), stage.acts.timer.left = 3) : stage.ask(id);
  b.scrollIntoView({ block: 'nearest', inline: 'center', behavior: calm.matches ? 'auto' : 'smooth' });
});
let played = false;
/* O rosto do palco faz o que a pílula está fazendo, como no app. */
let asleep = !calm.matches;
stage.face.replaceChildren(); const actor = Motor.mount(stage.face, { scene: asleep ? 'SLEEP' : 'REST' });
/* Ele acorda, se espreguiça e atende ao primeiro pedido. */
setTimeout(() => { asleep = false; actor.play('REST'); actor.gesture('STRETCH'); }, 1100);
let greeted = false;
seen($('stage'), on => { if (on && !greeted) { greeted = true; setTimeout(() => { if (!played && stage.mode === 'idle') { played = true; askKeys[1].setAttribute('aria-pressed', true); stage.ask('timer'); } }, 3000); } });
const DOING = { weather: 'CLOUD', tasks: 'LIST', timer: 'TIMER', music: 'MUSIC', alarm: 'ALARM', reminder: 'REMINDER', volume: 'VOLUME', time: 'REST', miss: 'CONFUSED', long: 'THINK' };
function doing() {
  const { mode, acts: a, window: w } = stage;
  if (asleep) return 'SLEEP';
  if (mode === 'ring') return 'RING';
  if (mode === 'speech') return stage.thinking ? 'THINK' : 'LISTEN';
  if (mode === 'window' && w) return DOING[w.id] || 'REST';
  if (a.timer?.on && a.timer.left < 10) return 'SOON';
  return a.music?.on ? 'MUSIC' : a.timer?.on ? 'TIMER' : 'REST';
}
setInterval(() => { actor.play(doing()); actor.voice = stage.mode === 'speech' && !stage.thinking ? stage.heardLevel : 0; }, 90);
/* ---------- A ideia: os olhos viram as peças do aparelho ---------- */
const figure = Olhos.mount($('figura')), words = [...$('frase').querySelectorAll('.letras > span')], IDEA = ['olhos', 'olhos', 'tela', 'microfone', 'falante', 'olhos'];
function idea() {
  const r = $('ideia').getBoundingClientRect(), p = clamp(-r.top / (r.height - innerHeight)), i = calm.matches ? 5 : Math.min(5, Math.floor(p * 6.4));
  figure.to(p > .97 && !calm.matches ? 'feliz' : IDEA[i]); words.forEach((w, n) => w.classList.toggle('dita', n < i));
}

/* ---------- A pílula e as ações ao vivo ---------- */
const LIVES = [
  ['music', 'musica', 'Música', 'O contorno segue a faixa', 'Pausar, pular, curtir'],
  ['timer', 'timer', 'Timer', 'O contorno esvazia', '+1 min, pausar, excluir'],
  ['watch', 'cronometro', 'Cronômetro', 'Uma volta por minuto', 'Pausar, zerar'],
  ['alarm', 'alarme', 'Alarme', 'A próxima hora à vista', 'Desfazer'],
  ['reminder', 'lembrete', 'Lembrete', 'O que lembrar e quando', 'Desfazer'],
  ['agent', 'agente', 'Agente', 'A luz corre enquanto trabalha', 'Responder, parar']
];
const shapeOf = Object.fromEntries(LIVES.map(([id, f]) => [id, f])), shape2 = Olhos.mount($('forma'));
const isle = Lume.Stage($('palquinho'), { onState(s) { const id = s.mode === 'window' ? s.window?.id : s.order()[0]; shape2.to(shapeOf[id] || 'olhos'); } });
isle.shortcuts(false);
let isleOn = false, tour = 0;
const rest = ms => new Promise(r => { let left = ms, last = performance.now(); const id = setInterval(() => { const t = performance.now(); if (isleOn) left -= t - last; last = t; if (left <= 0) { clearInterval(id); r(); } }, 60); });
async function showLive(i, mine) {
  const id = LIVES[i][0]; liveKeys.forEach((b, n) => b.setAttribute('aria-pressed', n === i));
  if (isle.mode !== 'idle') isle.close();
  isle.toggleActivity(id, true); await rest(1900); if (mine !== tour) return;
  isle.show({ id, key: 'win-' + id, created: id === 'alarm' || id === 'reminder' || id === 'timer' }, 60000); await rest(3400); if (mine !== tour) return;
  isle.close(); await rest(900);
}
/* Passeia sozinha pelas seis; um toque escolhe uma e para o passeio. */
async function walk() {
  const mine = ++tour;
  while (mine === tour) {
    for (let i = 0; i < LIVES.length; i++) { await showLive(i, mine); if (mine !== tour) return; }
    await rest(2200); if (mine !== tour) return;
    isle.acts = {}; isle.pick = null; isle.layout(); await rest(1600);
  }
}
const liveKeys = choose($('vivas'), LIVES, null, (b, [, , name, ring, acts]) => b.append(li('b', '', name), li('span', '', ring), li('em', '', acts)), it => { showLive(LIVES.indexOf(it), ++tour); });
$('palquinho').addEventListener('pointerdown', () => { tour++; });
let walked = false;
seen($('palquinho'), on => { isleOn = on; if (on && !walked) { walked = true; if (calm.matches) { ['music', 'timer', 'agent'].forEach(id => isle.toggleActivity(id, true)); } else walk(); } }, '-20% 0px');
$('toca').append(Lume.Ringing({ title: 'Macarrão' })); $('toca').inert = true;

/* ---------- Aparelhos ---------- */
const KINDS = [
  { id: 'velho', name: 'Celular antigo', ratio: 16 / 9, side: 40, edge: 13, r: 5, round: 32, mood: 'DROWSY', move: 'YAWN', text: 'Bateria cansada e canto trincado não atrapalham. Na tomada, ele volta a ser útil.' },
  { id: 'tablet', name: 'Tablet parado', ratio: 1.5, side: 22, edge: 22, r: 8, round: 28, mood: 'HAPPY', move: 'PERK', text: 'Tela grande para ler o timer e a receita do outro lado da cozinha.' },
  { id: 'novo', name: 'Celular novo', ratio: 2.1, side: 7, edge: 7, r: 32, round: 39, mood: 'PROUD', move: 'HOP', text: 'Onde ele rende mais: tela melhor, microfone melhor e respostas mais rápidas.' },
  { id: 'painel', name: 'Painel próprio', ratio: 2, side: 15, edge: 15, r: 10, round: 22, mood: 'WINK', move: 'NOD', text: 'Montou um painel com Android? O Lume abre junto e vira a tela inicial dele.' }
];
let kind = KINDS[0], touched = false;
const front = h('tela'), look = face('DROWSY', { playful: true }), clockUi = h('clock lm-num', now()); front.append(h('aura'), look, clockUi, h('lm-chip body-strong', 'Diga “Ei, Lume”')); $('screen').prepend(front);
function shape_() {
  const box = $('bancada'), W = box.clientWidth, H = box.clientHeight, k = W < 480 ? .6 : 1, w = Math.min(W - 2 * kind.side * k, (H * .8 - 2 * kind.edge * k) * kind.ratio), t = w / kind.ratio;
  const d = $('shell').style, n = $('screen').style; d.width = w + 2 * kind.side * k + 'px'; d.height = t + 2 * kind.edge * k + 'px'; d.borderRadius = kind.round * k + 'px';
  n.inset = `${kind.edge * k}px ${kind.side * k}px`; n.borderRadius = kind.r * k + 'px';
  front.style.height = 960 / kind.ratio + 'px'; front.style.transform = `scale(${w / 960})`; look.style.top = (960 / kind.ratio - 300) / 2 + 'px';
}
function setKind(k, i) {
  kind = k; $('bancada').dataset.kind = k.id; shape_(); look.m.play(k.mood); look.m.gesture(k.move);
  kindKeys.forEach((b, n) => b.setAttribute('aria-pressed', n === i));
}
const kindKeys = choose($('kinds'), KINDS, kind, (b, k) => b.append(li('b', '', k.name), li('span', '', k.text)), k => { touched = true; $('kinds').classList.add('parado'); setKind(k, KINDS.indexOf(k)); });
$('bancada').dataset.kind = kind.id; new ResizeObserver(shape_).observe($('bancada'));
let fitsOn = false; seen($('bancada'), on => { fitsOn = on; $('kinds').classList.toggle('anda', on); }, '-15% 0px');
/* Troca quando a barra do item termina de encher. */
$('kinds').addEventListener('animationend', e => { if (e.animationName === 'enche' && !touched) { const i = (KINDS.indexOf(kind) + 1) % KINDS.length; setKind(KINDS[i], i); } });

/* ---------- Um dia com o Lume: a rolagem é o relógio ---------- */
const DAY = [
  { at: 390, sun: [8, 70], moon: [-10, 120], act: 'RING', icon: 'alarm', pill: 'Bom dia', say: 'Ele acorda você na hora marcada. Se precisar, dá para adiar nove minutos.', sky: ['#33295c', '#c9685f'], cloud: .25 },
  { at: 435, sun: [13, 42], moon: [-10, 120], act: 'SPEAK', icon: 'wb_cloudy', pill: 'Chuva às 15:00', say: 'Enquanto o café passa, conta como vai ser o dia e avisa da chuva.', sky: ['#2c5796', '#8fb4dc'], cloud: .4 },
  { at: 730, sun: [19, 22], moon: [-10, 120], act: 'TIMER', icon: 'timer', pill: 'Macarrão, 9 minutos', say: 'Com as mãos na massa, é só pedir um timer.', sky: ['#1f5fae', '#6ea9df'], cloud: .2 },
  { at: 900, sun: [82, 24], moon: [-10, 120], act: 'RAIN', icon: 'wb_cloudy', pill: 'Está chovendo', say: 'A chuva veio, como ele disse. O guarda-chuva é dele.', sky: ['#2b3444', '#5b6b80'], cloud: 1, rain: 1 },
  { at: 1115, sun: [91, 68], moon: [-10, 120], act: 'MUSIC', icon: 'music', pill: 'Fim de tarde', say: 'No fim da tarde, música. Ele dança junto.', sky: ['#4a2a63', '#e0785a'], cloud: .35 },
  { at: 1265, sun: [104, 120], moon: [14, 34], act: 'LIST', icon: 'check_circle_outline', pill: 'Tudo feito', say: 'Antes de deitar, mostra o que ficou para amanhã.', sky: ['#17163a', '#3d3470'], cloud: .15, star: .6 },
  { at: 1410, sun: [104, 120], moon: [84, 20], act: 'SLEEP', icon: 'bedtime', pill: 'Alarme às 06:30', say: 'De noite a tela escurece e ele dorme. Basta chamar.', sky: ['#07070f', '#16142c'], cloud: 0, star: 1 }
];
const rgb = c => [1, 3, 5].map(i => parseInt(c.slice(i, i + 2), 16)), blend = (a, b, t) => { const x = rgb(a), y = rgb(b); return `rgb(${x.map((v, i) => Math.round(mix(v, y[i], t))).join(' ')})`; };
const desk = h('tela'), dayFace = face('RING'), dayTime = h('clock lm-num'), dayPill = h('dpill body-strong'); desk.append(h('aura'), dayFace, dayTime, dayPill); $('mesa').append(fit(desk));
const DUR = 1 / DAY.length, dia = $('dia'), ceu = $('ceu'); let dayAt = -1, air = { cloud: 0, rain: 0, star: 0 }, dayOn = false;
DAY.forEach((d, i) => { const b = document.createElement('button'), l = document.createElement('li'); b.type = 'button'; b.textContent = String(Math.floor(d.at / 60)).padStart(2, '0') + ':' + String(d.at % 60).padStart(2, '0'); b.onclick = () => window.lenis.scrollTo(dia.offsetTop + (dia.offsetHeight - innerHeight) * (i + .3) * DUR); l.append(b); $('horas').append(l); });
seen(dia, on => { dayOn = on; });
function day() {
  const r = dia.getBoundingClientRect(); if (r.bottom < 0 || r.top > innerHeight) return;
  const x = clamp(-r.top / (r.height - innerHeight)) * DAY.length, i = Math.min(DAY.length - 1, Math.floor(x)), next = DAY[Math.min(i + 1, DAY.length - 1)], d = DAY[i];
  const k = clamp((x - i - .6) / .4), t = k * k * (3 - 2 * k), min = Math.round(mix(d.at, next.at, t)), near = t > .5 ? Math.min(i + 1, DAY.length - 1) : i;
  dayTime.textContent = String(Math.floor(min / 60)).padStart(2, '0') + ':' + String(min % 60).padStart(2, '0');
  ceu.style.setProperty('--alto', blend(d.sky[0], next.sky[0], t)); ceu.style.setProperty('--baixo', blend(d.sky[1], next.sky[1], t));
  for (const n of ['cloud', 'rain', 'star']) air[n] = mix(d[n] || 0, next[n] || 0, t);
  /* O sol e a lua descansam ao lado do título e só cruzam por trás dele de um momento para o outro. */
  const put = (n, a, b, o) => { n.style.cssText = `left:${mix(a[0], b[0], t)}%;top:${mix(a[1], b[1], t) - 16 * Math.sin(t * Math.PI) * (a[1] < 50 && b[1] < 50)}%;opacity:${o}`; };
  const [sun, moon] = ceu.querySelectorAll('.astro'); put(sun, d.sun, next.sun, 1 - .75 * air.rain); put(moon, d.moon, next.moon, 1);
  if (near !== dayAt) {
    dayAt = near; const now = DAY[near]; $('dito').textContent = now.say; dayFace.m.play(now.act); dayPill.replaceChildren(icon(now.icon), now.pill);
    if (!calm.matches) { $('dito').animate([{ opacity: 0, transform: 'translateY(14px)' }, { opacity: 1, transform: 'none' }], { duration: 380, easing: 'cubic-bezier(.2, .8, .3, 1)' }); dayPill.animate([{ transform: 'translateX(-50%) scale(.7)', opacity: 0 }, { transform: 'translateX(-50%) scale(1)', opacity: 1 }], { duration: 420, easing: 'cubic-bezier(.3, 1.4, .5, 1)' }); }
    [...$('horas').children].forEach((l, n) => l.firstChild.setAttribute('aria-current', n === near ? 'time' : 'false'));
  }
}
const drops = Array.from({ length: 130 }, () => [Math.random(), Math.random(), .6 + Math.random() * .7]), dots = Array.from({ length: 90 }, () => [Math.random(), Math.random() * .62, .5 + Math.random() * 1.3, Math.random() * 6]);
const puffs = [[.12, .2, 1.1, 9], [.48, .3, .75, 14], [.8, .16, 1.3, 11], [.3, .42, .6, 17]];
function weather(t) {
  const c = $('tempo'), W = c.clientWidth, H = c.clientHeight; if (!W) return; if (c.width !== W || c.height !== H) { c.width = W; c.height = H; }
  const g = c.getContext('2d'); g.clearRect(0, 0, W, H); g.fillStyle = '#fff';
  if (air.star > .01) for (const [x, y, r, p] of dots) { g.globalAlpha = air.star * (.35 + .55 * Math.abs(Math.sin(t / 1400 + p))); g.beginPath(); g.arc(x * W, y * H, r, 0, 7); g.fill(); }
  if (air.cloud > .01) for (const [x, y, s, v] of puffs) { const u = Math.max(46, W * .055) * s, cx = ((x + t / 1000 / (v * 22)) % 1.3 - .15) * W, cy = y * H; g.globalAlpha = .34 * air.cloud; g.beginPath(); for (const [a, b, r] of [[-1.1, .1, .55], [-.35, -.2, .8], [.5, -.05, .65], [1.15, .18, .47]]) { g.moveTo(cx + a * u + r * u, cy + b * u); g.arc(cx + a * u, cy + b * u, r * u, 0, 7); } g.fill('nonzero'); }
  if (air.rain > .01) { g.globalAlpha = .5 * air.rain; g.strokeStyle = '#cfe3ff'; g.lineWidth = 1.6; g.beginPath(); for (const [x, y, v] of drops) { const yy = (y + t / 1000 * v * 1.25) % 1.1 * H, xx = ((x - yy / H * .06) % 1 + 1) % 1 * W; g.moveTo(xx, yy); g.lineTo(xx - 3 * v, yy + 20 * v); } g.stroke(); }
  g.globalAlpha = 1;
}

/* ---------- Personalizar ---------- */
const CAST = [['lume', 'Só o olhar'], ['corpo', 'Lume'], ['cat', 'Gato'], ['bunny', 'Coelho'], ['ghost', 'Fantasma'], ['mug', 'Caneca'], ['cloud', 'Nuvem'], ['rocket', 'Foguete'], ['dog', 'Cachorro'], ['star', 'Estrela'], ['sprout', 'Broto'], ['duck', 'Pato'], ['lightbulb', 'Lâmpada'], ['witch-hat', 'Chapéu'], ['bull', 'Vaca'], ['controller', 'Controle'], ['egg', 'Ovo'], ['book', 'Livro'], ['brain', 'Cérebro'], ['camera', 'Câmera'], ['palette', 'Paleta'], ['watering-can', 'Regador'], ['barbell', 'Halter'], ['magnifier', 'Lupa'], ['paint-brush', 'Pincel'], ['shield', 'Escudo'], ['chat', 'Conversa'], ['circle', 'Círculo'], ['square', 'Quadrado']];
const MOODS = Object.entries(Motor.moods);
let who = CAST[0], shape = 'oval', mood = MOODS[0];
const set = h('tela'), doll = h('boneco'); set.append(h('aura'), doll); $('preview').append(fit(set));
const star = Motor.mount(doll, { playful: true });
const act = () => shapeKeys.forEach(b => { b.disabled = who[0] !== 'lume' && who[0] !== 'corpo'; });
const COLORS = ORDER.map(n => [n, NAMES[n]]);
choose($('dots'), COLORS, COLORS.find(c => c[1] === accent), (b, [n, c]) => { b.setAttribute('aria-label', n); b.title = n; const i = document.createElement('i'); i.style.setProperty('--c', c); b.append(i); }, ([, c], b) => { spill(c, b); star.gesture('PERK'); });
const SHAPES = ['oval', 'redondo', 'quadrado', 'fino'];
const shapeKeys = choose($('shapes'), SHAPES, shape, (b, s) => { b.textContent = s[0].toUpperCase() + s.slice(1); }, s => { shape = s; star.look(s); });
choose($('moods'), MOODS, mood, (b, m) => { b.textContent = m[1]; }, m => { mood = m; star.play(m[0]); });
choose($('cast'), CAST, who, (b, [id, name]) => {
  const n = mascot(id); if (id === 'lume') n.classList.add('olhos'); b.append(n, name); b.addEventListener('pointerenter', () => n.m?.gesture('HOP'));
}, w => { who = w; star.swap(w[0]); act(); });
act();

/* ---------- Relógios ---------- */
const sleepy = face('SLEEP'); $('clockface').append(sleepy);
let style = 'Saturno', shift = 0, turned = -1e9, before = null, shown = null;
const minutes = () => { const d = new Date(Date.now() + shift * 6e4); return d; };
const hhmm = d => String(d.getHours()).padStart(2, '0') + ':' + String(d.getMinutes()).padStart(2, '0');
function moment(t) {
  const d = minutes(), time = hhmm(d);
  if (time !== shown) { before = shown || time; if (shown) turned = t; shown = time; }
  const change = calm.matches ? 1 : clamp((t - turned) / 1150), s = d.getSeconds() + d.getMilliseconds() / 1000, e = change * change * (3 - 2 * change);
  return { time, before, change, seconds: s, minute: d.getMinutes() + s / 60 - (change < 1 ? (1 - e) : 0), t: calm.matches ? 0 : t };
}
const faceKeys = choose($('faces'), Relogios.names, style, (b, n) => { b.append(document.createElement('canvas'), n); }, n => { style = n; Relogios.paint($('clock'), n, moment(performance.now()), accent); });
function drawFaces() { const m = { ...moment(performance.now()), change: 1, seconds: 34 }; faceKeys.forEach((b, i) => Relogios.paint(b.firstChild, Relogios.names[i], m, accent)); Relogios.paint($('clock'), style, moment(performance.now()), accent); }
$('turn').onclick = () => { shift++; sleepy.m.play('WOW'); clearTimeout(sleepy.t); sleepy.t = setTimeout(() => { sleepy.m.play('DROWSY'); sleepy.t = setTimeout(() => sleepy.m.play('SLEEP'), 3600); }, 1500); setTimeout(drawFaces, 1200); };
let clockOn = false; seen($('clock'), on => { clockOn = on; });
document.fonts.load('480 40px Manrope').then(drawFaces); new ResizeObserver(drawFaces).observe($('clock'));

/* ---------- Agentes ---------- */
const TEAM = [
  { name: 'Casa', bot: 'mug', acts: ['LIST', 'THINK', 'LIST', 'REMINDER'], c: NAMES.Mel, ask: 'Planeje o jantar de sexta', steps: ['Olhou a agenda e as listas', 'Escolheu um cardápio simples', 'Colocou os ingredientes nas compras', 'Criou um lembrete para as 18:30'], out: 'Macarrão ao molho de tomate, para duas pessoas.', hours: [['18:30', 'Separar os ingredientes e ferver a água'], ['18:45', 'Refogar alho e tomate'], ['19:00', 'Cozinhar a massa'], ['19:15', 'Servir']] },
  { name: 'Pesquisador', bot: 'magnifier', acts: ['THINK', 'NEWS', 'LIST'], c: NAMES.Azul, ask: 'Que tipo de cafeteira combina comigo?', steps: ['Procurou na web', 'Abriu as páginas que decidem', 'Comparou os três tipos'], out: 'Para uma casa com duas pessoas, a de filtro resolve melhor.', opts: [['Filtro', 'Faz várias xícaras de uma vez e é fácil de limpar.', 1], ['Prensa francesa', 'Café encorpado, sem energia elétrica. Pede moagem grossa.'], ['Cápsula', 'A mais rápida, com o maior custo por xícara.']] },
  { name: 'Resumo do dia', bot: 'book', acts: ['LIST', 'CLOUD', 'NEWS'], c: NAMES.Rosa, ask: 'Como vai ser o meu dia?', steps: ['Olhou a agenda', 'Consultou o clima', 'Leu as manchetes'], out: 'Manhã cheia, tarde livre e chuva no fim do dia.', hours: [['09:00', 'Reunião da equipe'], ['11:30', 'Dentista'], ['17:00', 'Pode chover. Leve o guarda-chuva'], ['20:00', 'Ligar para a Ana']] },
  { name: 'Viagem', bot: 'rocket', acts: ['SUN', 'THINK', 'LIST'], c: NAMES.Turquesa, ask: 'O que levar para um fim de semana na praia', steps: ['Viu a previsão do destino', 'Montou a mala para dois dias', 'Criou o checklist “Praia”'], out: 'Sol nos dois dias. A mala cabe numa mochila.', nums: ['Protetor solar e chapéu', 'Duas trocas de roupa leve', 'Toalha e chinelo', 'Carregador e documentos'] },
  { name: 'Estudos', bot: 'brain', acts: ['THINK', 'WATCH', 'LIST'], c: NAMES.Lilás, ask: 'Explique juros compostos com um exemplo', steps: ['Separou a ideia principal', 'Fez a conta', 'Conferiu o resultado'], out: 'É juro que também rende juro. Com R$ 100 a 10% ao mês:', nums: ['Primeiro mês: R$ 110,00', 'Segundo mês: R$ 121,00, porque os 10% são sobre 110', 'Terceiro mês: R$ 133,10'] },
  { name: 'Bem-estar', bot: 'barbell', acts: ['LIST', 'TIMER'], c: NAMES.Verde, ask: 'Me ajude a alongar todo dia', steps: ['Montou um alongamento de 5 minutos', 'Escolheu um horário livre'], allow: ['Posso criar a rotina “Alongar”, todo dia às 18:00?', 'Pronto. Às 18:00 eu chamo você.', 'Tudo bem, não criei a rotina. O alongamento é este:'], nums: ['Pescoço, 30 segundos de cada lado', 'Ombros e braços, 1 minuto', 'Costas, 1 minuto', 'Pernas, 1 minuto de cada lado'] }
];
let turn = 0, worked = false;
function outcome(a, head) {
  const list = li('ul');
  (a.hours || []).forEach(([t, x]) => list.append(li('li', '', li('b', '', t), x)));
  (a.nums || []).forEach((x, i) => { const n = li('b', '', String(i + 1)); n.style.minWidth = '20px'; list.append(li('li', '', n, x)); });
  (a.opts || []).forEach(([n, x, best]) => list.append(li('li', 'opt' + (best ? ' best' : ''), li('b', '', n), x, ...(best ? [li('br'), li('em', '', 'Melhor escolha')] : []))));
  return li('div', 'outc', li('p', '', head || a.out), list);
}
async function work(a) {
  const mine = ++turn, job = $('job'); Lume.applyTheme(job, a.c);
  const steps = li('ol', 'steps'), worker = mascot(a.bot, { color: a.c, scene: 'LISTEN', props: true }), busy = h('busy', worker); busy.insertAdjacentHTML('beforeend', '<svg viewBox="0 0 190 190"><circle cx="95" cy="95" r="91"/></svg>');
  const right = li('div', 'wait', busy);
  job.replaceChildren(li('div', '', li('small', '', 'Você pediu'), li('p', 'ask-t', a.ask), steps), right);
  const done = () => steps.querySelectorAll('.now').forEach(n => { n.classList.remove('now'); n.firstChild.replaceChildren(icon('done')); });
  const card = o => { right.replaceWith(o); const n = mascot(a.bot, { color: a.c, scene: 'CHEER', props: true }); n.classList.add('orgulho'); o.append(n); setTimeout(() => play(n, a.allow && o.querySelector('.yesno') ? 'CURIOUS' : 'HAPPY'), 2600); };
  for (const [i, s] of a.steps.entries()) { await wait(i ? 1500 : 850); if (mine !== turn) return; done(); play(worker, a.acts[i] || 'THINK'); steps.append(li('li', 'now', li('span', 'bead', icon('schedule')), s)); }
  await wait(1500); if (mine !== turn) return; done();
  if (!a.allow) return card(outcome(a));
  const answer = i => () => { const o = outcome(a, a.allow[i]); q.replaceWith(o); };
  const q = li('div', 'outc', li('small', '', 'Posso fazer isto?'), li('p', 'ask-t', a.allow[0]), li('div', 'yesno', Lume.Button({ text: 'Sim', onClick: answer(1) }), Lume.Button({ text: 'Não', kind: 'raised', onClick: answer(2) })));
  card(q);
}
choose($('team'), TEAM, TEAM[0], (b, a) => { b.style.setProperty('--c', a.c); const n = mascot(a.bot, { color: a.c }); b.append(n, a.name); b.addEventListener('pointerenter', () => n.m?.gesture('HOP')); }, a => { worked = true; work(a); });
seen($('job'), on => { if (on && !worked) { worked = true; work(TEAM[0]); } }, '-20% 0px');

/* ---------- Celular e Lume Device ---------- */
const phoneFace = face(), talk = h('ph-talk'), send = h('', icon('mic'));
$('phone').append(h('', h('ph-top', phoneFace), talk, (() => { const n = h('ph-in'); n.innerHTML = '<span>Peça ao Lume</span><span></span>'; n.lastChild.append(icon('mic')); return n; })(), h('ph-nav', ...['chat_bubble_outline', 'check_circle_outline', 'music', 'devices', 'settings'].map(i => icon(i)))));
const farSet = h('tela'), farFace = face(), farTime = h('clock lm-num', now()); farTime.style.cssText = 'position:absolute;left:24px;top:16px';
farSet.append(h('aura'), farFace, farTime); $('far').append(fit(farSet));
let pairRun = 0, pill = null;
/* O pedido sai do celular, faz um arco e cai na tela do Lume Device. */
async function fly() {
  if (calm.matches) return;
  const duo = document.querySelector('.duo'), o = duo.getBoundingClientRect(), a = $('phone').getBoundingClientRect(), b = $('far').getBoundingClientRect(), dot = h('voo', icon('timer')); duo.append(dot);
  const x0 = a.right - o.left - 70, y0 = a.top - o.top + a.height * .62, x1 = b.left - o.left + b.width / 2, y1 = b.top - o.top + b.height * .7, up = Math.min(y0, y1) - 170;
  const path = Array.from({ length: 21 }, (_, i) => { const t = i / 20, m = 1 - t; return { transform: `translate(${m * m * x0 + 2 * m * t * (x0 + x1) / 2 + t * t * x1}px, ${m * m * y0 + 2 * m * t * up + t * t * y1}px) scale(${t < .15 ? .3 + t * 4.6 : 1 - .3 * t})` }; });
  await dot.animate(path, { duration: 820, easing: 'cubic-bezier(.45, 0, .55, 1)' }).finished.catch(() => {}); dot.remove();
}
async function pairUp() {
  const mine = ++pairRun, go = async ms => { await wait(ms); return mine === pairRun; };
  talk.replaceChildren(); pill?.remove(); pill = null; farFace.m.play('REST'); phoneFace.m.play('REST');
  if (!await go(700)) return; talk.append(Lume.Message({ text: 'Timer de 5 minutos', me: true })); phoneFace.m.play('THINK');
  if (!await go(900)) return; talk.append(Lume.Message({ text: 'Pedi para o Lume Device.' })); phoneFace.m.play('WINK'); farFace.m.actor.goal = [-1, .2];
  await fly(); if (mine !== pairRun) return; farFace.m.actor.goal = [0, 0]; farFace.m.play('TIMER'); farFace.m.gesture('STARTLE');
  pill = Lume.LivePill({ activity: 'timer', data: { title: 'Do celular', total: 300, left: 300 } });
  pill.style.cssText += ';position:absolute;left:50%;top:auto;bottom:24px;translate:-50% 0;animation:lm-in .4s cubic-bezier(.3,1.4,.5,1)'; pill.querySelectorAll('button').forEach(b => { b.tabIndex = -1; }); farSet.append(pill);
  if (!await go(1800)) return; phoneFace.m.play('REST');
}
$('again').onclick = pairUp; let paired = false;
seen($('phone'), on => { if (on && !paired) { paired = true; pairUp(); } }, '-25% 0px');

/* ---------- Por dentro ---------- */
/* Código de enfeite, sem conteúdo: só o desenho de um QR. */
{ let seed = 7; const rnd = () => (seed = seed * 16807 % 2147483647) / 2147483647, eye = (x, y) => `<path d="M${x} ${y}h7v7h-7z M${x + 1} ${y + 1}v5h5v-5z M${x + 2} ${y + 2}h3v3h-3z" fill-rule="evenodd"/>`; let d = '';
  for (let y = 0; y < 21; y++) for (let x = 0; x < 21; x++) if (!((x < 8 && y < 8) || (x > 12 && y < 8) || (x < 8 && y > 12)) && rnd() > .52) d += `M${x} ${y}h1v1h-1z`;
  $('qr').innerHTML = eye(0, 0) + eye(14, 0) + eye(0, 14) + `<path d="${d}"/>`; }
/* Barras de som passam; dentro da janela de 1,6 s elas acendem. */
let waveOn = false; seen($('onda'), on => { waveOn = on; });
function wave(t) {
  const c = $('onda'), W = c.clientWidth, H = c.clientHeight, d = Math.min(2, devicePixelRatio); if (!W) return; if (c.width !== Math.round(W * d)) { c.width = Math.round(W * d); c.height = Math.round(H * d); }
  const g = c.getContext('2d'); g.setTransform(d, 0, 0, d, 0, 0); g.clearRect(0, 0, W, H);
  const gap = 9, n = Math.ceil(W / gap) + 1, off = t / 1000 * 46, from = W * .36, to = W * .64; let voice = 0;
  for (let i = 0; i < n; i++) {
    const k = i + Math.floor(off / gap), x = i * gap - off % gap, word = Math.max(0, Math.sin(k * .115)) ** 3, v = .06 + word * (.35 + .6 * Math.abs(Math.sin(k * 1.7) * Math.cos(k * .63))), on = x > from && x < to;
    if (on) voice = Math.max(voice, v); g.globalAlpha = on ? 1 : .22; g.fillStyle = on ? waveInk : '#fff'; const tall = Math.max(3, v * H * .8); g.beginPath(); g.roundRect(x, (H - tall) / 2, 3.5, tall, 2); g.fill();
  }
  $('janela').classList.toggle('ouviu', voice > .6);
}
let waveInk = '#c8b5ff';

/* ---------- Telas ---------- */
for (const p of $('views').children) p.append(h('device', fit(make[p.dataset.tela]())));

/* ---------- Datas e emoções ---------- */
const feels = face('HAPPY', { playful: true }); $('sente').append(feels);
{ let on = false, n = 0; const days = [...$('festas').children], MOOD = ['HAPPY', 'LOVE', 'CURIOUS', 'WINK', 'PROUD']; days[0].className = 'on'; seen($('sente').closest('.bento'), v => { on = v; });
  setInterval(() => { if (!on || calm.matches || document.hidden) return; n++; days.forEach((d, i) => { d.className = i === n % days.length ? 'on' : ''; }); feels.m.play(MOOD[n % MOOD.length]); }, 2600); }

/* ---------- Fim ---------- */
const CREW = [['ghost', 'Branco', 'WINK'], ['mug', 'Coral', 'HAPPY'], ['cat', 'Mel', 'CURIOUS'], ['corpo', null, 'CHEER'], ['rocket', 'Turquesa', 'WOW'], ['bunny', 'Rosa', 'LOVE'], ['sprout', 'Verde', 'PROUD']].map(([id, c, m], i) => { const n = mascot(id, { ...(c && { color: NAMES[c] }), scene: m, props: m === 'CHEER' || m === 'LOVE' }); n.style.setProperty('--i', i); $('turma').append(n); return n; });
$('turma').onclick = () => CREW.forEach((n, i) => setTimeout(() => n.m?.gesture(['HOP', 'POKE', 'DIZZY'][i % 3]), i * 70));
/* O nome no rodapé é o mesmo, gigante: comemora quando aparece. */
const last_ = Lume.Logo({ height: 200 }); $('foot').append(last_); const lastLife = alive(last_, $('foot'));
{ let up = false; seen(last_, on => { if (on && !up) { up = true; setTimeout(lastLife.cheer, 200); } }, '-12% 0px'); }

/* ---------- Privacidade: os olhos se fecham num cadeado ---------- */
const safe = Olhos.mount($('cofre')); seen($('cofre'), on => { setTimeout(() => safe.to(on ? 'cadeado' : 'olhos'), on ? 700 : 0); }, '-15% 0px');

/* ---------- Rolagem ---------- */
const links = [...$('nav').children], marks = links.map(a => document.querySelector(a.hash));
function read() {
  const H = innerHeight; day(); idea(); $('bar').classList.toggle('solta', scrollY > 12);
  let on = -1; marks.forEach((m, i) => { if (m.getBoundingClientRect().top < H * .4) on = i; });
  links.forEach((a, i) => a.setAttribute('aria-current', i === on));
  const r = $('turma').getBoundingClientRect(); $('turma').style.setProperty('--sobe', calm.matches ? 1 : clamp((H - r.top) / (r.height * .9)));
}
let due = false;
addEventListener('scroll', () => { if (!due) { due = true; requestAnimationFrame(() => { due = false; read(); }); } }, { passive: true });
addEventListener('resize', read); read();

/* Um laço só para o que se move sem parar, e apenas à vista. */
let last = 0;
function loop(t) {
  requestAnimationFrame(loop);
  if (document.hidden || calm.matches) return;
  if (dayOn) weather(t);
  if (waveOn) wave(t);
  if (clockOn && t - last > 32) { last = t; Relogios.paint($('clock'), style, moment(t), accent); }
}
if (calm.matches) wave(9000);
requestAnimationFrame(loop);
setInterval(() => { clockUi.textContent = farTime.textContent = now(); }, 5000);
}
