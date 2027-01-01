// landing-fx.js — kit de efeitos sem dependências para landings em qualquer stack
// (Blade, ERB, Django, Astro, HTML; em Vue/Svelte chame initLandingFx(raiz) ao montar).
// Tudo é ativado por atributos data-*; o texto real fica no HTML e, com "reduzir movimento",
// cada efeito mostra direto o estado final. Equivalente aos componentes do kit React.
//
//   data-fx="words"            revela o texto palavra a palavra (data-fx-delay, data-fx-trigger="view")
//   data-fx="reveal"           fade + subida ao entrar na tela (data-fx-delay)
//   data-fx="stagger"          revela os filhos em sequência
//   data-annotate="circle"     marcação à mão: underline wavy doubleUnderline dottedUnderline line arrow
//                              highlight circle box bracket strikethrough crossOut
//                              (data-annotate-color="#e11d48", data-annotate-delay="0.6", data-annotate-width="2.5")
//   data-morph="a|b|c"         palavra rotativa (data-morph-interval="2600")
//   data-flip="Outra palavra"  troca letra a letra no hover/foco
//   data-count="12480"         contador (data-count-locale="pt-BR", data-count-prefix, data-count-suffix)
//   data-scramble              embaralha até formar o texto
//   data-fx="marquee"          faixa infinita (duplica os filhos)
//   data-fx="velocity"         faixa de texto que acelera com o scroll (data-fx-speed="3", negativo inverte)
//   data-fx="scroll-highlight" marca-texto que pinta conforme o scroll (data-highlight-color)
//   data-fx="tilt"             mockup que começa inclinado e se endireita ao rolar
//   data-fx="stack"            filhos viram cards empilhados no scroll
//   data-fx="tabs"             abas com avanço automático: filhos [data-tab] e [data-panel] (data-fx-interval)
//   data-fx="spotlight"        brilho que segue o mouse

const REDUCED = typeof matchMedia !== "undefined" && matchMedia("(prefers-reduced-motion: reduce)").matches;
const EASE = "cubic-bezier(0.22, 1, 0.36, 1)";

function onView(el, cb, margin = "-80px") {
  const io = new IntersectionObserver((entries) => {
    for (const e of entries) if (e.isIntersecting) { io.disconnect(); cb(); }
  }, { rootMargin: `0px 0px ${margin} 0px` });
  io.observe(el);
}
const num = (v, d) => (v == null || v === "" || isNaN(+v) ? d : +v);

/* ---------- texto revelado palavra a palavra ---------- */
function words(el) {
  const text = el.textContent.trim();
  el.setAttribute("aria-label", text);
  el.textContent = "";
  const delay = num(el.dataset.fxDelay, 0);
  const parts = text.split(/\s+/);
  const spans = parts.map((w, i) => {
    const mask = document.createElement("span");
    mask.className = "fx-mask";
    mask.setAttribute("aria-hidden", "true");
    const s = document.createElement("span");
    s.className = "fx-word";
    s.textContent = w + (i < parts.length - 1 ? " " : "");
    s.style.transitionDelay = `${delay + i * 0.06}s`;
    mask.appendChild(s);
    el.appendChild(mask);
    return s;
  });
  const go = () => requestAnimationFrame(() => spans.forEach((s) => s.classList.add("fx-in")));
  if (REDUCED) spans.forEach((s) => s.classList.add("fx-in"));
  else if (el.dataset.fxTrigger === "view") onView(el, go);
  else go();
}

/* ---------- reveal / stagger ---------- */
function reveal(el, delay = num(el.dataset.fxDelay, 0)) {
  if (REDUCED) return;
  el.classList.add("fx-reveal");
  el.style.transitionDelay = `${delay}s`;
  onView(el, () => el.classList.add("fx-in"));
}
function stagger(el) {
  [...el.children].forEach((c, i) => reveal(c, i * 0.08));
}

