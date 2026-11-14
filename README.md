# Kestrel Chess Overlay v0.3 — análise sob demanda

Projeto Android Java para **analisar posições de estudo e partidas contra bots**, sem jogar automaticamente. É independente do Chess.com. Processa a captura localmente, usa Stockfish ARM64 compilado no workflow do GitHub e pode ler a sugestão em voz alta com o serviço Android TTS.

## Mudanças em relação à v0.2

- **Removido o modo Auto**: nenhuma varredura recorrente; a tela é lida somente ao tocar **Analisar posição** ou **Calibrar início**.
- **Removidas as setas**: resultado apenas no painel flutuante, em coordenadas como `e2 → e4`, e falado em português quando houver voz TTS instalada.
- **Tabuleiro mais flexível**: o detector tenta primeiro as casas verdes clássicas e, se falhar, procura um padrão 8×8 de duas cores alternadas, inclusive em outros temas.
- **Orientação automática**: estima se brancas ou pretas estão embaixo. Por padrão, analisa para a cor embaixo (o usuário pode corrigir o turno em **Opções**).
- **Calibrar início**: botão explícito para criar o modelo visual de peças com as 32 peças nas casas de origem.
- **FEN manual**: em Opções, permite analisar uma posição sem depender da detecção visual.
- **Nenhum clique no jogo, nenhuma jogada automática.**

## Como usar

1. Instale o `app-debug.apk` gerado pelo GitHub Actions, abra o aplicativo e permita overlay e captura da **tela inteira**.
2. Na **primeira utilização**, abra um tabuleiro de estudo na posição inicial sem animações e toque **Calibrar início** no painel. A orientação é detectada e os modelos de peças são salvos no app.
3. Quando quiser analisar uma posição (preferencialmente no mesmo tema visual), toque **Analisar posição**. O app captura uma imagem, reconhece as peças com os modelos salvos, consulta Stockfish e mostra **Melhor jogada: origem → destino**. A leitura em voz depende da disponibilidade de um motor TTS com voz em português.
4. Se for necessário, abra **Opções** e ajuste a cor que deve jogar, ou cole uma posição FEN completa e use **Analisar FEN digitado**.
5. Toque **X** para parar a captura e fechar o painel.

## Compilar pelo Android (Termux + GitHub Actions)

Extraia o ZIP de código-fonte na raiz do repositório GitHub que já contém o workflow e execute `git push`. O arquivo `.github/workflows/build-apk.yml` roda o build. Abra a execução verde em GitHub Actions e baixe o artifact `KestrelChessOverlay-android-arm64-debug`. Para evitar downloads incompletos, use `gh run download` e teste o APK com `unzip -t`.

## Limitações

- O detector visual é **heurístico**, não OCR nem visão neural universal. Pode falhar com temas diferentes, capturas parciais, banners ou peças cobrindo as casas.
- O detector de orientação infere **qual cor está embaixo**, não verifica quem tem o turno em uma captura isolada. O valor padrão é o lado de baixo; ajuste em Opções se necessário.
- **Reconhecimento de peças exige calibração na posição inicial** e funciona melhor com o mesmo tamanho e estilo de peças. Posições arbitrárias sem calibração exigem FEN manual. Confirme a posição antes de confiar na sugestão.
- Direitos de roque e en passant não são inferidos sem histórico completo: o modo visual usa `- -`. A opção FEN manual permite informar os direitos reais.
- O serviço de voz não garante que um motor TTS em português esteja instalado.
- Não testado em todos os dispositivos Android; é necessário compilar e validar o APK em um dispositivo real.
- Não é recomendado nem destinado ao uso em partidas competitivas entre pessoas, que violaria as regras de assistência por engine do Chess.com.

## Licenças

O código do app é uma reescrita independente. Stockfish é GPLv3, e distribuições que o incluam devem cumprir essa licença.
