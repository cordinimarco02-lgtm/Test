package dev.kestrel.chessoverlay;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Visual template matcher calibrated to the exact board theme and square size.
 *  Intended for study positions, not for screen-agnostic OCR. */
public final class BoardRecognizer {
    private static final int SIDE = 24;
    private static final int DIM = SIDE * SIDE;
    private static final String FILE_NAME = "piece_models_v1.bin";
    private final Context context;
    private final List<Model> models = new ArrayList<>();

    static final class Model {
        final char piece;
        final float[] features;
        Model(char p, float[] f) { piece=p; features=f; }
    }
    public BoardRecognizer(Context context) {
        this.context = context.getApplicationContext();
        load();
    }
    public boolean isCalibrated() { return !models.isEmpty(); }

    public void clearCalibration() {
        models.clear();
        File file = new File(context.getFilesDir(), FILE_NAME);
        if (file.exists() && !file.delete()) {
            android.util.Log.w("KestrelChess", "Could not delete old calibration; memory reset anyway");
        }
    }

    public void calibrate(Bitmap capture, Rect bounds, boolean blackBottom) throws Exception {
        if (capture == null) throw new IllegalArgumentException("Sem captura de tela");
        List<Model> next = new ArrayList<>();
        for (int row=0; row<8; row++) for (int col=0; col<8; col++) {
            char expected = expectedPiece(row,col,blackBottom);
            if (expected != '.') next.add(new Model(expected, extract(capture,bounds,row,col)));
        }
        if (next.size()!=32) throw new IllegalStateException("Falha na calibração");
        File dst = new File(context.getFilesDir(), FILE_NAME);
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(dst))) {
            out.writeInt(0x43484f31);
            out.writeInt(next.size());
            for (Model model: next) {
                out.writeChar(model.piece);
                for (float f:model.features) out.writeFloat(f);
            }
        }
        models.clear();
        models.addAll(next);
    }
    private void load() {
        File file = new File(context.getFilesDir(), FILE_NAME);
        if (!file.exists()) return;
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            if (in.readInt()!=0x43484f31) return;
            int count=in.readInt();
            if (count!=32) return;
            for (int i=0;i<count;i++) {
                char piece=in.readChar();
                float[] f=new float[DIM];
                for (int j=0;j<DIM;j++) f[j]=in.readFloat();
                models.add(new Model(piece,f));
            }
        } catch (Exception ignored) { models.clear(); }
    }
    /** Returns FEN board portion. Reject positions lacking kings. */
    public String recognize(Bitmap image, Rect bounds, boolean blackBottom) {
        if (models.isEmpty()) throw new IllegalStateException("Calibre na posição inicial primeiro");
        char[][] screen = new char[8][8];
        int uncertain = 0;
        for(int row=0;row<8;row++) for(int col=0;col<8;col++) {
            float[] features=extract(image,bounds,row,col);
            int count=0;
            for(float f:features) if(f>0) count++;
            if(count<18) { screen[row][col]='.'; continue; }
            double best=Double.MAX_VALUE, second=Double.MAX_VALUE;
            char piece='?';
            for(Model model:models) {
                double err=0;
                for(int k=0;k<DIM;k++) {
                    double d=features[k]-model.features[k];
                    err+=d*d;
                }
                if(err<best) { second=best; best=err; piece=model.piece; }
                else if(err<second) second=err;
            }
            screen[row][col]=piece;
            if(best/DIM>0.43) uncertain++;
        }
        StringBuilder fen=new StringBuilder();
        for (int row=0;row<8;row++) {
            int empty=0;
            for(int col=0;col<8;col++) {
                char piece=blackBottom ? screen[7-row][7-col] : screen[row][col];
                if(piece=='.') empty++;
                else {
                    if(empty>0) { fen.append(empty); empty=0; }
                    fen.append(piece);
                }
            }
            if(empty>0) fen.append(empty);
            if(row!=7) fen.append('/');
        }
        if(uncertain>=5) throw new IllegalArgumentException(
            "Reconhecimento incerto ("+uncertain+" casas). Recalibre ou ajuste o enquadramento.");
        return fen.toString();
    }

    private char expectedPiece(int row, int col, boolean blackBottom) {
        String back = blackBottom ? "rnbkqbnr" : "rnbqkbnr";
        if(row==0) return blackBottom ? Character.toUpperCase(back.charAt(col)) : back.charAt(col);
        if(row==1) return blackBottom ? 'P' : 'p';
        if(row==6) return blackBottom ? 'p' : 'P';
        if(row==7) return blackBottom ? back.charAt(col) : Character.toUpperCase(back.charAt(col));
        return '.';
    }

    /** Center crop + tile-local background correction. Excludes coordinates around edges. */
    private float[] extract(Bitmap bitmap, Rect board, int row, int col) {
        int width=Math.min(board.width(),board.height());
        if(width<160) throw new IllegalArgumentException("Moldura muito pequena");
        if(board.left<0 || board.top<0 || board.left+width>bitmap.getWidth() ||
            board.top+width>bitmap.getHeight())
            throw new IllegalArgumentException("Moldura fora da captura. Ajuste a posição.");
        float sq=width/8f;
        float left=board.left+col*sq;
        float top=board.top+row*sq;
        int[] background = new int[]{
            pixel(bitmap,left+sq*.06f, top+sq*.06f),
            pixel(bitmap,left+sq*.94f, top+sq*.06f),
            pixel(bitmap,left+sq*.06f, top+sq*.94f),
            pixel(bitmap,left+sq*.94f, top+sq*.94f)};
        float br=0,bg=0,bb=0;
        for(int p:background) { br+=(p>>16)&255; bg+=(p>>8)&255; bb+=p&255; }
        br/=4; bg/=4; bb/=4;
        float[] result=new float[DIM];
        for (int y=0;y<SIDE;y++) for (int x=0;x<SIDE;x++) {
            float px=left + sq*(.13f + .74f*(x+.5f)/SIDE);
            float py=top + sq*(.13f + .74f*(y+.5f)/SIDE);
            int p=pixel(bitmap,px,py);
            int r=(p>>16)&255,g=(p>>8)&255,b=p&255;
            float difference=(Math.abs(r-br)+Math.abs(g-bg)+Math.abs(b-bb))/3;
            if(difference>=24) {
                float luminance=(.2126f*r+.7152f*g+.0722f*b)/255f;
                result[y*SIDE+x]=.6f + luminance;
            }
        }
        return result;
    }
    private static int pixel(Bitmap bmp,float x,float y) {
        int ix=Math.max(0,Math.min(bmp.getWidth()-1,(int)x));
        int iy=Math.max(0,Math.min(bmp.getHeight()-1,(int)y));
        return bmp.getPixel(ix,iy);
    }
}
