"""Free voices say the call, similar phrases and long sentences. Writes vozes.pkl (training) and ajuste.pkl (speakers never trained on)."""
import sys, os; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from comum import *; import pickle, time
PT = ['pt_BR-faber-medium', 'pt_BR-cadu-medium', 'pt_BR-jeff-medium']; EN = 'en_US-libritts-high'
TRAIN = 760  # speakers 0-759 train, 760-903 only choose the limit
CALL = ['ei, lume','ei lume','eei, lume','ei, lume!','ei, lume?','ei... lume','hei, lume','ei, lúme']
SIM = ['ei','lume','e o volume','volume','ei, luna','ei, luiz','eu leio','costume','ei, lúcia','é o lume','meu lume','ei, você','ei, nume','o volume','e o lugar','ei, lucas','ei, lula','legume','e o nome','ei, julho','ei, pode','perfume','aumenta o volume','ei, tudo bem','hoje eu li','e aí, luan','eu lembro','seis lumes',
 'ei, luva','ei, lua','ei, lobo','ei, lu','ei, mude','ei, lomba','ei, vamos','ei, fume','ei, nuno','ei, bruno','ei, júlia','ciúme','resume','assume','cardume','sei','rei','lei','no lume','um lume','ei, escuta','ei, google','e lume','diminui o volume','e o ciúme','ei, lento','ei, lindo','ei, o nome','ele leu','ei, ligue','ei, moça']
VOLTAS = int(os.environ.get('VOLTAS', 5)); rng = np.random.default_rng(int(os.environ.get('SEMENTE', 1))); t = time.time()
out = {'pos': [], 'sim': [], 'fala': []}
def keep(k, a):
    if len(a) > 1500: out[k].append(np.clip(a, -32768, 32767).astype(np.int16))
def en(text, speaker): return piper(EN, text, rng, int(speaker))
def pt(name, text, chance=.7): return bend(piper(name, text, rng), rng, chance)
frases = phrases('dev')
for r in range(VOLTAS):
    for s in range(TRAIN): keep('pos', en(rng.choice(CALL), s))
    for p in PT:
        for _ in range(48): keep('pos', pt(p, rng.choice(CALL), .8))
    for text in SIM:
        for _ in range(12): keep('sim', en(text, rng.integers(0, TRAIN)))
        for _ in range(8): keep('sim', pt(PT[r % 3], text))
    for text in rng.choice(frases, min(88, len(frases)), False):
        keep('fala', en(text, rng.integers(0, TRAIN)) if rng.random() < .7 else pt(str(rng.choice(PT)), text))
    pickle.dump(out, open(ROOT + '/vozes.pkl', 'wb')); print({k: len(v) for k, v in out.items()}, round(time.time() - t), 's', flush=True)
babble = np.concatenate([a.astype(np.int16) for a in fleurs('dev', 40)]); np.save(ROOT + '/babble.npy', babble)
fora = []
for s in range(TRAIN, 904):
    for k, text in (('chamada', rng.choice(CALL)), ('parecida', rng.choice(SIM))):
        a = np.concatenate([np.zeros(24000, np.float32), en(text, s), np.zeros(8000, np.float32)])
        fora.append((k, degrade(a, rng, (5, 30), (60, 5000), babble).astype(np.int16)))
pickle.dump(fora, open(ROOT + '/ajuste.pkl', 'wb')); print('ajuste', len(fora), round(time.time() - t), 's')