/* ---------- marcações à mão ---------- */
const MARKS = {
  underline:       ["under",  ["M2 11 C 25 8, 60 14, 98 9"]],
  wavy:            ["under",  ["M2 10 Q 8 3 14 10 T 26 10 T 38 10 T 50 10 T 62 10 T 74 10 T 86 10 T 98 10"]],
  doubleUnderline: ["under",  ["M2 7 C 30 5, 62 10, 98 6", "M5 15 C 35 12, 66 17, 95 13"]],
  dottedUnderline: ["under",  ["M2 10 L 98 10"]],
  line:            ["under",  ["M2 10 L 98 10"]],
  arrow:           ["under",  ["M2 11 C 30 9, 60 13, 92 10", "M84 4 L 95 10 L 85 17"]],
  strikethrough:   ["mid",    ["M2 11 C 30 8, 70 13, 98 9"]],
  circle:          ["around", ["M55 5 C 86 3, 99 28, 97 52 C 95 80, 70 97, 45 96 C 17 95, 2 74, 3 49 C 4 22, 26 4, 62 7"]],
  box:             ["around", ["M5 6 L 97 3 L 96 96 L 3 95 L 6 9"]],
  bracket:         ["around", ["M12 4 C 3 22, 3 78, 12 96", "M88 4 C 97 22, 97 78, 88 96"]],
  crossOut:        ["around", ["M6 12 L 94 88", "M94 14 L 8 86"]],
};
const SVGNS = "http://www.w3.org/2000/svg";
// escala o path normalizado (largura 100) para pixels reais: traço uniforme e desenho completo
const scalePath = (d, sx, sy) => { let i = 0; return d.replace(/-?\d*\.?\d+/g, (n) => (parseFloat(n) * (i++ % 2 === 0 ? sx : sy)).toFixed(2)); };

// colchetes: profundidade fixa a partir das bordas (em % da largura invadiria frases longas)
const bracketPath = (i, w, h) => { const k = Math.min(w * 0.12, h * 0.35), x0 = i === 0 ? k : w - k, x1 = i === 0 ? 0 : w;
  return `M${x0} ${h * 0.04} C ${x1} ${h * 0.22}, ${x1} ${h * 0.78}, ${x0} ${h * 0.96}`; };

function annotate(el) {
  const variant = el.dataset.annotate || "underline";
  const color = el.dataset.annotateColor || "currentColor";
  const delay = num(el.dataset.annotateDelay, 0);
  const width = num(el.dataset.annotateWidth, 2);
  const duration = 0.65;
  el.classList.add("fx-annotate");

  if (variant === "highlight") {
    const bg = document.createElement("span");
    bg.className = "fx-hl";
    bg.setAttribute("aria-hidden", "true");
    bg.style.background = color === "currentColor" ? "currentColor" : color;
    bg.style.transitionDelay = `${delay}s`;
    el.prepend(bg);
    if (REDUCED) bg.classList.add("fx-in"); else onView(el, () => bg.classList.add("fx-in"), "-60px");
    return;
  }
  const [area, paths] = MARKS[variant] || MARKS.underline;
  const box = document.createElement("span");
  box.className = `fx-mark fx-mark-${area}`;
  box.setAttribute("aria-hidden", "true");
  if (color !== "currentColor") box.style.color = color;
  el.appendChild(box);

  let drawn = false;
  const render = () => {
    const w = box.clientWidth, h = box.clientHeight;
    if (!w) return;
    const baseH = area === "around" ? 100 : 20;
    box.innerHTML = "";
    const svg = document.createElementNS(SVGNS, "svg");
    svg.setAttribute("width", w); svg.setAttribute("height", h);
    svg.setAttribute("viewBox", `0 0 ${w} ${h}`); svg.setAttribute("fill", "none");
    paths.forEach((d, i) => {
      const p = document.createElementNS(SVGNS, "path");
      p.setAttribute("d", variant === "bracket" ? bracketPath(i, w, h) : scalePath(d, w / 100, h / baseH));
      p.setAttribute("stroke", "currentColor");
      p.setAttribute("stroke-width", width);
      p.setAttribute("stroke-linecap", "round");
      p.setAttribute("stroke-linejoin", "round");
      svg.appendChild(p);
      if (variant === "dottedUnderline") {
        p.setAttribute("stroke-dasharray", `0.1 ${width * 3}`);
        if (!drawn && !REDUCED) { p.style.opacity = "0"; p.style.transition = `opacity ${duration}s ${delay}s`; }
        return;
      }
      if (drawn || REDUCED) return;
      const len = p.getTotalLength();
      p.style.strokeDasharray = `${len}`;
      p.style.strokeDashoffset = `${len}`;
      p.style.transition = `stroke-dashoffset ${duration}s cubic-bezier(0.65,0,0.35,1) ${delay + i * duration * 0.6}s`;
    });
    box.appendChild(svg);
  };
  render();
  new ResizeObserver(() => { if (drawn) render(); }).observe(box);
  const draw = () => {
    if (!box.firstChild) render();
    requestAnimationFrame(() => box.querySelectorAll("path").forEach((p) => { p.style.strokeDashoffset = "0"; p.style.opacity = "1"; }));
    drawn = true;
  };
  if (REDUCED) drawn = true; else onView(el, draw, "-60px");
}

