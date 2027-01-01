# Licenças e créditos

O código do Lume é distribuído sob a [GNU GPL 3.0](../LICENSE). Ele usa os projetos abaixo, cada um com a própria licença.

## Dentro do aplicativo

| O que | De quem | Licença |
|---|---|---|
| Reconhecimento de fala | [Vosk](https://github.com/alphacep/vosk-api), com o modelo `vosk-model-small-pt-0.3` | [Apache 2.0](aosp-sounds-APACHE-2.0.txt) |
| Chamada “Ei, Lume” (`ei-lume.onnx`) | Treinada do zero para o Lume, com os [dados abaixo](#dados-para-treinar-a-chamada) | [GPL 3.0](../LICENSE), com os créditos dos dados |
| Execução dos modelos | [ONNX Runtime](https://github.com/microsoft/onnxruntime), da Microsoft | [MIT](onnxruntime-MIT.txt) |
| Rede | [OkHttp](https://github.com/square/okhttp), da Square | [Apache 2.0](aosp-sounds-APACHE-2.0.txt) |
| QR code | [ZXing](https://github.com/zxing/zxing) | [Apache 2.0](aosp-sounds-APACHE-2.0.txt) |
| Ligação com código nativo | [JNA](https://github.com/java-native-access/jna) | [Apache 2.0](aosp-sounds-APACHE-2.0.txt) (ou LGPL 2.1, à escolha) |
| Linguagem | [Kotlin](https://github.com/JetBrains/kotlin), da JetBrains | [Apache 2.0](aosp-sounds-APACHE-2.0.txt) |
| Mascotes Open Avatar | [Open Bot Avatar](https://github.com/DominikScholz/open-bot-avatar), de Dominik Scholz | [MIT](Open-Bot-Avatar-LICENSE.txt) |
| Toques e alarmes | Android Open Source Project, com ajustes descritos no [aviso](aosp-sounds-NOTICE.txt) | [Apache 2.0](aosp-sounds-APACHE-2.0.txt) |
| Ícones | [Material Icons](https://github.com/google/material-design-icons), do Google | [Apache 2.0](material-icons-LICENSE.txt) |
| Fonte | [Manrope](https://github.com/sharanda/manrope) | [SIL Open Font License](Manrope-OFL.txt) |

O logotipo, o mascote Lume, os relógios e os enfeites das datas comemorativas foram desenhados para este projeto.

## Dados para treinar a chamada

O modelo foi treinado só com material livre, que não acompanha este repositório. A receita está em [treino/](../treino/LEIA-ME.md):

- [FLEURS](https://huggingface.co/datasets/google/fleurs), do Google: [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- Vozes [Piper](https://huggingface.co/rhasspy/piper-voices) `faber` (CC0, sobre a base Hi-Fi TTS, CC BY 4.0), `cadu` e `jeff` (CC0, sobre base CC0) e `libritts` *high* ([LibriTTS](https://www.openslr.org/60/), CC BY 4.0, treinada do zero).

## Serviços que o aplicativo consulta

O Lume não é ligado a nenhum destes serviços. Cada um tem os próprios termos, que valem para quem usa ou redistribui o aplicativo.

- **Tempo:** dados de [MET Norway](https://api.met.no/doc/License) e [Open-Meteo](https://open-meteo.com/en/terms), CC BY 4.0. A API gratuita do Open-Meteo é para uso não comercial.
- **Notícias:** manchetes dos canais RSS públicos do g1, do ge e da Pesquisa FAPESP. O texto pertence a cada veículo, e o Lume leva ao site de origem.
- **Placares:** dados públicos da ESPN, por um endereço sem documentação oficial, que pode mudar ou sair do ar, e da [Jolpica F1](https://github.com/jolpica/jolpica-f1).
- **Inteligência artificial:** Gemini, OpenAI e Anthropic, sempre com a chave de quem usa.
- **Casa inteligente:** Tuya, com o projeto de quem usa. Vem desligada.

Spotify, YouTube, Android e as demais marcas citadas pertencem aos seus donos.
