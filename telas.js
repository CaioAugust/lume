/* Telas do app em 960 × 480, montadas com os componentes do design system. window.Telas */
{
const { icon, IconButton, Button, SideMenu, Row, Message, Tabs, Slider, Switch } = Lume;
const h = (cls, ...kids) => { const n = document.createElement('div'); n.className = cls; n.append(...kids.filter(Boolean)); return n; };
const at = (n, x, y, w, hh) => { n.style.cssText += `;position:absolute;left:${x}px;top:${y}px;` + (w ? `width:${w}px;` : '') + (hh ? `height:${hh}px;` : ''); return n; };
const two = n => String(n).padStart(2, '0');
const now = () => { const d = new Date(); return two(d.getHours()) + ':' + two(d.getMinutes()); };

/* O rosto do app, movido pelo mesmo motor. */
function face(scene = 'REST', o = {}) { const f = h('lm-face'); f.m = Motor.mount(f, { scene, ...o }); return f; }
function small(scale, x, y, cls) { const f = face(cls); f.style.cssText = `left:${x}px;top:${y}px;transform:scale(${scale});transform-origin:0 0`; return f; }

function page(title, ...kids) {
  const back = IconButton({ icon: 'arrow_back', label: 'Voltar' }); back.classList.add('back');
  return h('tela', at(back, 24, 12), at(h('headline tl', title), 96, 12, 0, 56), at(IconButton({ icon: 'dashboard', label: 'Aplicativos' }), 880, 12), ...kids);
}
function side(app, title, items, value, ...kids) {
  const n = page(app, at(SideMenu({ items, value }), 24, 84), at(h('title tl', title), 288, 12, 0, 56), ...kids);
  return n;
}
const row = (y, o) => at(Row(o), 288, y, 648);

const make = {
  Tempo: () => side('Tempo', 'São Paulo', [{ id: 'a', icon: 'wb_sunny', text: 'Agora' }, { id: 'b', icon: 'wb_cloudy', text: 'Próximos dias' }], 'Agora',
    at(h('box', at(h('number', '26°'), 22, 14), at(big('wb_cloudy', 72), 200, 28), at(h('body-strong', 'Parcialmente nublado'), 24, 112), at(h('support dim', 'Sensação 30° · Umidade 62%'), 24, 138), small(.42, 400, 14), at(h('body-strong', 'Máx 29° · Mín 19°'), 440, 138, 184)), 288, 84, 648, 180),
    ...[['15h', 'wb_sunny', 28], ['16h', 'wb_sunny', 28], ['17h', 'wb_cloudy', 27], ['18h', 'wb_twilight', 25], ['19h', 'bedtime', 23], ['20h', 'bedtime', 22]].map(([t, i, d], k) =>
      at(h('box hour', h('support dim', t), big(i, 36), h('body-strong', d + '°')), 288 + k * 110, 276, 98, 144)),
    at(h('support dim mid', 'Atualizado agora há pouco'), 288, 432, 648)),
  Agenda: () => side('Agenda', 'Tarefas', [{ id: 'l', icon: 'notifications_none', text: 'Lembretes' }, { id: 't', icon: 'check_circle_outline', text: 'Tarefas' }, { id: 'c', icon: 'shopping_cart', text: 'Compras' }, { id: 'k', icon: 'done', text: 'Checklists' }], 'Tarefas',
    ...['Organizar a mesa', 'Enviar o relatório', 'Caminhar no parque', 'Lavar o carro'].map((t, i) => row(92 + i * 88, { title: t, done: i === 3 }))),
  Alarme: () => page('Editar alarme',
    at(h('box', step(96, '06', 'Horas'), step(246, '30', 'Minutos')), 24, 84, 340, 372),
    at(Row({ title: 'Nome', sub: 'Academia' }), 384, 84, 552), at(Row({ title: 'Data', sub: 'Segunda a sexta' }), 384, 172, 552),
    at(h('lm-row', h('', h('body-strong', 'Repetir'), h('support', 'Toca nos dias escolhidos')), Switch({ on: true, label: 'Repetir' })), 384, 260, 552),
    at(Button({ text: 'Salvar', size: 'l' }), 384, 384, 552)),
  Conversa: () => page('Conversa', small(.52, 24, 118), at(IconButton({ icon: 'keyboard', label: 'Digitar' }), 60, 376), at(IconButton({ icon: 'mic', label: 'Falar', kind: 'primary', size: 'l' }), 140, 368),
    at(h('talk', Message({ text: 'Por que o céu é azul?', me: true }), Message({ text: 'A luz do sol tem todas as cores. O ar espalha mais o azul, e ele chega aos seus olhos vindo de todos os lados.' }), Message({ text: 'E por que fica laranja no fim da tarde?', me: true }), Message({ text: 'A luz atravessa mais ar. O azul se perde no caminho e sobra o laranja.' })), 312, 84, 624, 384)),
  Automações: () => page('Automações', at(Button({ text: 'Criar automação' }), 652, 12),
    ...[['Bom dia', 'Às 07:00 · Segunda a sexta', 'Falar o clima'], ['Manchetes do almoço', 'Às 12:30 · Todos os dias', 'Ler manchetes'], ['Chuva na volta', 'Às 17:45 · Se for chover', 'Mostrar mensagem'], ['Boa noite', 'Às 22:00 · Todos os dias', 'Falar mensagem']].map(([title, sub, value], i) => at(Row({ title, sub, value }), 24, 88 + i * 90, 912))),
  Aplicativos: () => page('Aplicativos', ...[['Conversa', 'chat_bubble_outline', '#a98df0,#7d63c9'], ['Relógio', 'schedule', '#39425a,#1f2536'], ['Tempo', 'wb_sunny', '#4f8bff,#2456d6'], ['Agenda', 'check_circle_outline', '#ff9d42,#ee7116'], ['Notícias', 'newspaper', '#178f97,#0b6170'], ['Música', 'music', '#ec5c93,#c12f6d'],
    ['Aparência', 'palette', '#9a78f5,#6d4bd0'], ['Ajustes', 'settings', '#828a9c,#555c6d'], ['Agentes', 'dashboard', '#3cb768,#1d8747'], ['Automações', 'timer', '#4a7fd0,#2a57a3']].map(([t, i, c], k) => {
    const t1 = h('app', big(i, 48)); t1.style.background = `linear-gradient(135deg,${c})`;
    return at(h('appbox', t1, h('body-strong', t)), 24 + k % 6 * 152, 92 + Math.floor(k / 6) * 188, 152);
  })),
  Música: () => {
    const cover = h('lm-cover'); cover.innerHTML = Lume.LivePill({ activity: 'music' }).querySelector('.lm-cover').innerHTML;
    return page('Música', at(cover, 24, 84, 372, 372), at(h('support ac', 'Tocando agora'), 428, 88), at(h('title', 'Fim de tarde'), 428, 116), at(h('body dim', 'Banda da Varanda'), 428, 156),
      at(Slider({ value: 34, label: 'Posição' }), 428, 216, 508), at(h('support dim', '1:10'), 428, 262), at(h('support dim', '3:24'), 900, 262),
      at(h('ctl', IconButton({ icon: 'prev', label: 'Anterior', kind: 'raised' }), IconButton({ icon: 'pause', label: 'Pausar', kind: 'primary', size: 'l' }), IconButton({ icon: 'next', label: 'Próxima', kind: 'raised' })), 428, 304),
      at(IconButton({ icon: 'music_heart', label: 'Curtir', kind: 'quiet' }), 880, 312), at(big('volume_up', 24), 428, 416), at(Slider({ value: 45, label: 'Volume' }), 468, 400, 468));
  }
};
function big(name, size) { const i = icon(name); i.style.cssText = `width:${size}px;height:${size}px;color:var(--accent)`; return i; }
function step(x, v, name) {
  const n = at(h('step'), x - 60, 24, 130); let k = +v; const out = h('number lm-num', v), top = name === 'Horas' ? 24 : 60;
  const go = d => () => { k = (k + d + top) % top; out.textContent = two(k); };
  const up = IconButton({ icon: 'expand_less', label: name + ': mais', kind: 'raised', onClick: go(1) }), down = IconButton({ icon: 'expand_more', label: name + ': menos', kind: 'raised', onClick: go(-1) });
  n.append(up, out, down, h('support dim', name)); return n;
}
/* Um aparelho de largura livre com a tela dentro. */
const watch = new ResizeObserver(all => { for (const e of all) { const n = e.target, s = n.firstElementChild; if (s) s.style.transform = `scale(${n.clientWidth / 960})`; } });
function fit(node) { const f = h('lm-fit', node); node.style.transformOrigin = '0 0'; watch.observe(f); return f; }

window.Telas = { make, face, fit, h, at, now, big, names: Object.keys(make) };
}
