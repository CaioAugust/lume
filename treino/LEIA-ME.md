# Treino da chamada “Ei, Lume”

O Lume acorda com uma rede neural pequena, treinada do zero: 157 mil números, cerca de 630 kB em `app/src/main/assets/chamada/ei-lume.onnx`.
A cada 80 ms, o app transforma os últimos 1,6 s de som em 40 faixas de frequência (`CallSpectrum`) e a rede dá uma nota.
A média de duas notas seguidas precisa passar de `THRESHOLD`, em `NeuralWake.kt`. Nenhum modelo pronto entra na conta.

Ninguém precisa cadastrar a voz. Para melhorar o modelo com a sua voz e a sua casa,
ligue **Ajustes → IA e privacidade → Guardar chamadas do dia a dia**: o Lume guarda 2 s de cada chamada e de cada quase acerto em
`Android/data/br.com.lume/files/chamadas` e nunca envia nada.

## Dados (fora do projeto)

Use só material de licença livre, incluindo a voz de origem de cada modelo: veja [licencas/](../licencas/README.md).

Monte uma pasta, aponte `LUME_TREINO` para ela e coloque:

- `dl/voices/`: vozes [Piper](https://huggingface.co/rhasspy/piper-voices) `pt_BR-faber-medium`, `pt_BR-cadu-medium`,
  `pt_BR-jeff-medium` e `en_US-libritts-high` (904 falantes, com pronúncia em português)
- `dl/fleurs/`: `dev` e `test` de [Google FLEURS pt_br](https://huggingface.co/datasets/google/fleurs), em `.tar.gz` e `.tsv`: fala real que não é a chamada
- Python 3.9+ com `numpy scipy soundfile piper-tts torch`

## Passos

```bash
export LUME_TREINO=/caminho/da/pasta
python3 treino/gerar.py               # a chamada, frases parecidas e fala por centenas de vozes
SALVAR=1 python3 treino/treinar.py    # treina e grava o modelo no app
```

`treinar.py` escolhe a nota mínima em fala real e em 144 vozes que o treino nunca ouviu, e mostra o valor no fim: copie para `THRESHOLD`.
Sem `SALVAR=1`, o modelo fica na pasta de dados. `SEMENTE`, `PASSOS` e `VOLTAS` mudam o resultado; compare alguns antes de salvar.
Depois rode os testes (`./gradlew :app:testDebugUnitTest`) e experimente com a sua voz.

## O modelo atual

Treinar de novo dá um modelo parecido, não idêntico. Para escolher entre as tentativas, também foram ouvidas vozes sintéticas do macOS, que não entraram no treino.

| Teste | Resultado |
|---|---|
| “Ei, Lume” de perto, 232 chamadas sintéticas | 85% |
| “Ei, Lume” baixo ou com ruído, 364 | 78% |
| Disparos falsos em 48 min de fala real (FLEURS) | 1 |
| Acordou com frases parecidas | 5% de perto, 9% com ruído |
