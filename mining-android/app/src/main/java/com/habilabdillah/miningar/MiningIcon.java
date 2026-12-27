package com.habilabdillah.miningar;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Original, lightweight line symbols for the map workspace. 24-unit drawing grid. */
final class MiningIcon extends Drawable {
    private final String kind;
    private final int size;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private int ink;
    MiningIcon(String kind,int size,int color){this.kind=kind;this.size=size;ink=color;}
    void color(int c){ink=c;invalidateSelf();}
    private void line(Canvas c,float... xy){Path path=new Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);c.drawPath(path,p);}
    private void circle(Canvas c,float x,float y,float r){c.drawCircle(x,y,r,p);}
    private void box(Canvas c,float l,float t,float r,float b,float rad){c.drawRoundRect(l,t,r,b,rad,rad,p);}
    @Override public void draw(Canvas c){
        Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
        p.setColor(ink);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.65f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
        switch(kind){
            case "pit":line(c,2,11,7,6,11,9,16,4,22,10);line(c,2,13,8,17,16,17,22,13);line(c,5,17,9,20,15,20,19,17);break;
            case "folder":line(c,3,7,3,5,9,5,12,8,21,8,21,19,3,19,3,7);break;
            case "data":box(c,4,3,17,21,2);line(c,8,8,13,8);line(c,8,12,13,12);line(c,14,16,22,16);line(c,18,12,18,20);break;
            case "map":line(c,3,5,9,3,15,6,21,4,21,19,15,21,9,18,3,20,3,5);line(c,9,3,9,18);line(c,15,6,15,21);break;
            case "cube":line(c,12,2,21,7,21,17,12,22,3,17,3,7,12,2);line(c,3,7,12,12,21,7);line(c,12,12,12,22);break;
            case "ar":line(c,3,9,3,3,9,3);line(c,15,3,21,3,21,9);line(c,21,15,21,21,15,21);line(c,9,21,3,21,3,15);line(c,7,10,12,7,17,10,17,15,12,18,7,15,7,10);line(c,7,10,12,13,17,10);line(c,12,13,12,18);break;
            case "layers":line(c,2,8,12,3,22,8,12,13,2,8);line(c,3,12,12,17,21,12);line(c,3,16,12,21,21,16);break;
            case "raster":box(c,3,4,21,20,2);circle(c,8,9,1.7f);line(c,4,17,10,12,14,16,17,13,21,17);break;
            case "filter":line(c,3,6,21,6);line(c,3,12,21,12);line(c,3,18,21,18);p.setStyle(Paint.Style.FILL);circle(c,8,6,2.5f);circle(c,16,12,2.5f);circle(c,11,18,2.5f);break;
            case "mesh":line(c,12,3,22,20,2,20,12,3);line(c,7,12,17,12,12,20,7,12);break;
            case "ruler":line(c,3,16,16,3,21,8,8,21,3,16);line(c,13,6,16,9);line(c,10,9,12,11);line(c,7,12,10,15);break;
            case "measureline":line(c,4,17,10,7,20,12);circle(c,4,17,2);circle(c,10,7,2);circle(c,20,12,2);break;
            case "polygon":line(c,6,5,18,4,21,15,11,21,3,14,6,5);break;
            case "list":line(c,8,6,21,6);line(c,8,12,21,12);line(c,8,18,21,18);p.setStyle(Paint.Style.FILL);circle(c,3,6,1.4f);circle(c,3,12,1.4f);circle(c,3,18,1.4f);break;
            case "locate":circle(c,12,12,7);line(c,12,1,12,5);line(c,12,19,12,23);line(c,1,12,5,12);line(c,19,12,23,12);p.setStyle(Paint.Style.FILL);circle(c,12,12,2.4f);break;
            case "fit":line(c,3,9,3,3,9,3);line(c,15,3,21,3,21,9);line(c,21,15,21,21,15,21);line(c,9,21,3,21,3,15);circle(c,12,12,3);break;
            case "plus":line(c,12,5,12,19);line(c,5,12,19,12);break;
            case "minus":line(c,5,12,19,12);break;
            case "more":p.setStyle(Paint.Style.FILL);circle(c,5,12,1.55f);circle(c,12,12,1.55f);circle(c,19,12,1.55f);break;
            case "menu":line(c,4,6,20,6);line(c,4,12,20,12);line(c,4,18,14,18);break;
            case "close":line(c,6,6,18,18);line(c,18,6,6,18);break;
            case "chevron":line(c,9,5,15,12,9,19);break;
            case "check":line(c,4,12,10,18,20,6);break;
            case "search":circle(c,10,10,6);line(c,14.5f,14.5f,21,21);break;
            case "save":box(c,3,3,21,21,2);line(c,7,3,7,10,17,10,17,3);line(c,7,21,7,15,17,15,17,21);break;
            case "sun":circle(c,12,12,4);for(int i=0;i<8;i++){double a=i*Math.PI/4;line(c,12+(float)Math.cos(a)*7,12+(float)Math.sin(a)*7,12+(float)Math.cos(a)*10,12+(float)Math.sin(a)*10);}break;
            case "device":box(c,6,2,18,22,2);line(c,10,18,14,18);break;
            case "globe":circle(c,12,12,9);c.drawOval(8,3,16,21,p);line(c,3,12,21,12);break;
            case "info":circle(c,12,12,9);line(c,12,11,12,17);p.setStyle(Paint.Style.FILL);circle(c,12,7.2f,1);break;
            case "motion":line(c,2,12,7,12,10,5,14,19,17,12,22,12);break;
            case "trash":line(c,3,6,21,6);line(c,8,6,8,3,16,3,16,6);line(c,6,6,7,21,17,21,18,6);line(c,10,10,10,17);line(c,14,10,14,17);break;
            case "settings":circle(c,12,12,6);circle(c,12,12,2.7f);for(int i=0;i<8;i++){double a=i*Math.PI/4;line(c,12+(float)Math.cos(a)*6,12+(float)Math.sin(a)*6,12+(float)Math.cos(a)*9,12+(float)Math.sin(a)*9);}break;
            default:circle(c,12,12,7);break;
        }
        c.restore();
    }
    @Override public int getIntrinsicWidth(){return size;}
    @Override public int getIntrinsicHeight(){return size;}
    @Override public void setAlpha(int a){p.setAlpha(a);}
    @Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
