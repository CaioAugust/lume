"""Trains the call network, picks its limit on speech and voices it never heard and writes ei-lume.onnx (SALVAR=1: into the app)."""
import sys, os; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from comum import *; from rede import *; import math, pickle, queue, threading, time
SEED = int(os.environ.get('SEMENTE', 1)); STEPS = int(os.environ.get('PASSOS', 2400)); B = 256; L = WIN + 3200
APP = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'assets', 'chamada', 'ei-lume.onnx')
OUT = APP if os.environ.get('SALVAR') == '1' else ROOT + '/ei-lume.onnx'
torch.manual_seed(SEED); rng = np.random.default_rng(SEED); rng2 = np.random.default_rng(SEED + 500); t0 = time.time()
d = pickle.load(open(ROOT + '/vozes.pkl', 'rb')); fora = pickle.load(open(ROOT + '/ajuste.pkl', 'rb')); fala = np.concatenate(d['fala'])
test = [a.astype(np.int16) for a in fleurs('test')]; real = np.concatenate([a.astype(np.int16) for a in fleurs('dev')] + [a for i, a in enumerate(test) if i % 4 < 2])
val = [a for i, a in enumerate(test) if i % 4 == 3]; horas = sum(map(len, val)) / SR / 3600  # i % 4 == 2 stays for a final check
babble = torch.from_numpy(np.load(ROOT + '/babble.npy').astype(np.float32)).to(D)

# ---- examples: each one is a little longer than the window, with the word ending near the end
def poe(a, end):
    if rng.random() >= .2: f = rng.uniform(.76, 1.3); a = np.interp(np.arange(0, len(a) - 1, f), np.arange(len(a)), a)
    x = np.zeros(L, np.float32); a = a[-min(len(a), end):].astype(np.float32); x[end-len(a):end] = a / (np.sqrt((a ** 2).mean()) + 1e-3); return x
