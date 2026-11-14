# Kestrel Chess Overlay — Android (ARM64)

An Android-native rewrite inspired by [MusadiqPasha/Chess.com-AI](https://github.com/MusadiqPasha/Chess.com-AI), not a direct Python port.
The original repository is MIT-licensed; this project uses none of its Python/TensorFlow files. The ARM64 Stockfish executable is compiled by CI from the official [Stockfish](https://github.com/official-stockfish/Stockfish) project, subject to **GPLv3**.

## Features

- Android 10+; ARM64 only, designed for Android 16.
- Move and resize a transparent overlay on top of an open chessboard.
- MediaProjection screen capture with mandatory Android consent and visible ongoing notification.
- Start-position visual calibration: lightweight template matching of 12 types of chess pieces, using the *exact* board theme and orientation selected during calibration.
- Convert sampled squares into FEN; manual FEN correction is available inside the overlay.
- Offline Stockfish analysis from an ARM64 executable compiled from upstream source in GitHub Actions.
- Draw a translucent arrow for the selected move. **Never taps or moves pieces automatically.**
- Processing entirely on device. No network permissions.

## How to create the .apk without a PC

1. Unzip this project and upload *contents* of folder `KestrelChessOverlay` to a **new GitHub repository**.
2. Open the repository's **Actions** tab. Enable workflows if asked.
3. Run **Build Android ARM64 APK** using `Run workflow` (or push to `main`).
4. On successful completion, open the workflow run's **Artifacts**, download `KestrelChessOverlay-android-arm64-debug`, extract it and install `app-debug.apk` on your Android phone.

A cloud build with Android SDK/NDK and Stockfish compilation is used because the delivered source ZIP contains no checked-in APK or Stockfish binary. This project was written but could not be compiled or device-tested in the current environment; you may need to adjust code or build settings based on the first CI log.

## Run

1. Install the generated APK and launch the app.
2. Grant “Display over other apps” permission.
3. Consent to screen capture. Choose **Entire screen**, not a single app, if Android asks.
4. Open a chess position in a supported app. For the first calibration **use the normal starting position**, with all pieces visible, no promotion animation or overlays on the board.
5. Drag the overlay grid exactly onto the 8×8 square board. Use its bottom-right green corner to resize. Match all four edges.
6. Set **Brancas abaixo** / **Pretas abaixo** to match your board, then press **Calibrar**.
7. Tap **Trancar** to make the board overlay transparent to touches.
8. For a study position, choose **Vez: brancas / pretas**, then tap **Analisar**. The UCI Stockfish move appears in the panel and an arrow over the board.
9. If recognition is wrong, edit the **FEN** box (e.g. full FEN `rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1`) and tap **Analisar FEN escrito**.
10. Tap **X** to stop screen capture and the overlay.

## Limits

- **Not a finished port of the TensorFlow detector**: this uses calibration-based visual templates, so recognition may fail with piece themes, animations, highlights, board crops, scaling, or overlay insets. Always check the recognized FEN. It may need recalibration.
- Exact legal FEN cannot always be inferred from screenshots: **castling rights, en passant, halfmove clock and move number** require history. As a conservative default, automatic recognition sets castling and en-passant to `-`, so castling moves will not be proposed automatically. The manual field accepts a **full 6-field FEN** to correct this, including castling rights, side to move and en passant.
- The overlay is manual-trigger rather than continuous. It does not interact with the game or detect whose turn it is automatically.
- Stockfish is GPL-3.0. Distributing a modified APK with Stockfish requires complying with that license, including corresponding source obligations.
- Android MediaProjection and overlay privileges vary by version and manufacturer. Screen orientation changes or protected content may invalidate capture until restart.
- The implementation does not access chess.com accounts or use its API.

## Fair play

Chess.com prohibits use of engines to analyze positions during games against other users (including Live and Daily). Use only for personal studies, post-game analysis and games versus computers/bots where engine assistance is allowed.

## Main files

- `MainActivity.java`: user permission flow.
- `OverlayService.java`: foreground service, capture and floating panel.
- `BoardOverlay.java`: touchable alignment frame and move arrow.
- `BoardRecognizer.java`: screenshot piece matching and FEN extraction.
- `FenUtils.java`: FEN validation and board coordinate mapping.
- `UciEngine.java`: ARM64 Stockfish subprocess over UCI protocol.
- `.github/workflows/build-apk.yml`: executable cloud build pipeline.
