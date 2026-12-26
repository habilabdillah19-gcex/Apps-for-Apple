package com.habilabdillah.miningar;
import android.graphics.*;
import java.util.*;
final class RlLabelPaint {
    static void draw(Canvas c,Paint p,List<RlLabels.Label> labels,float density){
        p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextSize(11*density);p.setTextAlign(Paint.Align.CENTER);
        for(RlLabels.Label l:labels){
            p.setColor(l.color);c.drawCircle(l.x,l.y,2.2f*density,p);
            c.drawText(l.text,l.x,l.y-6*density,p);
        }
        p.setTypeface(Typeface.DEFAULT);p.setTextAlign(Paint.Align.LEFT);
    }
}
