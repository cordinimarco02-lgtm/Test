package dev.kestrel.chessoverlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.View;

/** Transparent, input-pass-through, whole-screen annotation canvas. */
public final class BoardOverlay extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private Rect board;
    private boolean blackBottom;
    private String move;
    private boolean showOutline;

    BoardOverlay(Context context) {super(context);setBackgroundColor(Color.TRANSPARENT);}

    public void setBoard(Rect bounds,boolean black) {
        board=bounds==null?null:new Rect(bounds);blackBottom=black;invalidate();
    }
    public void setMove(String uci) {move=uci;invalidate();}
    public void setShowOutline(boolean outline) {showOutline=outline;invalidate();}

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if(board==null)return;
        int[] origin=new int[2];getLocationOnScreen(origin);
        float bx=board.left-origin[0],by=board.top-origin[1],side=board.width();
        float sq=side/8f;
        if(showOutline) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(Color.argb(210,0,225,150));
            paint.setStrokeWidth(3f);
            canvas.drawRect(bx,by,bx+side,by+side,paint);
        }
        if(move==null)return;
        try {
            int[] squares=FenUtils.uciToBoardIndex(move,blackBottom);
            float x1=bx+(squares[0]+.5f)*sq,y1=by+(squares[1]+.5f)*sq;
            float x2=bx+(squares[2]+.5f)*sq,y2=by+(squares[3]+.5f)*sq;
            // Shadow makes the arrow readable on both green and light tiles.
            paint.setStrokeCap(Paint.Cap.ROUND);paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(9f,sq*.16f));
            paint.setColor(Color.argb(190,0,0,0));canvas.drawLine(x1,y1,x2,y2,paint);
            paint.setStrokeWidth(Math.max(6f,sq*.11f));
            paint.setColor(Color.argb(245,255,177,25));canvas.drawLine(x1,y1,x2,y2,paint);
            Path arrow=new Path();
            float angle=(float)Math.atan2(y2-y1,x2-x1);
            float len=Math.max(16f,sq*.35f);
            float a1=angle+2.55f,a2=angle-2.55f;
            arrow.moveTo(x2,y2);
            arrow.lineTo(x2+len*(float)Math.cos(a1),y2+len*(float)Math.sin(a1));
            arrow.lineTo(x2+len*(float)Math.cos(a2),y2+len*(float)Math.sin(a2));
            arrow.close();
            paint.setStyle(Paint.Style.FILL);paint.setColor(Color.argb(245,255,177,25));
            canvas.drawPath(arrow,paint);
            paint.setColor(Color.argb(80,255,177,25));
            canvas.drawCircle(x1,y1,sq*.22f,paint);
        } catch(IllegalArgumentException ignored) { }
    }
}