/* ---------- palavra rotativa ---------- */
function morph(el) {
  const ws = el.dataset.morph.split("|").map((s) => s.trim()).filter(Boolean);
  el.classList.add("fx-morph");
  el.innerHTML = "";
  const sr = document.createElement("span"); sr.className = "fx-sr"; sr.textContent = ws.join(", "); el.appendChild(sr);
  ws.forEach((w) => { const g = document.createElement("span"); g.className = "fx-morph-ghost"; g.setAttribute("aria-hidden", "true"); g.textContent = w; el.appendChild(g); });
  const cur = document.createElement("span"); cur.className = "fx-morph-word"; cur.setAttribute("aria-hidden", "true"); cur.textContent = ws[0]; el.appendChild(cur);
  if (REDUCED || ws.length < 2) return;
  /* A nova entra enquanto a antiga sai: a linha nunca fica vazia. */
  let i = 0, now = cur;
  setInterval(() => {
    if (document.hidden) return;
    const old = now; i = (i + 1) % ws.length;
    now = old.cloneNode(); now.textContent = ws[i]; now.className = "fx-morph-word fx-enter"; el.appendChild(now);
    now.getBoundingClientRect(); now.classList.remove("fx-enter"); old.classList.add("fx-out"); setTimeout(() => old.remove(), 450);
  }, num(el.dataset.morphInterval, 2600));
}

/* ---------- troca letra a letra ---------- */
function flip(el) {
  const a = el.textContent.trim(), b = el.dataset.flip;
  const len = Math.max(a.length, b.length);
  el.setAttribute("aria-label", a);
  el.classList.add("fx-flip");
  if (!el.hasAttribute("tabindex") && !el.closest("a,button")) el.tabIndex = 0;
  el.innerHTML = "";
  for (let i = 0; i < len; i++) {
    const cell = document.createElement("span"); cell.className = "fx-flip-cell"; cell.setAttribute("aria-hidden", "true");
    cell.style.setProperty("--d", `${i * 0.025}s`);
    const x = document.createElement("span"); x.textContent = a[i] || " ";
    const y = document.createElement("span"); y.textContent = b[i] || " "; y.className = "fx-flip-to";
    cell.append(x, y); el.appendChild(cell);
  }
}

