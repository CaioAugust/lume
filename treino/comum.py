"""Shared pieces: synthesis, room simulation and real speech."""
import csv, os, sys, tarfile, io, warnings
import numpy as np
from scipy.signal import fftconvolve, resample_poly, lfilter
warnings.filterwarnings('ignore')
# Downloads and intermediate files stay outside the project (see treino/LEIA-ME.md).
ROOT = os.environ.get('LUME_TREINO') or sys.exit('Defina LUME_TREINO com a pasta de dados do treino.'); DL = ROOT + '/dl'
SR = 16000
# ---- voices
_v = {}
def voice(name):
    if name not in _v:
        from piper_tts import PiperVoice
        v = PiperVoice.load(f'{DL}/voices/{name}.onnx')
        # The 904-speaker English model pronounces Portuguese phonemes; each speaker is a new voice.
        v.config.espeak_voice = 'pt-br'
        _v[name] = v
    return _v[name]
def piper(name, text, rng, speaker=None):
    from piper_tts import SynthesisConfig
    v = voice(name)
    cfg = SynthesisConfig(speaker_id=speaker, length_scale=float(rng.uniform(.8, 1.35)), noise_scale=float(rng.uniform(.4, .9)), noise_w_scale=float(rng.uniform(.5, 1.0)))
    a = np.concatenate([c.audio_int16_array for c in v.synthesize(text, syn_config=cfg)]).astype(np.float32)
    r = v.config.sample_rate
    if r != SR: g = np.gcd(r, SR); a = resample_poly(a, SR // g, r // g)
    return trim(a)
def bend(a, rng, chance=.75):
    """The same voice higher or lower: a few models then sound like many people."""
    if rng.random() > chance: return a
    f = rng.uniform(.80, 1.24); return np.interp(np.arange(0, len(a) - 1, f), np.arange(len(a)), a).astype(np.float32)
def trim(a):
    if not len(a): return a
    t = np.abs(a).max() * .02; i = np.flatnonzero(np.abs(a) > t)
    return a[max(0, i[0] - 400): i[-1] + 400] if len(i) else a

# ---- room
def rir(rng):
    t60 = rng.uniform(.12, .65); n = int(SR * t60); t = np.arange(n) / SR
    h = rng.standard_normal(n) * 10 ** (-3 * t / t60); h[:int(.002 * SR)] = 0
    h = lfilter([1], [1, -rng.uniform(0, .6)], h); h /= np.sqrt((h ** 2).sum()) + 1e-9
    h *= 10 ** (rng.uniform(-14, 3) / 20); h[0] = 1; return h
def noise(n, rng, babble=None):
    k = rng.integers(0, 5 if babble is not None else 4)
    if k == 4:
        i = rng.integers(0, max(1, len(babble) - n)); x = babble[i:i + n].astype(np.float32); x = np.pad(x, (0, n - len(x)))
    else:
        f = np.fft.rfftfreq(n, 1 / SR); f[0] = f[1]; s = np.fft.rfft(rng.standard_normal(n)); x = np.fft.irfft(s / f ** (k / 2 if k < 3 else .7), n)
        if k == 3:
            t = np.arange(n) / SR
            for h in (1, 2, 3, 4): x = x / (x.std() + 1e-9) + rng.uniform(.2, 1.2) / h * np.sin(2 * np.pi * rng.choice([50, 60, 117]) * h * t + rng.uniform(0, 6))
    return x / (x.std() + 1e-9)
def degrade(a, rng, snr=(0, 30), level=(60, 5000), babble=None):
    """Reverb, speaker distance (EQ), background noise and playback level. Level is the RMS of the speech, int16 units."""
    if rng.random() < .85: a = fftconvolve(a, rir(rng))
    if rng.random() < .6: a = lfilter([1, -rng.uniform(-.5, .7)], [1], a)
    act = a[np.abs(a) > np.abs(a).max() * .05]; rms = np.sqrt((act ** 2).mean()) + 1e-9
    L = np.exp(rng.uniform(np.log(level[0]), np.log(level[1]))); a = a * (L / rms)
    a = a + noise(len(a), rng, babble) * (L / 10 ** (rng.uniform(*snr) / 20))
    return np.clip(a, -32768, 32767)

def fleurs(split, limit=None):
    import soundfile as sf
    n = 0
    with tarfile.open(f'{DL}/fleurs/{split}.tar.gz') as t:
        for m in t:
            if not m.isfile() or not m.name.endswith('.wav'): continue
            a, r = sf.read(io.BytesIO(t.extractfile(m).read()), dtype='float32')
            assert r == SR
            yield a * 32767
            n += 1
            if limit and n >= limit: return
def phrases(split='dev'):
    """The sentences of FLEURS (CC BY 4.0), to be read by the synthetic voices."""
    with open(f'{DL}/fleurs/{split}.tsv', encoding='utf-8') as f: return sorted({r[2] for r in csv.reader(f, delimiter='\t', quoting=csv.QUOTE_NONE) if len(r) > 2})
