package dev.kestrel.chessoverlay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Entire-screen transparent study overlay. The board is detected from capture frames. */
public final class OverlayService extends Service {
    public static final String ACTION_START="dev.kestrel.chessoverlay.START";
    private static final int NOTIFICATION_ID=71;
    private static final String CHANNEL="capture_notice";
    private static final long SCAN_INTERVAL_MS=1750L;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private WindowManager wm;
    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader reader;
    private BoardOverlay overlay;
    private LinearLayout toolbar,extraControls;
    private TextView status;
    private EditText fenInput;
    private Button autoButton,turnButton;
    private BoardRecognizer recognizer;
    private boolean autoEnabled=true,busy=false,blackBottom=false,turnKnown=false;
    private boolean shuttingDown=false;
    private char turn='w';
    private String lastBoard=null,candidateBoard=null,lastAnalyzedFen=null;
    private int candidateCount=0;
    private Rect lastRect;

    private final Runnable autoScan=new Runnable() {
        @Override public void run() {if(autoEnabled && !shuttingDown) scan();}
    };

    @Override public IBinder onBind(Intent intent) {return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if(intent==null || !ACTION_START.equals(intent.getAction())) return START_NOT_STICKY;
        if(projection!=null) return START_NOT_STICKY;
        try {
            beginForeground();
            wm=(WindowManager)getSystemService(WINDOW_SERVICE);
            recognizer=new BoardRecognizer(this);
            setupProjection(intent);
            setupOverlay();
            setStatus(recognizer.isCalibrated()
                ? "Localizando tabuleiro..." : "Abra a posição inicial de treino para reconhecimento automático");
            scheduleAuto(600);
        } catch(Exception e) {
            android.util.Log.e("KestrelChess","initialization failed",e);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void beginForeground() {
        NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Captura para estudo de xadrez",
            NotificationManager.IMPORTANCE_LOW);
        nm.createNotificationChannel(channel);
        Notification note=new Notification.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Kestrel Chess Overlay")
            .setContentText("Captura de tela ativa — toque no X do painel para parar")
            .setOngoing(true).build();
        if(Build.VERSION.SDK_INT>=29)
            startForeground(NOTIFICATION_ID,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(NOTIFICATION_ID,note);
    }

    private void setupProjection(Intent startIntent) {
        Intent permission=(Intent)startIntent.getParcelableExtra("projectionData");
        if(permission==null) throw new IllegalArgumentException("Autorização de captura ausente");
        MediaProjectionManager mpm=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
        projection=mpm.getMediaProjection(startIntent.getIntExtra("code",0),permission);
        if(projection==null)throw new IllegalStateException("Captura negada");
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop(){if(!shuttingDown) main.post(() -> stopSelf());}
        },main);
        DisplayMetrics dm=new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        reader=ImageReader.newInstance(dm.widthPixels,dm.heightPixels,PixelFormat.RGBA_8888,3);
        virtualDisplay=projection.createVirtualDisplay("KestrelStudyCapture",dm.widthPixels,dm.heightPixels,
            dm.densityDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.getSurface(),null,main);
    }

    private int dp(int value){return (int)(getResources().getDisplayMetrics().density*value+.5f);}
    private Button button(String text,Runnable action) {
        Button b=new Button(this);
        b.setAllCaps(false);b.setText(text);b.setTextSize(10f);
        b.setMinHeight(0);b.setMinimumHeight(0);
        b.setMinWidth(0);b.setMinimumWidth(0);
        b.setPadding(dp(2),0,dp(2),0);
        b.setOnClickListener(v -> action.run());return b;
    }
    private void addButton(LinearLayout row,Button b){row.addView(b,new LinearLayout.LayoutParams(0,dp(37),1f));}

    private void setupOverlay() {
        WindowManager.LayoutParams canvasParams=new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE |
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN |
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        // Android 12+ rejects touches through a full-screen, fully opaque SAW overlay.
        // Keep the window opacity below 0.8, even though its canvas is transparent.
        canvasParams.alpha=.75f;
        canvasParams.gravity=Gravity.TOP|Gravity.LEFT;
        overlay=new BoardOverlay(this);
        wm.addView(overlay,canvasParams);

        toolbar=new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.VERTICAL);
        toolbar.setPadding(dp(4),dp(3),dp(4),dp(3));
        toolbar.setBackgroundColor(Color.argb(228,21,27,37));
        status=new TextView(this);
        status.setTextColor(Color.WHITE);status.setTextSize(11f);
        status.setMaxLines(2);
        status.setPadding(dp(5),dp(1),dp(5),dp(4));
        toolbar.addView(status);
        LinearLayout row=new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        autoButton=button("Auto: ON",this::toggleAuto);
        addButton(row,autoButton);
        addButton(row,button("Analisar",this::scan));
        addButton(row,button("Opções",this::toggleExtra));
        addButton(row,button("X",this::stopSelf));
        toolbar.addView(row);

