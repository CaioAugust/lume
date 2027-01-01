/* Da forma ao nome: a rolagem leva um olho a virar pílula, a pílula a atender um pedido e a cor dela a virar o "m".
   Tudo é função do progresso p (0 a 1), então a cena anda para a frente e para trás com a página. */
{
const cena = document.getElementById('forma-unica'), palco = cena.querySelector('.fixo-cena'), svg = cena.querySelector('.tinta');
const calm = matchMedia('(prefers-reduced-motion: reduce)'), q = s => cena.querySelector(s);
const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v)), mix = (a, b, t) => a + (b - a) * t, range = (v, [a, b]) => clamp((v - a) / (b - a));
const inOut = t => t * t * (3 - 2 * t), out = t => 1 - (1 - t) ** 3, back = t => 1 + 2.4 * (t - 1) ** 3 + 1.4 * (t - 1) ** 2;
/* As batidas da cena. Mudar uma janela muda só aquele momento. */
const B = {
  abre: [.05, .13], olha: [.13, .22],            // os traços viram olhos e olham para os lados
  deita: [.21, .33], pula: [.22, .345],          // um olho se deita; o outro salta para dentro dele
  fala: [.35, .45], janela: [.47, .55],          // o pedido é escrito; a pílula abre
  conta: [.55, .69], treme: [.69, .73],          // o contorno esvazia com o tempo; chega a zero
  inunda: [.72, .785], recolhe: [.83, .9],       // a cor toma a tela e se recolhe no mascote
  acorda: [.895, .925], entra: [.925, .97]       // ele abre os olhos e entra no nome
};
const DITOS = [[-1, .075], [.095, .2], [.225, .335], [.355, .465], [.485, .705], [.765, .84], [.94, 2]];
const ditos = [...cena.querySelectorAll('.falas > *')], pedido = q('.pedido'), hora = q('.conta-hora'), letras = [];
for (const c of pedido.dataset.texto) { const i = document.createElement('i'); i.textContent = c; pedido.append(i); letras.push(i); }

const NS = 'http://www.w3.org/2000/svg', el = (tag, cls) => { const n = document.createElementNS(NS, tag); n.setAttribute('class', cls); svg.append(n); return n; };
const corpo = el('path', 'corpo'), trilho = el('path', 'trilho'), aro = el('path', 'aro'), bola = el('path', 'bola');
aro.setAttribute('pathLength', 1);

/* O nome de verdade, com o mascote que já sabe piscar e afundar no lugar do "m". */
const nome = Lume.Logo({ height: 100 }); nome.setAttribute('aria-hidden', 'true'); nome.removeAttribute('role'); q('.nome').append(nome);
const glifos = [...nome.querySelectorAll('.letter')], VB = [511, 160, -156], MEIO = 300, SOLO = 86;
const N = 180, corpoM = (() => {
  const p = document.createElementNS(NS, 'path'); p.setAttribute('d', nome.querySelector('.body').getAttribute('d')); svg.append(p);
  const L = p.getTotalLength(), pts = Array.from({ length: N }, (_, i) => { const a = p.getPointAtLength(L * i / N); return [a.x - SOLO, a.y + SOLO]; }); p.remove();
  if (pts.reduce((a, [x, y], i) => { const [u, v] = pts[(i + 1) % N]; return a + x * v - u * y; }, 0) < 0) pts.reverse();
  let k = 0, best = 1e9; pts.forEach(([x, y], i) => { const g = Math.abs(Math.atan2(x, -y)); if (g < best) { best = g; k = i; } });
  return pts.slice(k).concat(pts.slice(0, k)).map(([x, y]) => [x / SOLO, y / SOLO]);
})();
const roda = Array.from({ length: N }, (_, i) => { const a = i / N * Math.PI * 2; return [Math.sin(a), -Math.cos(a)]; });

/* Retângulo de cantos redondos que começa no topo, no meio, como o contorno da pílula no app. */
const caixa = (cx, cy, w, h, r) => { const x = cx - w / 2, y = cy - h / 2; r = Math.min(r, w / 2, h / 2);
  return `M${cx} ${y}H${x + w - r}A${r} ${r} 0 0 1 ${x + w} ${y + r}V${y + h - r}A${r} ${r} 0 0 1 ${x + w - r} ${y + h}H${x + r}A${r} ${r} 0 0 1 ${x} ${y + h - r}V${y + r}A${r} ${r} 0 0 1 ${x + r} ${y}Z`; };
