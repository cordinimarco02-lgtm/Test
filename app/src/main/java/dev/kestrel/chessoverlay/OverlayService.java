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
import android.speech.tts.TextToSpeech;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Manual, on-demand chess position analysis for study/bot games. No polling or game input. */
public final class OverlayService extends Service {
    public static final String ACTION_START="dev.kestrel.chessoverlay.START";
    private static final int NOTIFICATION_ID=71;
    private static final String CHANNEL="capture_notice";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private WindowManager windowManager;
    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader reader;
    private LinearLayout toolbar,extraControls;
    private TextView status;
    private EditText fenInput;
    private Button turnButton,analyzeButton,calibrateButton;
    private BoardRecognizer recognizer;
    private TextToSpeech speaker;
    private volatile boolean voiceReady=false;
    private boolean busy=false,shuttingDown=false,blackBottom=false,manualTurn=false;
    private char turn='w';

    @Override public IBinder onBind(Intent intent) {return null;}

    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if(intent==null || !ACTION_START.equals(intent.getAction())) return START_NOT_STICKY;
        if(projection!=null) return START_NOT_STICKY;
        try {
            beginForeground();
            windowManager=(WindowManager)getSystemService(WINDOW_SERVICE);
            recognizer=new BoardRecognizer(this);
            setupProjection(intent);
            setupOverlay();
            speaker=new TextToSpeech(this, result -> {
                if(result==TextToSpeech.SUCCESS && speaker!=null) {
                    int lang=speaker.setLanguage(new Locale("pt","BR"));
                    voiceReady=(lang!=TextToSpeech.LANG_MISSING_DATA && lang!=TextToSpeech.LANG_NOT_SUPPORTED);
                }
            });
            setStatus("Pronto. Toque Analisar posição. Primeira utilização: Calibrar no início da partida.");
        } catch(Exception e) {
            Log.e("KestrelChess","initialization failed",e);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void beginForeground() {
        NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Captura para estudo de xadrez",
            NotificationManager.IMPORTANCE_LOW));
        Notification note=new Notification.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Kestrel Chess Overlay")
            .setContentText("Análise manual: o app só captura ao tocar Analisar ou Calibrar")
            .setOngoing(true).build();
        if(Build.VERSION.SDK_INT>=29)
            startForeground(NOTIFICATION_ID,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(NOTIFICATION_ID,note);
    }

