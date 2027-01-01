# Compilar o Lume

Você precisa do **JDK 17** e do **Android SDK 36**. O Gradle baixa o resto.

```bash
git clone https://github.com/CaioAugust/lume.git
cd lume
./gradlew :app:assembleDebug
```

Se o Gradle não achar o SDK, crie um arquivo `local.properties` com `sdk.dir=/caminho/do/Android/sdk`. O APK sai em `app/build/outputs/apk/debug`.

## Onde fica cada coisa

| Pasta | O que tem |
|---|---|
| [`app`](../app) | O aplicativo: telas, voz, chamada e música |
| [`common`](../common) | O rosto, os relógios, os comandos e os serviços |
| [`agent`](../agent) | Os Lume Agents |
| [`treino`](../treino) | Como a chamada “Ei, Lume” foi treinada |
| [`tools`](../tools) e [`design`](../design) | Geradores dos mascotes, dos ícones e do logotipo |

## Testes

```bash
./gradlew testDebugUnitTest
```

Os testes de tela rodam em um **emulador vazio** de 960 × 480 (densidade 160), porque mudam ajustes e dados:

```bash
./gradlew :app:installDebug :app:installDebugAndroidTest
adb shell am instrument -w -e speech settings br.com.lume.test/br.com.lume.ScreenTest
```

O teste do player usa músicas geradas por [`scripts/gerar-musicas.sh`](../scripts/gerar-musicas.sh) e o argumento `-e speech devicemusic`. As falas de teste saem de `scripts/gerar-amostras.sh` e `scripts/testar-chamada.sh`, que usam as vozes do macOS e não acompanham o repositório.

## Versão final e assinatura

```bash
./gradlew :app:assembleRelease
```

Para distribuir a sua versão, crie uma chave de assinatura e informe em `local.properties`, que nunca entra no repositório. Sem ela, o APK usa a chave de depuração do seu computador.

```properties
lume.store=/caminho/minha-chave.jks
lume.storePassword=…
lume.alias=…
lume.keyPassword=…
```

## Chaves de serviços

Nenhuma chave vem no código. A do Gemini, a da OpenAI, a da Anthropic e a da Tuya são digitadas no aplicativo por quem usa e ficam cifradas no aparelho.

## Peças geradas

- **Mascotes Open Avatar:** `cd tools/avatar && npm ci && node generate.mjs`
- **Logotipo e mascote:** `python3 design/logo/gerar.py` e `python3 design/logo/mascote.py`
- **Toques:** `python3 scripts/generate-alert-sounds.py`
- **Chamada “Ei, Lume”:** veja [treino/](../treino/LEIA-ME.md)
