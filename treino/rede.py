"""The call network, from scratch: a spectrum computed here and a small convolutional network. No ready-made model."""
import numpy as np, torch, torch.nn as nn, torch.nn.functional as F
D = 'mps' if torch.backends.mps.is_available() else 'cuda' if torch.cuda.is_available() else 'cpu'
SR = 16000; HOP = 1280; WIN = 25600 + 240  # one score every 80 ms, looking at 1.6 s
def bank(n=40, lo=80, hi=7600, size=512):
    mel = lambda f: 2595 * np.log10(1 + f / 700); f = np.arange(size // 2 + 1) * SR / size
    p = 700 * (10 ** (np.linspace(mel(lo), mel(hi), n + 2) / 2595) - 1)
    return np.stack([np.clip(np.minimum((f - p[i]) / (p[i+1] - p[i]), (p[i+2] - f) / (p[i+2] - p[i+1])), 0, None) for i in range(n)]).astype(np.float32)
class Mel(nn.Module):
    """[N, samples in int16 range] -> [N, 1, 40, 160], without the average level. CallSpectrum in the app does the same."""
    def __init__(self):
        super().__init__(); self.register_buffer('fb', torch.from_numpy(bank())); self.register_buffer('w', torch.hann_window(400, periodic=True))
    def forward(self, x):
        p = torch.fft.rfft(x.unfold(1, 400, 160) * self.w, 512).abs() ** 2; m = torch.log(p @ self.fb.T + 30.).transpose(1, 2)
        return ((m - m.mean((1, 2), keepdim=True)) / 3)[:, None]
class Bloco(nn.Module):
    def __init__(self, a, b, step=(1, 1)):
        super().__init__(); self.same = a == b and step == (1, 1)
        self.n = nn.Sequential(nn.Conv2d(a, b, 3, step, 1, bias=False), nn.BatchNorm2d(b))
    def forward(self, x): y = self.n(x); return F.relu(y + x if self.same else y)
class Rede(nn.Module):
    def __init__(self, c=16):
        super().__init__(); self.mel = Mel()
        self.a = nn.Sequential(nn.Conv2d(1, c, 5, 2, 2, bias=False), nn.BatchNorm2d(c), nn.ReLU(), Bloco(c, c), Bloco(c, c),
            Bloco(c, c*2, (2, 2)), Bloco(c*2, c*2), Bloco(c*2, c*2), Bloco(c*2, c*3, (2, 2)), Bloco(c*3, c*3), Bloco(c*3, c*3))
        self.f = nn.Sequential(nn.Conv1d(c*3*5, c*3, 1, bias=False), nn.BatchNorm1d(c*3), nn.ReLU())
        self.o = nn.Sequential(nn.Dropout(.3), nn.Linear(c*3*20, 64), nn.ReLU(), nn.Dropout(.2), nn.Linear(64, 1))
    def nota(self, m): return self.o(self.f(self.a(m).flatten(1, 2)).flatten(1))[:, 0]
    def forward(self, x): return self.nota(self.mel(x))
@torch.no_grad()
def notas(m, a):
    """One score every 80 ms, each the average of two steps, like the app."""
    m.eval(); x = torch.from_numpy(np.concatenate([np.zeros(WIN - HOP, np.float32), np.asarray(a, np.float32)])); w = x.unfold(0, WIN, HOP)
    r = torch.cat([m(w[i:i+1024].to(D)).cpu() for i in range(0, len(w), 1024)]).numpy(); return (r + np.r_[r[0], r[:-1]]) / 2
def disparos(s, t, gap=25):
    i = np.flatnonzero(s > t); return 0 if not len(i) else 1 + int((np.diff(i) > gap).sum())