/* ---------- contador e scramble ---------- */
function count(el) {
  const to = num(el.dataset.count, 0), locale = el.dataset.countLocale || document.documentElement.lang || "pt-BR";
  const pre = el.dataset.countPrefix || "", suf = el.dataset.countSuffix || "";
  const fmt = (v) => pre + Math.round(v).toLocaleString(locale) + suf;
  el.style.fontVariantNumeric = "tabular-nums";
  el.setAttribute("aria-label", fmt(to));
  if (REDUCED) { el.textContent = fmt(to); return; }
  el.textContent = fmt(0);
  onView(el, () => {
    const t0 = performance.now(), dur = 1400;
    const step = (t) => { const k = Math.min(1, (t - t0) / dur); el.textContent = fmt(to * (1 - Math.pow(1 - k, 4))); if (k < 1) requestAnimationFrame(step); };
    requestAnimationFrame(step);
  });
}
function scramble(el) {
  const text = el.textContent, chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
  el.setAttribute("aria-label", text);
  if (REDUCED) return;
  onView(el, () => {
    let f = 0;
    const id = setInterval(() => {
      f++;
      el.textContent = [...text].map((c, i) => (c === " " || i < f / 3 ? c : chars[Math.floor(Math.random() * chars.length)])).join("");
      if (f / 3 >= text.length) { clearInterval(id); el.textContent = text; }
    }, 30);
  });
}

/* ---------- faixas ---------- */
function marquee(el) {
  const track = document.createElement("div"); track.className = "fx-marquee-track";
  const a = document.createElement("div"); a.className = "fx-marquee-copy";
  while (el.firstChild) a.appendChild(el.firstChild);
  const b = a.cloneNode(true); b.setAttribute("aria-hidden", "true");
  track.append(a, b); el.appendChild(track); el.classList.add("fx-marquee");
}
const velocityBands = [];
function velocity(el) {
  const text = el.textContent.trim();
  el.setAttribute("aria-label", text);
  el.classList.add("fx-velocity");
  el.innerHTML = "";
  const track = document.createElement("div"); track.className = "fx-velocity-track"; track.setAttribute("aria-hidden", "true");
  for (let i = 0; i < 4; i++) { const s = document.createElement("span"); s.textContent = text; track.appendChild(s); }
  el.appendChild(track);
  if (!REDUCED) velocityBands.push({ track, speed: num(el.dataset.fxSpeed, 3), x: 0, dir: 1 });
}
let lastY = typeof scrollY !== "undefined" ? scrollY : 0, boost = 0, lastT = 0;
function tickVelocity(t) {
  const dt = lastT ? Math.min(0.05, (t - lastT) / 1000) : 0; lastT = t;
  const dy = scrollY - lastY; lastY = scrollY;
  boost += (Math.min(6, Math.abs(dy) / 8) - boost) * 0.1;
  for (const b of velocityBands) {
    if (dy) b.dir = dy > 0 ? 1 : -1;
    b.x -= b.dir * b.speed * dt * (1 + boost);
    const w = ((b.x % 25) + 25) % 25; // percorre 1/4 da faixa (4 cópias) e repete
    b.track.style.transform = `translateX(${-25 - w}%)`;
  }
  if (velocityBands.length) requestAnimationFrame(tickVelocity);
}

/* ---------- efeitos ligados ao scroll ---------- */
const scrollers = [];
const progress = (el, startVh, endVh) => {
  const r = el.getBoundingClientRect(), vh = innerHeight;
  return Math.min(1, Math.max(0, (vh * startVh - r.top) / (vh * (startVh - endVh))));
};
function scrollHighlight(el) {
  el.classList.add("fx-shl");
  const bg = document.createElement("span"); bg.className = "fx-shl-bg"; bg.setAttribute("aria-hidden", "true");
  if (el.dataset.highlightColor) bg.style.background = el.dataset.highlightColor;
  el.prepend(bg);
  if (REDUCED) { bg.style.transform = "scaleX(1)"; return; }
  scrollers.push(() => { bg.style.transform = `scaleX(${progress(el, 0.85, 0.45)})`; });
}
function tilt(el) {
  el.classList.add("fx-tilt");
  const inner = el.firstElementChild;
  if (!inner || REDUCED) return;
  scrollers.push(() => {
    const k = progress(el, 1, 0.25);
    inner.style.transform = `rotateX(${18 * (1 - k)}deg) scale(${0.92 + 0.08 * k})`;
  });
}
function stack(el) {
  el.classList.add("fx-stack");
  const cards = [...el.children];
  cards.forEach((c, i) => {
    const wrap = document.createElement("div"); wrap.className = "fx-stack-slot";
    c.parentNode.insertBefore(wrap, c); wrap.appendChild(c);
    c.classList.add("fx-stack-card");
    c.style.top = `calc(12vh + ${i * 24}px)`;
  });
  if (REDUCED) return;
  scrollers.push(() => {
    const r = el.getBoundingClientRect(), total = el.offsetHeight - innerHeight;
    const p = Math.min(1, Math.max(0, -r.top / Math.max(1, total)));
    cards.forEach((c, i) => {
      const start = i / cards.length, k = Math.min(1, Math.max(0, (p - start) / (1 - start || 1)));
      c.style.transform = `scale(${1 - k * (cards.length - i - 1) * 0.04})`;
    });
  });
}
function runScrollers() { for (const f of scrollers) f(); }

