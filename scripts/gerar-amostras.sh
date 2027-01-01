#!/bin/bash
# Arquivos de teste locais. Use somente em um emulador de desenvolvimento vazio.
set -eu
cd "$(dirname "$0")/.."
dest=app/src/androidTest/assets/samples
mkdir -p "$dest" build/falas
i=0
while IFS= read -r phrase; do
    id=$(printf '%02d' "$i")
    say -v Luciana -o "build/falas/$id.aiff" "$phrase"
    afconvert -f WAVE -d LEI16@16000 -c 1 "build/falas/$id.aiff" "build/falas/$id.wav"
    python3 -c 'import wave,sys; w=wave.open(sys.argv[1]); open(sys.argv[2], "wb").write(w.readframes(w.getnframes()))' "build/falas/$id.wav" "$dest/$id.pcm"
    i=$((i+1))
done <<'PHRASES'
Lume, fique feliz
Lumi, coloque um timer de três minutos
Lumi, fique triste
abra o relógio
coloque um alarme para as sete e meia da manhã
criar alarme para as oito horas
crie um timer de cinco minutos
fique apaixonado
inicie o cronômetro
pesquise a capital da França
que horas são
temporizador de dez segundos
um timer de quinze minutos
PHRASES
