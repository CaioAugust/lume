#!/bin/bash
# Amostras sintetizadas de “Ei, Lume” para o APK de testes (callTest, serviceTest e homeWakeTest).
# Usa só vozes do Mac, que o treino da chamada nunca ouviu.
set -eu
cd "$(dirname "$0")/.."
dest=app/src/androidTest/assets/chamada
mkdir -p "$dest" build/chamada
pcm() {  # nome voz velocidade frase
    local file="build/chamada/$1"
    say -v "$2" -r "$3" -o "$file.aiff" "$4"
    afconvert -f WAVE -d LEI16@16000 -c 1 "$file.aiff" "$file.wav"
    python3 -c 'import wave,sys; w=wave.open(sys.argv[1]); open(sys.argv[2], "wb").write(w.readframes(w.getnframes()))' "$file.wav" "$dest/$1.pcm"
}
i=0
for voice in "Reed (Portuguese (Brazil))" "Rocko (Portuguese (Brazil))" "Sandy (Portuguese (Brazil))" "Shelley (Portuguese (Brazil))"; do
    for rate in 150 185 220; do pcm "$(printf p%02d $i)" "$voice" $rate "Ei, Lume"; i=$((i+1)); done
done
i=0
for phrase in "Ei" "Lume" "E o volume" "Aumenta o volume" "Ei, Luna" "Ei, Luiz" "Eu leio" "Costume" "Ei, você" "Meu nome é Lucas" \
    "Que horas são?" "Hoje choveu muito" "Ligue a luz" "Bom dia" "É o legume" "Ei, pode me ajudar?"; do
    pcm "$(printf n%02d $i)" "Sandy (Portuguese (Brazil))" 185 "$phrase"; i=$((i+1))
done
pcm comando "Reed (Portuguese (Brazil))" 180 "Ei, Lume. Que horas são?"
pcm timer "Shelley (Portuguese (Brazil))" 180 "Ei, Lume. Crie um timer de cinco minutos"
echo "$(ls "$dest" | wc -l) amostras em $dest"