        extraControls=new LinearLayout(this);
        extraControls.setOrientation(LinearLayout.VERTICAL);
        LinearLayout editRow=new LinearLayout(this);
        editRow.setOrientation(LinearLayout.HORIZONTAL);
        turnButton=button("Vez: ?",this::switchTurn);
        addButton(editRow,turnButton);
        addButton(editRow,button("Nova calibração",this::resetCalibration));
        extraControls.addView(editRow);
        fenInput=new EditText(this);
        fenInput.setSingleLine(true);fenInput.setTextSize(12);
        fenInput.setTextColor(Color.WHITE);fenInput.setHintTextColor(Color.LTGRAY);
        fenInput.setHint("FEN para estudo (opcional)");
        extraControls.addView(fenInput);
        Button manual=button("Analisar FEN escrito",this::analyzeManual);
        extraControls.addView(manual,new LinearLayout.LayoutParams(-1,dp(39)));
        extraControls.setVisibility(View.GONE);
        toolbar.addView(extraControls);

        DisplayMetrics dm=new DisplayMetrics();wm.getDefaultDisplay().getRealMetrics(dm);
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(
            Math.min(dm.widthPixels-dp(12),dp(390)),WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.LEFT;lp.x=dp(6);lp.y=dp(10);
        lp.softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN;
        wm.addView(toolbar,lp);
    }

    private void toggleExtra(){extraControls.setVisibility(extraControls.getVisibility()==View.GONE?View.VISIBLE:View.GONE);}
    private void toggleAuto() {
        autoEnabled=!autoEnabled;
        autoButton.setText(autoEnabled?"Auto: ON":"Auto: OFF");
        main.removeCallbacks(autoScan);
        if(autoEnabled) scheduleAuto(100);
        else setStatus("Automático pausado. Use Analisar para capturar.");
    }
    private void switchTurn() {
        turn=turn=='w'?'b':'w';turnKnown=true;
        turnButton.setText(turn=='w'?"Vez: brancas":"Vez: pretas");
        lastAnalyzedFen=null;
        setStatus("Vez corrigida manualmente: "+(turn=='w'?"brancas":"pretas"));
    }
    private void resetCalibration() {
        recognizer.clearCalibration();
        lastBoard=null;candidateBoard=null;lastAnalyzedFen=null;
        turn='w';turnKnown=false;candidateCount=0;
        turnButton.setText("Vez: ?");
        overlay.setMove(null);
        setStatus("Abra uma posição inicial limpa. O app calibra automaticamente.");
    }
    private void scheduleAuto(long delay) {
        main.removeCallbacks(autoScan);
        if(autoEnabled && !shuttingDown)main.postDelayed(autoScan,delay);
    }

    private void scan() {
        if(busy || shuttingDown)return;
        capture(bitmap -> worker.execute(() -> {
            try {processFrame(bitmap);}
            catch(Exception e){error(e);}
            finally {
                bitmap.recycle();
                main.post(() -> {busy=false;scheduleAuto(SCAN_INTERVAL_MS);});
            }
        }));
    }
    private void processFrame(Bitmap bitmap) throws Exception {
        BoardLocator.Result found=BoardLocator.locate(bitmap,blackBottom);
        Rect board=found.bounds;
        blackBottom=found.blackBottom;
        lastRect=board;
        main.post(() -> {if(overlay!=null)overlay.setBoard(board,found.blackBottom);});
        String side=(found.blackBottom?"pretas":"brancas")+" embaixo";
        if(!recognizer.isCalibrated()) {
            if(BoardLocator.appearsToBeStartingPosition(bitmap,board)) {
                recognizer.calibrate(bitmap,board,found.blackBottom);
                lastBoard=FenUtils.startingPosition();
                candidateBoard=null;candidateCount=0;turn='w';turnKnown=true;
                main.post(() -> {
                    if(turnButton!=null)turnButton.setText("Vez: brancas");
                    setStatus("Calibrado automaticamente! "+side);
                });
            } else {
                main.post(() -> setStatus(side+". Para reconhecer peças, abra primeiro a posição inicial de treino."));
                return;
            }
        }
        String boardFen=recognizer.recognize(bitmap,board,found.blackBottom);
        if(lastBoard==null) {
            lastBoard=boardFen;
            if(boardFen.equals(FenUtils.startingPosition())) {turn='w';turnKnown=true;}
        } else if(!boardFen.equals(lastBoard)) {
            if(boardFen.equals(candidateBoard))candidateCount++;
            else {candidateBoard=boardFen;candidateCount=1;}
            if(candidateCount<2) {
                main.post(() -> setStatus("Confirmando mudança do tabuleiro... "+side));
                return;
            }
            lastBoard=boardFen;candidateBoard=null;candidateCount=0;
            if(turnKnown)turn=turn=='w'?'b':'w';
        } else {candidateBoard=null;candidateCount=0;}
        char activeTurn=turn;
        if(!turnKnown) {
            main.post(() -> setStatus(side+". Abra Opções e defina de quem é a vez (não dedutível de uma imagem)."));
            return;
        }
        main.post(() -> {
            if(turnButton!=null)turnButton.setText(activeTurn=='w'?"Vez: brancas":"Vez: pretas");
        });
        String fen=FenUtils.fullFen(boardFen,activeTurn);
        if(fen.equals(lastAnalyzedFen))return;
        // The visible arrow is informational only; the app never taps the game.
        String move=UciEngine.bestMove(this,fen);
        lastAnalyzedFen=fen;
        main.post(() -> {
            if(overlay!=null)overlay.setMove(move);
            setStatus(side+" | "+(activeTurn=='w'?"brancas":"pretas")+" jogam | "+move);
        });
    }

