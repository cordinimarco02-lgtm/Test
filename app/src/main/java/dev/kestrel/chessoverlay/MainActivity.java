package dev.kestrel.chessoverlay;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    private static final int REQUEST_CAPTURE = 441;
    private static final int REQUEST_OVERLAY = 442;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32,48,32,32);
        root.setBackgroundColor(Color.rgb(17,22,30));
        TextView heading = new TextView(this);
        heading.setText("Kestrel Chess Overlay");
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(24);
        root.addView(heading);
        TextView text = new TextView(this);
        text.setText("Modo estudo / partidas contra bots.\n\n" +
            "1. Permita aparecer sobre outros apps e capturar a tela inteira.\n" +
            "2. Abra uma posição inicial limpa em um tabuleiro verde.\n" +
            "3. A localização, orientação e calibração são automáticas.\n" +
            "4. Uma seta aponta o melhor lance do lado a jogar.\n" +
            "5. Se abrir no meio de uma partida, informe manualmente a vez em Opções.\n\n" +
            "A análise automática depende de conhecer as peças. Na primeira vez, exiba as 32 peças na posição inicial. " +
            "A vez de jogar é rastreada a partir desse ponto e não pode ser deduzida com certeza de uma imagem isolada.\n\n" +
            "Uso apenas para treinamento e partidas contra computador; não use em jogos competitivos contra pessoas.");
        text.setTextColor(Color.LTGRAY);
        text.setTextSize(16);
        text.setPadding(0,18,0,22);
        root.addView(text);
        Button start = new Button(this);
        start.setText("Iniciar overlay e captura");
        root.addView(start);
        start.setOnClickListener(v -> requestOverlay());
        Button stop = new Button(this);
        stop.setText("Parar overlay");
        root.addView(stop);
        stop.setOnClickListener(v -> stopService(new Intent(this, OverlayService.class)));
        setContentView(root);
    }

    private void requestOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()));
            startActivityForResult(intent, REQUEST_OVERLAY);
        } else requestProjection();
    }
    private void requestProjection() {
        MediaProjectionManager manager = (MediaProjectionManager)
            getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_CAPTURE);
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_OVERLAY) {
            if (Settings.canDrawOverlays(this)) requestProjection();
        } else if (requestCode == REQUEST_CAPTURE && resultCode == RESULT_OK && data != null) {
            Intent service = new Intent(this, OverlayService.class);
            service.setAction(OverlayService.ACTION_START);
            service.putExtra("code", resultCode);
            service.putExtra("projectionData", data);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
            else startService(service);
            moveTaskToBack(true);
        }
    }
}