    private void setupProjection(Intent startIntent) {
        Intent permission=(Intent)startIntent.getParcelableExtra("projectionData");
        if(permission==null) throw new IllegalArgumentException("Permissão de captura ausente");
        MediaProjectionManager mpm=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
        projection=mpm.getMediaProjection(startIntent.getIntExtra("code",0),permission);
        if(projection==null)throw new IllegalStateException("Captura negada");
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop(){if(!shuttingDown) main.post(() -> stopSelf());}
        },main);
        DisplayMetrics dm=new DisplayMetrics();
        windowManager.getDefaultDisplay().getRealMetrics(dm);
        reader=ImageReader.newInstance(dm.widthPixels,dm.heightPixels,PixelFormat.RGBA_8888,3);
        virtualDisplay=projection.createVirtualDisplay("KestrelManualStudy",dm.widthPixels,dm.heightPixels,
            dm.densityDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.getSurface(),null,main);
    }

    private int dp(int value){return (int)(getResources().getDisplayMetrics().density*value+.5f);}
    private Button button(String label,Runnable action) {
        Button result=new Button(this);
        result.setAllCaps(false);
        result.setText(label);
        result.setTextSize(12f);
        result.setMinHeight(0);result.setMinimumHeight(0);
        result.setMinWidth(0);result.setMinimumWidth(0);
        result.setOnClickListener(v -> action.run());
        return result;
    }
    private void addButton(LinearLayout row,Button b) {
        row.addView(b,new LinearLayout.LayoutParams(0,dp(43),1f));
    }

    private void setupOverlay() {
        toolbar=new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.VERTICAL);
        toolbar.setPadding(dp(7),dp(6),dp(7),dp(6));
        toolbar.setBackgroundColor(Color.argb(238,19,24,33));
        status=new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(15f);
        status.setMaxLines(4);
        status.setPadding(dp(5),dp(2),dp(5),dp(6));
        toolbar.addView(status);
        LinearLayout row=new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        analyzeButton=button("Analisar posição",()->scan(false));
        calibrateButton=button("Calibrar início",()->scan(true));
        addButton(row,analyzeButton);
        addButton(row,calibrateButton);
        addButton(row,button("Opções",this::toggleExtra));
        addButton(row,button("X",this::stopSelf));
        toolbar.addView(row);

        extraControls=new LinearLayout(this);
        extraControls.setOrientation(LinearLayout.VERTICAL);
        turnButton=button("Vez: meu lado (auto)",this::switchTurn);
        extraControls.addView(turnButton,new LinearLayout.LayoutParams(-1,dp(41)));
        fenInput=new EditText(this);
        fenInput.setSingleLine(true);
        fenInput.setTextSize(12);
        fenInput.setTextColor(Color.WHITE);
        fenInput.setHintTextColor(Color.LTGRAY);
        fenInput.setHint("FEN (opcional, para posições sem calibração)");
        extraControls.addView(fenInput);
        extraControls.addView(button("Analisar FEN digitado",this::analyzeManual),
            new LinearLayout.LayoutParams(-1,dp(40)));
        extraControls.setVisibility(View.GONE);
        toolbar.addView(extraControls);

        DisplayMetrics dm=new DisplayMetrics();
        windowManager.getDefaultDisplay().getRealMetrics(dm);
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(
            Math.min(dm.widthPixels-dp(12),dp(430)),WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.LEFT;
        lp.x=dp(6);lp.y=dp(30);
        lp.softInputMode=WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN;
        windowManager.addView(toolbar,lp);
    }

    private void toggleExtra() {
        extraControls.setVisibility(extraControls.getVisibility()==View.GONE?View.VISIBLE:View.GONE);
    }
    private void switchTurn() {
        if(!manualTurn) {manualTurn=true;turn=blackBottom?'w':'b';}
        else turn=turn=='w'?'b':'w';
        turnButton.setText(turn=='w'?"Vez: brancas (manual)":"Vez: pretas (manual)");
        setStatus("Vez definida: "+(turn=='w'?"brancas":"pretas")+". Toque Analisar posição.");
    }

    private void scan(boolean calibrationRequested) {
        if(busy || shuttingDown)return;
        capture(bitmap -> worker.execute(() -> {
            try {processFrame(bitmap,calibrationRequested);}
            catch(Exception e){error(e);}
            finally {
                bitmap.recycle();
                main.post(() -> {busy=false;setButtonsEnabled(true);});
            }
        }));
    }

    private void processFrame(Bitmap image, boolean calibrate) throws Exception {
        BoardLocator.Result located=BoardLocator.locate(image,blackBottom);
        Rect board=located.bounds;
        blackBottom=located.blackBottom;
        char requestedTurn=manualTurn?turn:(blackBottom?'b':'w');
        main.post(() -> {
            if(!manualTurn && turnButton!=null)
                turnButton.setText("Vez: "+(requestedTurn=='w'?"brancas":"pretas")+" (meu lado)");
        });
        if(calibrate) {
            if(!BoardLocator.appearsToBeStartingPosition(image,board))
                throw new IllegalStateException("Para calibrar, mostre as 32 peças na posição inicial, sem animação.");
            recognizer.calibrate(image,board,blackBottom);
            final String side=blackBottom?"pretas":"brancas";
            main.post(() -> setStatus("Calibração salva! "+side+" embaixo. Agora use Analisar posição."));
            return;
        }
        if(!recognizer.isCalibrated()) {
            if(BoardLocator.appearsToBeStartingPosition(image,board)) {
                recognizer.calibrate(image,board,blackBottom);
            } else throw new IllegalStateException(
                "Calibração ausente: abra uma posição inicial e toque Calibrar início. Para outra posição, use FEN.");
        }
        String position=recognizer.recognize(image,board,blackBottom);
        String fullFen=FenUtils.fullFen(position,requestedTurn);
        String move=UciEngine.bestMove(this,fullFen);
        showResult(move,blackBottom,requestedTurn,"Tela");
    }

    private void analyzeManual() {
        if(busy || shuttingDown)return;
        String fen=fenInput.getText().toString().trim();
        busy=true;setButtonsEnabled(false);
        setStatus("Analisando FEN digitado...");
        worker.execute(() -> {
            try {
                String full=FenUtils.parseFenInput(fen,manualTurn?turn:(blackBottom?'b':'w'));
                String move=UciEngine.bestMove(this,full);
                String[] p=full.split("\\s+");
                char side=p[1].charAt(0);
                showResult(move,blackBottom,side,"FEN");
            } catch(Exception e){error(e);}
            finally {main.post(() -> {busy=false;setButtonsEnabled(true);});}
        });
    }

    private void showResult(String uci,boolean black,char activeTurn,String origin) {
        String displayed=prettyMove(uci);
        String phrase="Melhor jogada: "+spokenMove(uci);
        main.post(() -> {
            setStatus("Melhor jogada: "+displayed+"\n"+
                origin+" | "+(black?"pretas":"brancas")+" embaixo | análise para "+
                (activeTurn=='w'?"brancas":"pretas"));
            if(voiceReady && speaker!=null)
                speaker.speak(phrase,TextToSpeech.QUEUE_FLUSH,null,"kestrel-move");
        });
    }
    private static String prettyMove(String uci) {
        if(uci==null || uci.length()<4)return String.valueOf(uci);
        String suffix=uci.length()>4?" (promoção: "+promotionName(uci.charAt(4))+")":"";
        return uci.substring(0,2)+" → "+uci.substring(2,4)+suffix;
    }
    private static String spokenMove(String uci) {
        if(uci==null || uci.length()<4)return "indisponível";
        return "de "+uci.charAt(0)+" "+uci.charAt(1)+" para "+uci.charAt(2)+" "+uci.charAt(3)+
            (uci.length()>4?", promovendo para "+promotionName(uci.charAt(4)):"");
    }
    private static String promotionName(char letter) {
        switch(letter) {
            case 'q':return "dama";
            case 'r':return "torre";
            case 'b':return "bispo";
            case 'n':return "cavalo";
            default:return "peça";
        }
    }
    private void setButtonsEnabled(boolean enabled) {
        if(analyzeButton!=null)analyzeButton.setEnabled(enabled);
        if(calibrateButton!=null)calibrateButton.setEnabled(enabled);
    }
    private void setStatus(String message){if(status!=null)status.setText(message);}
    private void error(Exception e) {
        Log.w("KestrelChess","análise não concluída",e);
        main.post(() -> setStatus("Erro: "+e.getMessage()));
    }

    private interface BitmapCallback {void onBitmap(Bitmap bitmap);}
    private void capture(BitmapCallback callback) {
        if(busy || shuttingDown)return;
        busy=true;
        setButtonsEnabled(false);
        setStatus("Capturando uma imagem...");
        try {
            if(reader!=null) {Image old=reader.acquireLatestImage();if(old!=null)old.close();}
        } catch(Exception e) {busy=false;setButtonsEnabled(true);error(e);return;}
        // Hide our own floating window so it cannot cover the top squares in the capture.
        if(toolbar!=null)toolbar.setVisibility(View.INVISIBLE);
        main.postDelayed(() -> {
            Bitmap bitmap=null;
            try {
                bitmap=latestBitmap();
                if(bitmap==null)throw new IllegalStateException("Captura vazia. Selecione a tela inteira e reabra o app.");
            } catch(Exception e) {
                busy=false;setButtonsEnabled(true);error(e);
            } finally {
                if(toolbar!=null)toolbar.setVisibility(View.VISIBLE);
            }
            if(bitmap!=null)callback.onBitmap(bitmap);
        },340);
    }
    private Bitmap latestBitmap() {
        if(reader==null)return null;
        Image image=reader.acquireLatestImage();
        if(image==null)return null;
        try {
            Image.Plane plane=image.getPlanes()[0];
            ByteBuffer data=plane.getBuffer();
            int stride=plane.getRowStride(),pixelStride=plane.getPixelStride();
            if(pixelStride!=4)throw new IllegalStateException("Formato de captura incompatível");
            Bitmap padded=Bitmap.createBitmap(stride/pixelStride,image.getHeight(),Bitmap.Config.ARGB_8888);
            padded.copyPixelsFromBuffer(data);
            Bitmap actual=Bitmap.createBitmap(padded,0,0,image.getWidth(),image.getHeight());
            if(actual!=padded)padded.recycle();
            return actual;
        } finally {image.close();}
    }
    @Override public void onDestroy() {
        shuttingDown=true;
        if(toolbar!=null && windowManager!=null)
            try {windowManager.removeView(toolbar);}catch(Exception ignored){}
        if(speaker!=null){speaker.stop();speaker.shutdown();speaker=null;}
        if(virtualDisplay!=null)virtualDisplay.release();
        if(reader!=null)reader.close();
        if(projection!=null)projection.stop();
        worker.shutdownNow();
        super.onDestroy();
    }
}
