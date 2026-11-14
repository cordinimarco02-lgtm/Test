package dev.kestrel.chessoverlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/** Transparent draggable board frame with annotated UCI arrow. */
public final class BoardOverlay extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final WindowManager manager;
    private final WindowManager.LayoutParams params;
    private boolean editing = true;
    private boolean blackBottom = false;
    private String move = null;
    private float downX,downY;
    private int originalX, originalY, originalSize;
    private boolean resizing;

    BoardOverlay(Context context, WindowManager wm, WindowManager.LayoutParams lp) {
        super(context); manager=wm; params=lp;
        setBackgroundColor(Color.TRANSPARENT);
    }
    public void setEditing(boolean enabled) { editing=enabled; invalidate(); }
    public void setBlackBottom(boolean value) { blackBottom=value; invalidate(); }
    public void setMove(String uci) { move=uci; invalidate(); }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int side=Math.min(getWidth(),getHeight());
        if(editing) {
            paint.setColor(Color.argb(210,36,223,154));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5);
            canvas.drawRect(3,3,side-3,side-3,paint);
            paint.setStrokeWidth(1.5f);
            paint.setColor(Color.argb(120,70,220,165));
            for(int i=1;i<8;i++) {
                float p=side*i/8f;
                canvas.drawLine(p,0,p,side,paint);
                canvas.drawLine(0,p,side,p,paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(36,223,154));
            canvas.drawRect(side-42,side-42,side,side,paint);
            paint.setColor(Color.BLACK);
            paint.setTextSize(14f);
            canvas.drawText("↘", side-29,side-15,paint);
        }
        if(move!=null) {
            try {
                int[] cells=FenUtils.uciToBoardIndex(move,blackBottom);
                float sq=side/8f;
                float x1=(cells[0]+.5f)*sq, y1=(cells[1]+.5f)*sq;
                float x2=(cells[2]+.5f)*sq, y2=(cells[3]+.5f)*sq;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(Math.max(7,sq*.14f));
                paint.setColor(Color.argb(220,255,185,52));
                canvas.drawLine(x1,y1,x2,y2,paint);
                paint.setStyle(Paint.Style.FILL);
                float angle=(float)Math.atan2(y2-y1,x2-x1);
                float len=Math.min(25,sq*.33f);
                float a1=angle+2.55f,a2=angle-2.55f;
                float[] xs={x2,x2+len*(float)Math.cos(a1),x2+len*(float)Math.cos(a2)};
                float[] ys={y2,y2+len*(float)Math.sin(a1),y2+len*(float)Math.sin(a2)};
                android.graphics.Path head=new android.graphics.Path();
                head.moveTo(xs[0],ys[0]);head.lineTo(xs[1],ys[1]);head.lineTo(xs[2],ys[2]);
                head.close();canvas.drawPath(head,paint);
            } catch(Exception ignored) { }
        }
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if(!editing) return false;
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX=e.getRawX();downY=e.getRawY();
                originalX=params.x;originalY=params.y;originalSize=params.width;
                resizing=e.getX()>getWidth()-76 && e.getY()>getHeight()-76;
                return true;
            case MotionEvent.ACTION_MOVE:
                int dx=Math.round(e.getRawX()-downX),dy=Math.round(e.getRawY()-downY);
                if(resizing) {
                    int size=Math.max(200,Math.min(1200,originalSize+Math.max(dx,dy)));
                    params.width=size;params.height=size;
                } else { params.x=originalX+dx; params.y=originalY+dy; }
                manager.updateViewLayout(this,params);
                invalidate();
                return true;
            default:return true;
        }
    }
}
