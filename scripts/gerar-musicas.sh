#!/bin/bash
# Músicas de teste, feitas só de tons gerados aqui, para o teste “devicemusic”. Precisa de Python 3 com numpy e Pillow, e do ffmpeg.
# Uso: scripts/gerar-musicas.sh pasta   e depois   adb push pasta/. /sdcard/Music/
set -eu
dest=${1:?Diga a pasta}; mkdir -p "$dest"
FFMPEG=${FFMPEG:-ffmpeg} "${PYTHON:-python3}" - "$dest" <<'PY'
import os, subprocess, sys, wave
import numpy as np
from PIL import Image, ImageDraw
SR = 44100
songs = [('Manhã de Teste', 'Banda de Teste', 'Janelas', 220, '#f0a35e', '#7a3d8f'), ('Tarde de Teste', 'Banda de Teste', 'Janelas', 262, '#f0a35e', '#7a3d8f'),
         ('Noite Clara', 'Duo Exemplo', 'Lanternas', 196, '#3fa7d6', '#1b2a49'), ('Rua de Pedra', 'Duo Exemplo', 'Lanternas', 247, '#3fa7d6', '#1b2a49'),
         ('Vento Leve', 'Trio Amostra', 'Quintal', 294, '#59c98c', '#1d4d4f')]
for i, (title, artist, album, root, a, b) in enumerate(songs):
    t = np.arange(SR * 40) / SR; x = np.zeros_like(t); rng = np.random.default_rng(i)
    for n in range(80):
        k = slice(n * SR // 2, min(len(t), n * SR // 2 + SR)); u = t[k] - t[k][0]
        f = root * 2 ** (rng.choice([0, 3, 5, 7, 10, 12]) / 12)
        x[k] += (np.sin(2 * np.pi * f * u) + .4 * np.sin(4 * np.pi * f * u)) * np.exp(-u * 4) * .3 + np.sin(2 * np.pi * 60 * u) * np.exp(-u * 14) * .5
    wav, art = f'{sys.argv[1]}/{i}.wav', f'{sys.argv[1]}/{i}.png'
    with wave.open(wav, 'wb') as w: w.setparams((1, 2, SR, 0, 'NONE', '')); w.writeframes((np.clip(x, -1, 1) * 30000).astype('<i2').tobytes())
    im = Image.new('RGB', (600, 600), b); d = ImageDraw.Draw(im); d.ellipse((120 + 40 * (i % 3), 120, 480 + 40 * (i % 3), 480), fill=a); d.rectangle((0, 420, 600, 600), fill=b); im.save(art)
    subprocess.run([os.environ['FFMPEG'], '-y', '-loglevel', 'error', '-i', wav, '-i', art, '-map', '0', '-map', '1', '-c:a', 'libmp3lame', '-c:v', 'mjpeg', '-disposition:v', 'attached_pic', '-id3v2_version', '3',
                    '-metadata', f'title={title}', '-metadata', f'artist={artist}', '-metadata', f'album={album}', f'{sys.argv[1]}/{title}.mp3'], check=True)
    os.remove(wav); os.remove(art)
PY