def trecho(s, i): a = s[i:i+L].astype(np.float32); return np.pad(a, (0, L - len(a))) / (a.std() + 30)
duro_real = duro_fala = None
def lote():
    X = []; pick = lambda k: d[k][rng.integers(len(d[k]))]
    for _ in range(B // 4):
        a = pick('pos'); f = L - int(rng.integers(0, 6400)); x = poe(a, f)
        if rng.random() < .3 and f - len(a) > 3000:  # someone was already talking
            e = f - len(a) - int(rng.integers(0, 2500))
            if e > 800: x[:e] = trecho(real, rng.integers(len(real) - L))[:e] * rng.uniform(.3, 1)
        X.append(x)
    for _ in range(B // 4):
        if rng.random() < .72: X.append(poe(pick('sim'), L - int(rng.integers(0, 9000))))
        else: a = pick('pos'); X.append(poe(a[:int(len(a) * rng.uniform(.25, .62))], L - int(rng.integers(0, 1500))))  # half a call
    for k in range(B // 2):
        if k % 4 == 0: X.append(trecho(fala, duro_fala[rng.integers(len(duro_fala))] if duro_fala is not None and rng.random() < .5 else rng.integers(len(fala) - L)))
        elif k % 16 == 1: X.append(np.zeros(L, np.float32))
        else: X.append(trecho(real, duro_real[rng.integers(len(duro_real))] + int(rng.integers(-600, 600)) if duro_real is not None and rng.random() < .45 else rng.integers(700, len(real) - L - 700)))
    return torch.from_numpy(np.stack(X)), torch.tensor([1.] * (B // 4) + [0.] * (B - B // 4))
def u(a, b): return torch.rand(B, 1, device=D) * (b - a) + a
def sala(x):
    """Reverb, speaker, noise and level, on the graphics chip."""
    N = 2 ** 15; t = torch.arange(8000, device=D) / SR
    h = torch.randn(B, 8000, device=D) * 10 ** (-3 * t / u(.1, .65)); h[:, :32] = 0
    h = h / (h.norm(dim=1, keepdim=True) + 1e-6) * 10 ** (u(-16, 3) / 20) * (torch.rand(B, 1, device=D) < .8); h[:, 0] = 1
    y = torch.fft.irfft(torch.fft.rfft(x, 2 * N) * torch.fft.rfft(h, 2 * N), 2 * N)[:, :L]
    f = torch.linspace(0, 1, L // 2 + 1, device=D)[None]; eq = 10 ** ((u(-9, 9) * (f - .3) + u(-4, 4) * torch.sin(f * u(3, 25) + u(0, 6))) / 20)
    y = torch.fft.irfft(torch.fft.rfft(y, n=L) * eq, n=L)
    y = y / ((y[:, :L//160*160] ** 2).unfold(1, 160, 160).mean(2).topk(45, 1).values.mean(1, keepdim=True).sqrt() + 1e-4)
    w = torch.arange(L // 2 + 1, device=D).float().clamp(min=20)[None]; z = torch.fft.irfft(torch.fft.rfft(torch.randn(B, L, device=D)) * w ** (-u(0, 1.1)), n=L)
    i = torch.randint(0, len(babble) - L, (B, 1), device=D) + torch.arange(L, device=D); z = torch.where(torch.rand(B, 1, device=D) < .3, babble[i], z)
    s = torch.arange(L, device=D)[None] / SR; hum = torch.sin(2 * math.pi * u(45, 400) * s) + .5 * torch.sin(2 * math.pi * u(100, 1500) * s)
    z = z / (z.std(1, keepdim=True) + 1e-4) + hum * u(0, 1.2) * (torch.rand(B, 1, device=D) < .2)
    y = y + z / (z.std(1, keepdim=True) + 1e-4) * 10 ** (-u(-2, 32) / 20)
    y = (y * torch.exp(u(math.log(40), math.log(6000)))).clamp(-32768, 32767); k = int(torch.randint(0, 1600, (1,))); return y[:, 3200-k:3200-k+WIN]
def varia(f):
    """Another voice (stretched bands) and small holes in time and frequency."""
    if rng2.random() < .5:
        g = (torch.arange(40, device=D) * float(rng2.uniform(.86, 1.16))).clamp(max=39); lo = g.floor().long(); hi = (lo + 1).clamp(max=39); q = (g - lo)[None, None, :, None]
        f = f[:, :, lo] * (1 - q) + f[:, :, hi] * q
    if rng2.random() < .8: a = int(rng2.integers(0, 34)); f[:, :, a:a+int(rng2.integers(1, 10))] = 0
    if rng2.random() < .5: a = int(rng2.integers(0, 140)); f[:, :, :, a:a+int(rng2.integers(1, 16))] = 0
    return f
def mede(m):
    sp = [notas(m, a) for a in val]; t = float(next(t for t in np.arange(-8, 40, .05) if not sum(disparos(s, t) for s in sp))); r = {}
    for k, a in fora: r.setdefault(k, []).append(notas(m, a).max() > t)
    return t, {k: float(np.mean(v)) for k, v in r.items()}
def exporta(m, path):
    import torch.onnx._internal.onnx_proto_utils as pu; pu._add_onnxscript_fn = lambda b, _: b  # only looks for extra functions, which this network has none
    class So(nn.Module):
        def __init__(self): super().__init__(); self.m = m
        def forward(self, x): return self.m.nota(x)
    m = m.cpu().eval(); torch.onnx.export(So().eval(), (torch.zeros(1, 1, 40, 160),), path, input_names=['som'], output_names=['nota'], opset_version=13, dynamo=False)

m = Rede().to(D); print('parametros', sum(p.numel() for p in m.parameters()), {k: len(v) for k, v in d.items()}, D, flush=True)
o = torch.optim.AdamW(m.parameters(), 2e-3, weight_decay=2e-2); sch = torch.optim.lr_scheduler.OneCycleLR(o, 3e-3, STEPS, pct_start=.15); ema = {k: v.detach().clone() for k, v in m.state_dict().items()}
fila = queue.Queue(6)
def enche():
    while True: fila.put(lote())
threading.Thread(target=enche, daemon=True).start(); melhor = None
for k in range(STEPS):
    m.train(); x, y = fila.get(); x = sala(x.to(D)); y = y.to(D)
    peso = torch.where(y > 0, 1., 1.5 if k > STEPS * .3 else 1.); l = F.binary_cross_entropy_with_logits(m.nota(varia(m.mel(x))), y * .98 + .01, weight=peso)
    o.zero_grad(); l.backward(); nn.utils.clip_grad_norm_(m.parameters(), 2.); o.step(); sch.step()
    with torch.no_grad():
        for q, v in m.state_dict().items(): ema[q] = ema[q].lerp(v, .004 if k > 400 else .05) if v.is_floating_point() else v.clone()
    if (k + 1) % max(1, STEPS // 5) == 0:
        e = Rede().to(D); e.load_state_dict(ema); t, r = mede(e); print(f'passo {k+1} erro {float(l.detach()):.3f} limite {t:.2f}', {q: f'{v:.0%}' for q, v in r.items()}, f'{horas:.1f} h sem disparo', round(time.time() - t0), 's', flush=True)
        if melhor is None or r['chamada'] - r['parecida'] > melhor[0]: melhor = (r['chamada'] - r['parecida'], t, {q: v.clone() for q, v in ema.items()})
        for s, n in ((real, 'real'), (fala, 'fala')):  # what still confuses it comes back more often
            p = notas(e, s); i = np.clip(np.argsort(-p)[:len(p)//50] * HOP - L + HOP, 700, len(s) - L - 700)
            if n == 'real': duro_real = i
            else: duro_fala = i
e = Rede(); e.load_state_dict({k: v.cpu() for k, v in melhor[2].items()}); exporta(e, OUT)
print(f'{OUT}\nTHRESHOLD em NeuralWake.kt: {melhor[1]:.2f}f')
