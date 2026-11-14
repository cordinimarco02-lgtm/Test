# Kestrel Chess Overlay v0.2 — tela inteira + orientação automática

Projeto Android (Java) para **estudo e partidas contra bots**, baseado na arquitetura experimental v0.1. Não é um app oficial do Chess.com. Não toca nem controla peças. Executa Stockfish localmente (GPLv3) e não envia capturas para servidores.

## Melhorias

- Overlay transparente ocupando a janela inteira, com seta desenhada nas coordenadas reais da tela; a camada da seta não bloqueia os toques.
- Reconhecimento automático da **posição de um tabuleiro verde**, inclusive quando ele ocupa a largura toda da tela. Detecta tabuleiros com cor de casas semelhante ao tema clássico verde e creme do Chess.com.
- Orientação automática, estimando se as brancas ou as pretas estão embaixo pelas cores das peças nas duas primeiras e duas últimas fileiras. Se houver muito poucas peças, preserva a última orientação conhecida.
- Calibração automática do modelo visual de peças quando é encontrada a posição inicial com 32 peças; não precisa mais mover uma moldura manualmente.
- Varredura periódica (aproximadamente a cada 1,75 s após o processamento) e seta com a resposta do Stockfish. Usa duas capturas consistentes para confirmar uma mudança no tabuleiro.
- Um painel compacto no topo com Auto: ON/OFF, Analisar, Opções e X; opção de FEN manual, ajuste da vez e reinício da calibração.
- Workflow `android-actions/setup-android@v4` e build de APK ARM64 pelo GitHub Actions.

## Como instalar usando o celular

1. Extraia `KestrelChessOverlay-v2-source.zip` no Termux e envie os **arquivos extraídos** para o repositório do GitHub que já contém a versão anterior.
2. Abra **Actions → Build Android ARM64 APK**, aguarde uma execução verde.
3. Baixe o artifact `KestrelChessOverlay-android-arm64-debug`, extraia, instale `app-debug.apk`. Faça download com `gh run download` se o navegador corromper o APK.
4. No Android 16, autorize sobreposição e **captura da tela inteira**.
5. Abra uma **posição inicial limpa em um tabuleiro verde** de estudo/contra computador. A calibração é feita automaticamente quando as 32 peças estão nos quadrados de origem.
6. O botão Auto começa ligado; o app tenta ler o tabuleiro e desenhar uma seta sobre ele. `Opções → Vez` permite corrigir a vez se você começou uma posição no meio, quando ela não pode ser inferida de uma imagem isolada.

## Limitações reais

- A localização do tabuleiro e a orientação foram prototipadas com uma captura de tela enviada para o projeto; **não foram testadas em um celular real ou em todos os temas**. A compilação final precisa ser confirmada no Actions.
- O reconhecedor continua usando **modelos visuais derivados da posição inicial**. Não realiza visão neural genérica nem reconhece todas as peças de uma posição nunca antes calibrada. Com menos material ou efeitos visuais, a identificação pode falhar.
- A vez de jogar não é extraível com confiabilidade de uma imagem isolada: o app acompanha mudanças após observar a posição inicial, ou usa a vez escolhida manualmente.
- O rastreamento de turnos pode perder lances muito rápidos e animações. A calibração pode falhar se banners, destaques ou outras janelas ocultarem peças. Não use a resposta como informação garantida sem revisar a posição.
- Direitos de roque e en passant não são detectados sem histórico completo; FEN automático usa `- -`. FEN manual admite os seis campos.
- Captura via Android MediaProjection pode precisar ser reiniciada após rotação ou bloqueio de tela. Não é recomendado em partidas competitivas humanas, nas quais assistentes de engine violam as regras da plataforma.

## Licenças

O código original da reescrita é independente do repositório Python citado; consulte a licença original para uso dos respectivos componentes. O Stockfish é GPLv3; distribuições devem respeitar essa licença.
