package dev.kestrel.chessoverlay;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;

/** Finds a classic green Chess.com-style board; estimates which army is at the bottom.
 *  No OCR, no network or account access. This is a visual heuristic, not a neural detector. */
public final class BoardLocator {
    private BoardLocator() {}

    public static final class Result {
        public final Rect bounds;
        public final boolean blackBottom;
        public final boolean reliableOrientation;
        public final float match;
        Result(Rect r, boolean black, boolean reliable, float score) {
            bounds=r;blackBottom=black;reliableOrientation=reliable;match=score;
        }
    }

    public static Result locate(Bitmap bitmap, Boolean previousBlackBottom) {
        int width=bitmap.getWidth(),height=bitmap.getHeight();
        if(width<320 || height<320) throw new IllegalStateException("Imagem muito pequena");
        float bestScore=-100000f;
        Rect best=null;
        // The visible board is usually almost screen-wide, but allow narrower layouts.
        float[] fractions={1f,.97f,.94f,.90f,.85f,.80f,.75f};
        for(float fraction:fractions) {
            int side=Math.min((int)(width*fraction),height);
            if(side<240)continue;
            int xStep=Math.max(8,side/30);
            int yStep=Math.max(4,side/120);
            for(int left=0;left<=width-side;left+=xStep) {
                for(int top=0;top<=height-side;top+=yStep) {
                    float score=checkerScore(bitmap,left,top,side);
                    if(score>bestScore) { bestScore=score; best=new Rect(left,top,left+side,top+side); }
                }
            }
            // Also test centered and right-aligned for non-divisible steps.
            for(int left:new int[]{(width-side)/2,width-side}) {
                if(left<0)continue;
                for(int top=0;top<=height-side;top+=yStep) {
                    float score=checkerScore(bitmap,left,top,side);
                    if(score>bestScore) {bestScore=score;best=new Rect(left,top,left+side,top+side);}
                }
            }
        }
        // Refine a coarse grid match to single-pixel accuracy.
        if(best!=null) {
            int size=best.width();
            int loX=Math.max(0,best.left-14),hiX=Math.min(width-size,best.left+14);
            int loY=Math.max(0,best.top-14),hiY=Math.min(height-size,best.top+14);
            for(int x=loX;x<=hiX;x++) for(int y=loY;y<=hiY;y++) {
                float score=checkerScore(bitmap,x,y,size);
                if(score>bestScore) {bestScore=score;best=new Rect(x,y,x+size,y+size);}
            }
        }
        // Snap the upper boundary to a visible horizontal edge when one exists.
        if(best!=null) {
            float bestEdge=0f;
            int edgeTop=best.top;
            for(int y=Math.max(3,best.top-14);y<=Math.min(height-best.width(),best.top+14);y++) {
                if(checkerScore(bitmap,best.left,y,best.width())<bestScore-8f)continue;
                float edge=edgeContrast(bitmap,best.left,y,best.width());
                if(edge>bestEdge) {bestEdge=edge;edgeTop=y;}
            }
            if(bestEdge>35f)best=new Rect(best.left,edgeTop,best.right,edgeTop+best.width());
        }
        // Each 64-square grid contributes four probes; at least 72% must match.
        if(best==null || bestScore<175f) {
            throw new IllegalStateException("Tabuleiro verde não encontrado. Abra o tabuleiro inteiro, sem animações.");
        }
        Orientation orientation=orientation(bitmap,best);
        boolean useBlack=orientation.reliable ? orientation.black : Boolean.TRUE.equals(previousBlackBottom);
        return new Result(best,useBlack,orientation.reliable,bestScore/256f);
    }

    private static float edgeContrast(Bitmap bmp,int left,int top,int size) {
        if(top<3)return 0;
        float diff=0;
        for(int col=0;col<8;col++) {
            int x=(int)(left+(col+.10f)*size/8f);
            int a=bmp.getPixel(x,top-2),b=bmp.getPixel(x,top+2);
            diff+=(Math.abs(Color.red(a)-Color.red(b))+
                Math.abs(Color.green(a)-Color.green(b))+
                Math.abs(Color.blue(a)-Color.blue(b)))/3f;
        }
        return diff/8f;
    }

    private static float checkerScore(Bitmap bmp,int left,int top,int size) {
        float sq=size/8f;
        int good=0,wrong=0;
        for(int r=0;r<8;r++) for(int c=0;c<8;c++) {
            boolean light=(r+c)%2==0;
            for(float[] sample:PROBES) {
                int x=(int)(left+(c+sample[0])*sq),y=(int)(top+(r+sample[1])*sq);
                int kind=classifyBoardColor(bmp.getPixel(x,y));
                if(kind==(light?1:2))good++;
                else if(kind!=0)wrong++;
            }
        }
        return good-wrong*.75f;
    }
    private static final float[][] PROBES={{.09f,.09f},{.86f,.11f},{.10f,.86f},{.89f,.89f}};

    private static int classifyBoardColor(int p) {
        int r=Color.red(p),g=Color.green(p),b=Color.blue(p);
        if(r>189 && g>189 && b>142 && Math.abs(r-g)<22 && r-b>=0 && r-b<65)return 1;
        if(r>40 && r<210 && g-r>10 && g-b>27 && b>40 && b<180)return 2;
        return 0;
    }

    private static final class Orientation {
        final boolean black,reliable;
        Orientation(boolean b,boolean r) {black=b;reliable=r;}
    }
    private static Orientation orientation(Bitmap bmp,Rect board) {
        int topWhite=0,topBlack=0,bottomWhite=0,bottomBlack=0;
        for(int row:new int[]{0,1,6,7}) for(int col=0;col<8;col++) {
            int[] counts=piecePixels(bmp,board,row,col);
            if(row<2) {topWhite+=counts[0];topBlack+=counts[1];}
            else {bottomWhite+=counts[0];bottomBlack+=counts[1];}
        }
        int blackOnBottom=topWhite+bottomBlack;
        int whiteOnBottom=bottomWhite+topBlack;
        boolean black=blackOnBottom>whiteOnBottom;
        int margin=Math.abs(blackOnBottom-whiteOnBottom);
        int total=Math.max(1,blackOnBottom+whiteOnBottom);
        return new Orientation(black,margin>250 && margin>(total*.22f));
    }

    /** Counts near-neutral white and charcoal pixels in square interiors. */
    private static int[] piecePixels(Bitmap bmp, Rect board, int row, int col) {
        float sq=board.width()/8f;
        int white=0,black=0;
        for(int y=0;y<14;y++) for(int x=0;x<14;x++) {
            int px=(int)(board.left+(col+.20f+.60f*x/13f)*sq);
            int py=(int)(board.top+(row+.20f+.60f*y/13f)*sq);
            int p=bmp.getPixel(px,py);
            int r=Color.red(p),g=Color.green(p),b=Color.blue(p);
            int hi=Math.max(r,Math.max(g,b)),lo=Math.min(r,Math.min(g,b));
            if(lo>214 && hi-lo<35)white++;
            if(hi<115 && hi-lo<28)black++;
        }
        return new int[]{white,black};
    }

    /** Detects an untouched initial set-up before creating templates. */
    public static boolean appearsToBeStartingPosition(Bitmap bmp, Rect board) {
        int home=0,center=0;
        for(int row=0;row<8;row++) for(int col=0;col<8;col++) {
            int[] counts=piecePixels(bmp,board,row,col);
            boolean occupied=counts[0]>=22 || counts[1]>=22;
            if(row<2 || row>5) {if(occupied)home++;}
            else if(occupied)center++;
        }
        return home>=30 && center==0;
    }
}