    private void analyzeManual() {
        if(busy)return;
        String raw=fenInput.getText().toString().trim();
        autoEnabled=false;
        autoButton.setText("Auto: OFF");
        main.removeCallbacks(autoScan);
        busy=true;
        worker.execute(() -> {
            try {
                String fen=FenUtils.parseFenInput(raw,turn);
                String move=UciEngine.bestMove(this,fen);
                main.post(() -> {
                    overlay.setMove(move);
                    setStatus("FEN manual: "+move+" (seta no último tabuleiro detectado)");
                });
            } catch(Exception e) {error(e);}
            finally {main.post(() -> {busy=false;scheduleAuto(SCAN_INTERVAL_MS);});}
        });
    }

    private void setStatus(String message){if(status!=null)status.setText(message);}
    private void error(Exception e){main.post(() -> {overlay.setMove(null);setStatus("Erro: "+e.getMessage());});}

    private interface BitmapCallback {void onBitmap(Bitmap bitmap);}
    private void capture(BitmapCallback callback) {
        if(busy || shuttingDown)return;
        busy=true;
        setStatus("Lendo tabuleiro...");
        if(reader!=null) {Image old=reader.acquireLatestImage();if(old!=null)old.close();}
        overlay.setVisibility(View.INVISIBLE);
        toolbar.setVisibility(View.INVISIBLE);
        main.postDelayed(() -> {
            Bitmap bitmap=null;
            try {
                bitmap=latestBitmap();
                if(bitmap==null)throw new IllegalStateException("Captura vazia. Reabra o overlay.");
            } catch(Exception e) {error(e);busy=false;scheduleAuto(SCAN_INTERVAL_MS);}
            finally {
                if(overlay!=null)overlay.setVisibility(View.VISIBLE);
                if(toolbar!=null)toolbar.setVisibility(View.VISIBLE);
            }
            if(bitmap!=null)callback.onBitmap(bitmap);
        },260);
    }
    private Bitmap latestBitmap() {
        if(reader==null)return null;
        Image image=reader.acquireLatestImage();
        if(image==null)return null;
        try {
            Image.Plane plane=image.getPlanes()[0];
            ByteBuffer data=plane.getBuffer();
            int stride=plane.getRowStride(),pixStride=plane.getPixelStride();
            if(pixStride!=4)throw new IllegalStateException("Formato de captura incompatível");
            Bitmap padded=Bitmap.createBitmap(stride/pixStride,image.getHeight(),Bitmap.Config.ARGB_8888);
            padded.copyPixelsFromBuffer(data);
            Bitmap cropped=Bitmap.createBitmap(padded,0,0,image.getWidth(),image.getHeight());
            if(cropped!=padded)padded.recycle();
            return cropped;
        } finally {image.close();}
    }
    @Override public void onDestroy() {
        shuttingDown=true;autoEnabled=false;main.removeCallbacks(autoScan);
        if(overlay!=null && wm!=null)try{wm.removeView(overlay);}catch(Exception ignored){}
        if(toolbar!=null && wm!=null)try{wm.removeView(toolbar);}catch(Exception ignored){}
        if(virtualDisplay!=null)virtualDisplay.release();
        if(reader!=null)reader.close();
        if(projection!=null)projection.stop();
        worker.shutdownNow();super.onDestroy();
    }
}
