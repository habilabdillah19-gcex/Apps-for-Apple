package com.habilabdillah.miningar;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.Locale;

final class SectionChart extends View {
    final SurfaceSection design,actual;final MiningUi palette;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    final double length,low,high;
    SectionChart(Context context,SurfaceSection design,SurfaceSection actual,MiningUi palette){
        super(context);this.design=design;this.actual=actual;this.palette=palette;
        double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
        if(design!=null&&!design.spans.isEmpty()){min=Math.min(min,design.min);max=Math.max(max,design.max);}
        if(actual!=null&&!actual.spans.isEmpty()){min=Math.min(min,actual.min);max=Math.max(max,actual.max);}
        length=design!=null?design.length:actual.length;double pad=Math.max(.5,(max-min)*.06);low=min-pad;high=max+pad;
        setContentDescription("Grafik penampang RL menurut jarak horizontal. Celah berarti permukaan tidak tersedia.");
    }
    float dp(float n){return n*getResources().getDisplayMetrics().density;}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);c.drawColor(palette.canvas);
        float l=dp(50),r=getWidth()-dp(14),t=dp(18),b=getHeight()-dp(30);
        if(r<=l||b<=t||!Double.isFinite(low)||!Double.isFinite(high)||length<=0)return;
        p.setTypeface(Typeface.MONOSPACE);p.setTextSize(dp(10));
        for(int i=0;i<=4;i++){float y=b-(b-t)*i/4;p.setColor(palette.grid);p.setStrokeWidth(dp(1));c.drawLine(l,y,r,y,p);
            p.setColor(palette.secondary);p.setTextAlign(Paint.Align.RIGHT);c.drawText(String.format(Locale.US,"%.1f",low+(high-low)*i/4),l-dp(5),y+dp(3),p);}
        for(int i=0;i<=4;i++){float x=l+(r-l)*i/4;p.setTextAlign(Paint.Align.CENTER);p.setColor(palette.secondary);c.drawText(String.format(Locale.US,"%.0f",length*i/4),x,b+dp(17),p);}
        c.save();c.clipRect(l,t,r,b);curve(c,design,0xffad542f,l,r,t,b);curve(c,actual,palette.light?0xff4c732e:0xffb7e18e,l,r,t,b);c.restore();
    }
    void curve(Canvas c,SurfaceSection sec,int color,float l,float r,float t,float b){
        if(sec==null)return;p.setColor(color);p.setStrokeWidth(dp(2));p.setStrokeCap(Paint.Cap.ROUND);
        for(SurfaceSection.Span s:sec.spans)c.drawLine(l+(float)(s.start/length)*(r-l),b-(float)((s.z0-low)/(high-low))*(b-t),l+(float)(s.end/length)*(r-l),b-(float)((s.z1-low)/(high-low))*(b-t),p);
    }
}
