package dev.kestrel.chessoverlay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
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
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.View;
import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class OverlayService extends Service {
    public static final String ACTION_START="dev.kestrel.chessoverlay.START";
    private static final int NOTIFICATION_ID=71;
    private static final String CHANNEL="capture_notice";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private WindowManager wm;
    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader reader;
    private BoardOverlay frame;
    private WindowManager.LayoutParams frameParams;
    private LinearLayout toolbar;
    private WindowManager.LayoutParams toolbarParams;
    private TextView status;
    private EditText fenInput;
    private Button editButton,sideButton,turnButton;
    private BoardRecognizer recognizer;
    private boolean editing=true,blackBottom=false,busy=false;
    private char turn='w';
    private volatile boolean shuttingDown=false;

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if(intent==null || !ACTION_START.equals(intent.getAction())) return START_NOT_STICKY;
        if(projection!=null) return START_NOT_STICKY;
        try {
            beginForeground();
            wm=(WindowManager)getSystemService(WINDOW_SERVICE);
            recognizer=new BoardRecognizer(this);
            setupProjection(intent);
            setupOverlay();
            setStatus(recognizer.isCalibrated() ? "Pronto. Alinhe e analise." : "Alinhe o tabuleiro inicial e calibre.");
        } catch(Exception e) {
            android.util.Log.e("KestrelChess","init failure",e);
            stopSelf();
        }
        return START_NOT_STICKY;
    }
    private void beginForeground() {
        NotificationManager manager=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Análise de tabuleiro",
            NotificationManager.IMPORTANCE_LOW);
        manager.createNotificationChannel(channel);
        Notification note=new Notification.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Kestrel Chess Overlay")
            .setContentText("Compartilhamento de tela ativo — abra o overlay para parar")
            .setOngoing(true).build();
        if(Build.VERSION.SDK_INT>=29)
            startForeground(NOTIFICATION_ID,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(NOTIFICATION_ID,note);
    }
    private void setupProjection(Intent startIntent) {
        Intent permission=(Intent) startIntent.getParcelableExtra("projectionData");
        if(permission==null) throw new IllegalArgumentException("Autorização ausente");
        int result=startIntent.getIntExtra("code",0);
        MediaProjectionManager manager=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
        projection=manager.getMediaProjection(result,permission);
        if(projection==null) throw new IllegalStateException("Captura negada");
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() {
                if(!shuttingDown) main.post(() -> stopSelf());
            }
        },main);
        DisplayMetrics metrics=new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(metrics);
        int width=metrics.widthPixels,height=metrics.heightPixels;
        reader=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,3);
        virtualDisplay=projection.createVirtualDisplay("KestrelStudyCapture",width,height,metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,main);
    }
    private Button makeButton(String title,Runnable callback) {
        Button b=new Button(this);
        b.setText(title);
        b.setTextSize(11);
        b.setAllCaps(false);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(8,2,8,2);
        b.setOnClickListener(v -> callback.run());
        return b;
    }
    private void setupOverlay() {
        DisplayMetrics metrics=new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(metrics);
        int boardSize=(int)(Math.min(metrics.widthPixels,metrics.heightPixels)*.75f);
        frameParams=new WindowManager.LayoutParams(boardSize,boardSize,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT);
        frameParams.gravity=Gravity.TOP|Gravity.LEFT;
        frameParams.x=(metrics.widthPixels-boardSize)/2;
        frameParams.y=(metrics.heightPixels-boardSize)/2;
        frame=new BoardOverlay(this,wm,frameParams);
        wm.addView(frame,frameParams);

        toolbar=new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.VERTICAL);
        toolbar.setPadding(8,5,8,5);
        toolbar.setBackgroundColor(Color.argb(230,20,28,37));
        status=new TextView(this);
        status.setTextSize(12);
        status.setTextColor(Color.WHITE);
        status.setText("Preparando...");
        toolbar.addView(status);
        LinearLayout row1=new LinearLayout(this);
        editButton=makeButton("Trancar",this::toggleEdit);
        row1.addView(editButton);
        row1.addView(makeButton("Calibrar",this::calibrate));
        row1.addView(makeButton("Analisar",this::analyzeCaptured));
        toolbar.addView(row1);
        LinearLayout row2=new LinearLayout(this);
        sideButton=makeButton("Brancas abaixo",this::switchBoard);
        turnButton=makeButton("Vez: brancas",this::switchTurn);
        row2.addView(sideButton);
        row2.addView(turnButton);
        row2.addView(makeButton("X",this::stopSelf));
        toolbar.addView(row2);
        fenInput=new EditText(this);
        fenInput.setSingleLine(true);
        fenInput.setTextSize(12);
        fenInput.setTextColor(Color.WHITE);
        fenInput.setHintTextColor(Color.LTGRAY);
        fenInput.setHint("FEN (opcional: corrija manualmente)");
        toolbar.addView(fenInput);
        toolbar.addView(makeButton("Analisar FEN escrito",this::analyzeManual));
        toolbarParams=new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        toolbarParams.gravity=Gravity.TOP|Gravity.LEFT;
        toolbarParams.x=12;toolbarParams.y=25;
        toolbarParams.softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN;
        wm.addView(toolbar,toolbarParams);
    }
    private void toggleEdit() {
        editing=!editing;
        frame.setEditing(editing);
        frameParams.flags= editing ? WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE :
           WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
           WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        wm.updateViewLayout(frame,frameParams);
        editButton.setText(editing?"Trancar":"Mover");
    }
    private void switchBoard() {
        blackBottom=!blackBottom;
        frame.setBlackBottom(blackBottom);
        sideButton.setText(blackBottom?"Pretas abaixo":"Brancas abaixo");
        frame.setMove(null);
    }
    private void switchTurn() {
        turn=turn=='w'?'b':'w';
        turnButton.setText(turn=='w'?"Vez: brancas":"Vez: pretas");
        frame.setMove(null);
    }
    private void calibrate() {
        if(busy)return;
        Rect rect=currentBoardRect();
        boolean flip=blackBottom;
        capture(bitmap -> worker.execute(() -> {
            try {
                recognizer.calibrate(bitmap,rect,flip);
                main.post(() -> setStatus("Calibrado! Tranque o quadro."));
            } catch(Exception e) { error(e); }
            finally { bitmap.recycle();main.post(() -> busy=false); }
        }));
    }
    private void analyzeCaptured() {
        if(busy)return;
        Rect rect=currentBoardRect();
        boolean flip=blackBottom;
        char selectedTurn=turn;
        capture(bitmap -> worker.execute(() -> {
            try {
                String board=recognizer.recognize(bitmap,rect,flip);
                String fen=FenUtils.fullFen(board,selectedTurn);
                main.post(() -> fenInput.setText(fen));
                analyzeFen(fen);
            } catch(Exception e) { error(e); }
            finally { bitmap.recycle();main.post(() -> busy=false); }
        }));
    }
    private void analyzeManual() {
        if(busy)return;
        String raw=fenInput.getText().toString().trim();
        char selectedTurn=turn;
        busy=true;
        setStatus("Calculando posição manual...");
        worker.execute(() -> {
            try { analyzeFen(FenUtils.parseFenInput(raw,selectedTurn)); }
            catch(Exception e) { error(e); }
            finally { main.post(() -> busy=false); }
        });
    }
    private void analyzeFen(String fen) throws Exception {
        String move=UciEngine.bestMove(this,fen);
        main.post(() -> {
            frame.setMove(move);
            setStatus("Stockfish: " + move + " | Vez: " + (turn=='w'?"brancas":"pretas"));
        });
    }
    private Rect currentBoardRect() {
        int[] position=new int[2];
        frame.getLocationOnScreen(position);
        int width=frame.getWidth();
        return new Rect(position[0],position[1],position[0]+width,position[1]+width);
    }
    private void setStatus(String s) { if(status!=null) status.setText(s); }
    private void error(Exception e) { main.post(() -> setStatus("Erro: " + e.getMessage())); }

    private interface BitmapCallback { void onBitmap(Bitmap bitmap); }
    private void capture(BitmapCallback callback) {
        if(busy)return;
        busy=true;
        setStatus("Capturando (overlay oculto)...");
        // Remove any queued frames containing the visible overlay.
        if(reader!=null) {
            Image stale=reader.acquireLatestImage();
            if(stale!=null) stale.close();
        }
        frame.setVisibility(View.INVISIBLE);
        toolbar.setVisibility(View.INVISIBLE);
        main.postDelayed(() -> {
            Bitmap bitmap=null;
            try {
                bitmap=latestBitmap();
                if(bitmap==null) throw new IllegalStateException("Sem quadro da captura. Tente novamente.");
            } catch(Exception e) {
                error(e);
                busy=false;
            } finally {
                frame.setVisibility(View.VISIBLE);
                toolbar.setVisibility(View.VISIBLE);
            }
            if(bitmap!=null) callback.onBitmap(bitmap);
        },650);
    }
    private Bitmap latestBitmap() {
        if(reader==null) return null;
        Image image=reader.acquireLatestImage();
        if(image==null) return null;
        try {
            Image.Plane plane=image.getPlanes()[0];
            ByteBuffer buffer=plane.getBuffer();
            int stride=plane.getRowStride(),pixelStride=plane.getPixelStride();
            int width=image.getWidth(),height=image.getHeight();
            if(pixelStride!=4) throw new IllegalStateException("Formato de pixel incompatível");
            Bitmap padded=Bitmap.createBitmap(stride/pixelStride,height,Bitmap.Config.ARGB_8888);
            padded.copyPixelsFromBuffer(buffer);
            Bitmap cropped=Bitmap.createBitmap(padded,0,0,width,height);
            if(cropped!=padded) padded.recycle();
            return cropped;
        } finally { image.close(); }
    }
    @Override public void onDestroy() {
        shuttingDown=true;
        if(frame!=null && wm!=null) { try {wm.removeView(frame);}catch(Exception ignored){} }
        if(toolbar!=null && wm!=null) { try {wm.removeView(toolbar);}catch(Exception ignored){} }
        if(virtualDisplay!=null) virtualDisplay.release();
        if(reader!=null) reader.close();
        if(projection!=null) projection.stop();
        worker.shutdownNow();
        super.onDestroy();
    }
}
