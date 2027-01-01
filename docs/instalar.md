# Instalar o Lume

Você precisa de um aparelho com Android 11 ou mais novo e cerca de 350 MB livres.

## Direto no aparelho

1. Baixe o APK na [página de versões](https://github.com/CaioAugust/lume/releases/latest) e copie para o aparelho.
2. Abra o arquivo. Se o Android perguntar, permita a instalação por esse app.
3. Toque em **Instalar**.

## Pelo computador

Se preferir usar o cabo, com a depuração USB ligada e o computador autorizado:

```bash
adb install -r Lume-1.0.0.apk
```

> [!IMPORTANT]
> Para atualizar, instale por cima. **Desinstalar apaga** seus ajustes, listas, o treino da voz e as chaves.

## Primeiros passos

1. **Permita o microfone** quando o Lume pedir.
2. **Treine o “Ei, Lume”** com a sua voz. A chamada já vem ligada, e dá para desligar em **Ajustes → Escuta**.
3. **Coloque a chave do Gemini** para conversar, fazer perguntas e ser entendido melhor. Sem ela, o Lume ouve e fala com os serviços de voz do Android, quando o aparelho tiver. Leia o QR da tela ou crie a sua no [Google AI Studio](https://aistudio.google.com/apikey). Dá para pular e colocar depois, em **Ajustes → IA e privacidade**.
4. **Permita a localização** no fim do tour, para o clima ser o da sua cidade. Se preferir, digite a cidade em **Ajustes → Aparelho**. Até lá, o clima é o de São Paulo.

Para o Lume abrir quando o aparelho ligar, escolha **Lume** em **Ajustes → Aparelho → Tela inicial**.

## Música

- **Músicas do aparelho:** copie os arquivos para a pasta `Music` e abra **Aplicativos → Música**. O Lume pede a permissão ali mesmo.
- **Música de outros apps:** em **Ajustes → Permissões → Música de outros apps**, toque em **Permitir** e ligue o Lume na lista do Android. O Android chama isso de acesso às notificações; o Lume só usa para saber o que está tocando e controlar.

  **Se a chave aparecer apagada ou o Android negar o acesso:** do Android 13 em diante, ele protege esse acesso em apps instalados por APK. Toque na chave uma vez e feche o aviso. Depois abra **Configurações → Apps → Lume**, toque nos três pontos e em **Permitir configurações restritas**, e ligue o Lume na lista. O próprio Lume mostra esse caminho quando o acesso é negado. Libere só se você baixou o APK daqui.