let W = 0, H = 0, G = {};
function mede() {
  W = palco.clientWidth; H = palco.clientHeight; svg.setAttribute('viewBox', `0 0 ${W} ${H}`);
  const eh = Math.min(H * .38, W * .5), pw = Math.min(W - 40, 640), ph = clamp(pw * .15, 60, 88), jh = Math.min(H * .44, 340, pw * .72);
  const nw = Math.min(W * .74, 780, H * 1.15), k = nw / VB[0];
  G = { cx: W / 2, cy: H * .57, eh, ew: eh * .53, gap: eh * .48, pw, ph, jw: Math.min(pw, 560), jh, k, chao: H * .57 + 78 * k };
  Object.assign(nome.style, { width: nw + 'px', height: nw * VB[1] / VB[0] + 'px', left: (W - nw) / 2 + 'px', top: G.chao + VB[2] * k + 'px' });
  pedido.style.fontSize = clamp(ph * .32, 16, 26) + 'px'; hora.style.fontSize = Math.min(jh * .46, pw * .27) + 'px';
  pedido.style.top = hora.style.top = G.cy + 'px';
}
const mostra = (n, o) => { n.style.opacity = o.toFixed(3); n.style.visibility = o > .003 ? 'visible' : 'hidden'; };

function desenha(p, T) {
  const { cx, cy, eh, ew, gap, pw, ph, jw, jh, k, chao } = G, vivo = !calm.matches;
  const abre = back(range(p, B.abre)), o = range(p, B.olha), olhar = Math.sin(o * Math.PI * 2) * ew * .3 * (o < 1 ? 1 : 0);
  const deita = inOut(range(p, B.deita)), pula = range(p, B.pula), janela = back(range(p, B.janela)), jan = clamp(janela);
  const conta = range(p, B.conta), treme = range(p, B.treme), inunda = range(p, B.inunda), rec = range(p, B.recolhe);
  const altura = mix(ew * .15, eh, abre), larg = mix(ew * 1.12, ew, clamp(abre)), respiro = vivo && p < B.abre[0] ? Math.sin(T * 1.6) * 4 : 0;

  /* O olho esquerdo: deita, estica e abre como janela. */
  const tremor = treme > 0 && treme < 1 ? Math.sin(treme * Math.PI * 10) * 9 * (1 - treme) : 0;
  const w0 = mix(altura, pw, deita), h0 = mix(larg, ph, deita), voz = range(p, B.fala), pulso = voz > 0 && voz < 1 ? Math.abs(Math.sin(voz * 34)) : 0;
  const w = mix(w0, jw, janela), h = mix(h0, jh, janela), x = mix(cx - gap + olhar, cx, deita) + tremor, y = cy + respiro * (1 - deita);
  const d = caixa(x, y, w, h, mix(999, 44, jan)), giro = `rotate(${mix(-90, 0, deita).toFixed(2)} ${x} ${y})`;
  corpo.setAttribute('d', d); corpo.setAttribute('transform', giro);
  corpo.style.fill = `color-mix(in srgb, var(--card) ${(range(p, [.29, .34]) * 100).toFixed(1)}%, var(--accent))`;
  const contorno = range(p, [.3, .34]); corpo.style.opacity = rec > 0 ? 0 : 1;
  for (const n of [trilho, aro]) { n.setAttribute('d', d); n.setAttribute('transform', giro); n.style.opacity = rec > 0 ? 0 : contorno * (n === trilho ? .16 : 1); }
  aro.style.strokeWidth = 3 + pulso * 4; aro.style.strokeDasharray = `${conta >= 1 ? 0 : 1 - conta} 2`; if (conta >= 1) aro.style.opacity = 0;

  /* O olho direito: salta em arco, vira a bolinha que ouve, corre pelo contorno, inunda a tela e vira o "m". */
  if (p < B.recolhe[0]) {
    const lado = cx - pw / 2 + ph / 2, r = ph * .2, e = inOut(pula);
    let bx = mix(cx + gap + olhar, lado, e), by = cy + respiro - Math.sin(Math.PI * pula) * eh * .56, bw = mix(larg, r * 2, out(pula)), bh = mix(altura, r * 2, out(pula));
    if (pula >= 1) { bw = bh = r * 2 * (1 + pulso * .42); }
    if (jan > 0) { const t = inOut(range(p, B.janela)), L = aro.getTotalLength(), a = aro.getPointAtLength(L * (1 - conta) % L); bx = mix(lado, a.x, t); by = mix(cy, a.y, t); bw = bh = mix(r * 2, 22, t); }
    let R = 0;
    if (inunda > 0) { R = 11 * Math.pow(Math.hypot(W, H) / 11, inOut(inunda)); by = mix(by, cy, inunda); bx = mix(bx, cx, inunda); bw = bh = R * 2; }
    bola.setAttribute('d', caixa(bx, by, bw, bh, 1e5));
  } else {
    const e = inOut(rec), R = Math.exp(mix(Math.log(Math.hypot(W, H)), Math.log(SOLO * k), e)), f = inOut(range(rec, [.45, 1])), my = mix(cy, chao - SOLO * k, e);
    bola.setAttribute('d', 'M' + roda.map(([a, b], i) => (cx + mix(a, corpoM[i][0], f) * R).toFixed(1) + ' ' + (my + mix(b, corpoM[i][1], f) * R).toFixed(1)).join('L') + 'Z');
  }
  bola.style.opacity = rec >= 1 ? 0 : 1;

  /* O nome: o mascote acorda, dá um impulso e afunda entre as letras. */
  const acorda = range(p, B.acorda), entra = inOut(range(p, B.entra)), salto = Math.sin(Math.PI * range(p, B.entra));
  mostra(nome, rec >= 1 ? 1 : 0);
  nome.style.transform = `translateX(${((VB[0] / 2 - MEIO) * k * (1 - entra)).toFixed(2)}px)`;
  nome.pose({ sink: entra, lid: acorda, y: -salto * 26, squash: Math.sin(Math.PI * acorda) * .06, happy: acorda >= 1 && p < .965 });
  glifos.forEach((g, i) => { const t = back(range(p, [.925 + Math.abs(i - 1) * .008, .962 + Math.abs(i - 1) * .008])); g.setAttribute('transform', `translate(0 ${(1 - t) * 70})`); g.style.opacity = clamp(t * 1.4); });

  /* Palavras. */
  letras.forEach((l, i) => { l.style.opacity = voz * letras.length > i ? 1 : 0; });
  const some = range(p, [.465, .49]); mostra(pedido, p > B.fala[0] ? 1 - some : 0); pedido.style.transform = `translate(-50%, calc(-50% - ${some * 40}px))`;
  const s = Math.round(600 * (1 - conta)), txt = String(s / 60 | 0).padStart(2, '0') + ':' + String(s % 60).padStart(2, '0'); if (hora.textContent !== txt) hora.textContent = txt;
  const vem = out(range(p, [.5, .55])); mostra(hora, vem * (1 - range(p, [.728, .745]))); hora.style.transform = `translate(calc(-50% + ${tremor}px), -50%) scale(${mix(.8, 1, vem)})`;
  ditos.forEach((n, i) => { const [a, b] = DITOS[i], e = out(range(p, [a, a + .022])), f = range(p, [b - .016, b]); mostra(n, e * (1 - f)); n.style.transform = `translateY(${(1 - e) * 34 - f * 26}px)`; });
}

let at = -1, perto = false, raf = 0;
const alvo = () => { const r = cena.getBoundingClientRect(); return clamp(-r.top / Math.max(1, r.height - H)); };
const passo = ms => {
  raf = 0; const p = alvo(), antes = at;
  /* Um amortecimento curto alisa a rolagem em degraus; quem pediu menos movimento recebe a posição exata. */
  at = at < 0 || calm.matches ? p : Math.abs(p - at) < .0002 ? p : at + (p - at) * .24;
  if (at !== antes || at < B.abre[0]) desenha(at, ms / 1000);
  if (perto) raf = requestAnimationFrame(passo);
};
new IntersectionObserver(e => { perto = e[e.length - 1].isIntersecting; if (perto && !raf) raf = requestAnimationFrame(passo); }, { rootMargin: '30% 0px' }).observe(cena);
new ResizeObserver(() => { mede(); at = alvo(); desenha(at, 0); }).observe(palco);
}