/* ---------- abas automáticas ---------- */
function tabs(el) {
  const btns = [...el.querySelectorAll("[data-tab]")], panels = [...el.querySelectorAll("[data-panel]")];
  const interval = num(el.dataset.fxInterval, 6000);
  let active = 0, timer = 0, paused = REDUCED;
  el.style.setProperty("--fx-interval", `${interval}ms`);
  btns.forEach((b) => { b.setAttribute("role", "tab"); b.classList.add("fx-tab"); });
  panels.forEach((p) => p.classList.add("fx-panel"));
  const show = (i) => {
    active = i;
    btns.forEach((b, j) => { b.setAttribute("aria-selected", String(j === i)); b.classList.toggle("fx-running", j === i && !paused); });
    panels.forEach((p, j) => p.classList.toggle("fx-active", j === i));
    clearTimeout(timer);
    if (!paused) timer = setTimeout(() => show((active + 1) % panels.length), interval);
  };
  btns.forEach((b, i) => b.addEventListener("click", () => { paused = true; show(i); }));
  show(0);
}

/* ---------- spotlight ---------- */
function spotlight(el) {
  el.classList.add("fx-spotlight");
  el.addEventListener("pointermove", (e) => {
    const r = el.getBoundingClientRect();
    el.style.setProperty("--x", `${e.clientX - r.left}px`);
    el.style.setProperty("--y", `${e.clientY - r.top}px`);
  });
}

/* ---------- init ---------- */
const FX = { words, reveal, stagger, marquee, velocity, "scroll-highlight": scrollHighlight, tilt, stack, tabs, spotlight };

export function initLandingFx(root = document) {
  root.querySelectorAll("[data-fx]").forEach((el) => {
    if (el.dataset.fxReady) return; el.dataset.fxReady = "1";
    FX[el.dataset.fx]?.(el);
  });
  const once = (sel, fn) => root.querySelectorAll(sel).forEach((el) => { if (!el.dataset.fxReady) { el.dataset.fxReady = "1"; fn(el); } });
  once("[data-annotate]", annotate);
  once("[data-morph]", morph);
  once("[data-flip]", flip);
  once("[data-count]", count);
  once("[data-scramble]", scramble);
  // loops e listeners globais são registrados uma vez só, mesmo se init for chamado várias vezes
  if (velocityBands.length && !velocityRunning) { velocityRunning = true; requestAnimationFrame(tickVelocity); }
  if (scrollers.length && !scrollBound) {
    scrollBound = true;
    addEventListener("scroll", () => requestAnimationFrame(runScrollers), { passive: true });
    addEventListener("resize", runScrollers);
  }
  runScrollers();
}
let velocityRunning = false, scrollBound = false;

// Inicia sozinho na página inteira. Em SPAs (Vue, Svelte) chame initLandingFx(raiz) ao montar:
// elementos já iniciados são ignorados.
if (typeof document !== "undefined") {
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", () => initLandingFx());
  else initLandingFx();
}
