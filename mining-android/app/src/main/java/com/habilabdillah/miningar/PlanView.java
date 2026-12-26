package com.habilabdillah.miningar;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;

final class PlanView extends View {
    static final int MINT=0xff52ffc0,WHITE=0xffeaf4f2,NAVY=0xff10151d;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    final ScaleGestureDetector pinch; Design design,routes; Set<String> visible=new HashSet<>();
    double centerE,centerN;float zoom=1,panX,panY,lastX,lastY;boolean panning;
    Utm.Point location;
    PlanView(Context c){super(c);setContentDescription("Pratinjau denah desain UTM, bukan citra satelit");
        pinch=new ScaleGestureDetector(c,new ScaleGestureDetector.SimpleOnScaleGestureListener(){@Override public boolean onScale(ScaleGestureDetector d){zoom=Math.max(.25f,Math.min(40f,zoom*d.getScaleFactor()));invalidate();return true;}});
    }
    void setData(Design d,Design r,Set<String> v){design=d;routes=r;visible=v;fit();}
    void fit(){
        Design d=design!=null?design:routes;if(d!=null){centerE=(d.minE+d.maxE)/2;centerN=(d.minN+d.maxN)/2;}
        zoom=1;panX=panY=0;invalidate();
    }
    float dp(float x){return x*getResources().getDisplayMetrics().density;}
    static int color(String layer){
        int[] cs={0xff52ffc0,0xff6cbdfd,0xffffce74,0xffcbabff,0xfffe8fa9,0xffe7ef8c};
        return cs[Math.floorMod(layer.hashCode(),cs.length)];
    }
    @Override protected void onDraw(Canvas c){
        c.drawColor(NAVY);float w=getWidth(),h=getHeight();
        p.setColor(0xff25333f);p.setStrokeWidth(1);
        for(float x=w/2%dp(32);x<w;x+=dp(32))c.drawLine(x,0,x,h,p);
        for(float y=h/2%dp(32);y<h;y+=dp(32))c.drawLine(0,y,w,y,p);
        Design d=design!=null?design:routes;
        if(d==null){p.setColor(0xff8495a5);p.setTextSize(dp(15));p.setTextAlign(Paint.Align.CENTER);c.drawText("Impor desain DXF untuk mulai",w/2,h/2,p);return;}
        double scale=Math.min(Math.max(1,w-dp(54))/Math.max(20,d.maxE-d.minE),Math.max(1,h-dp(64))/Math.max(20,d.maxN-d.minN))*zoom;
        float cx=w/2+panX,cy=h/2+panY;c.save();c.clipRect(0,0,w,h);
        draw(c,design,scale,cx,cy,false);draw(c,routes,scale,cx,cy,true);
        if(location!=null){
            float x=(float)(cx+(location.e-centerE)*scale),y=(float)(cy-(location.n-centerN)*scale);
            p.setColor(0xff6cbdfd);p.setStrokeWidth(dp(2));c.drawCircle(x,y,dp(5),p);
        }c.restore();
        p.setColor(WHITE);p.setTextSize(dp(12));p.setTextAlign(Paint.Align.LEFT);c.drawText("N",dp(16),dp(22),p);p.setStrokeWidth(dp(1));c.drawLine(dp(20),dp(28),dp(20),dp(47),p);
        double metres=Math.pow(10,Math.floor(Math.log10(dp(80)/scale)));float length=(float)(metres*scale);
        c.drawLine(dp(14),h-dp(20),dp(14)+length,h-dp(20),p);c.drawText(String.format(Locale.US,"%g m",metres),dp(14),h-dp(26),p);
        p.setTextAlign(Paint.Align.RIGHT);c.drawText("DENAH UTM · GRID N",w-dp(12),dp(22),p);
    }
    void draw(Canvas c,Design d,double s,float cx,float cy,boolean route){
        if(d==null)return;
        for(Design.StringLine l:d.lines){
            if(!route&&!visible.contains(l.layer))continue;
            p.setColor(route?0xffffce74:color(l.layer));p.setStrokeWidth(dp(route?2.3f:1.6f));
            for(int i=0;i<l.segments();i++){
                Design.Vertex a=l.points.get(i),b=l.points.get((i+1)%l.points.size());
                c.drawLine((float)(cx+(a.e-centerE)*s),(float)(cy-(a.n-centerN)*s),(float)(cx+(b.e-centerE)*s),(float)(cy-(b.n-centerN)*s),p);
            }
        }
    }
    @Override public boolean onTouchEvent(android.view.MotionEvent e){
        pinch.onTouchEvent(e);
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:lastX=e.getX();lastY=e.getY();panning=true;return true;
            case MotionEvent.ACTION_POINTER_DOWN:panning=false;return true;
            case MotionEvent.ACTION_MOVE:if(panning&&e.getPointerCount()==1){panX+=e.getX()-lastX;panY+=e.getY()-lastY;lastX=e.getX();lastY=e.getY();invalidate();}return true;
            case MotionEvent.ACTION_UP:performClick();panning=false;return true;
            case MotionEvent.ACTION_CANCEL:panning=false;return true;
            default:return true;
        }
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
