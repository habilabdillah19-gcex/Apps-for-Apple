package com.habilabdillah.miningar;
import java.util.*;

/** Screen-space collision filter for annotations of genuinely near-horizontal design segments. */
final class RlLabels {
    static final int LIMIT=5;
    static final class Label {
        final float x,y;final int color;final double rl;final String text;
        Label(float x,float y,int c,double z){this.x=x;this.y=y;color=c;rl=z;text=String.format(Locale.US,"RL %.2f",z);}
    }
    final List<Label> list=new ArrayList<>(LIMIT);
    final float width,height,density,top,bottom;
    RlLabels(float width,float height,float density,float top,float bottom){this.width=width;this.height=height;this.density=density;this.top=top;this.bottom=bottom;}
    boolean full(){return list.size()>=LIMIT;}
    boolean add(float x,float y,double z,int color,double length){
        if(full()||!Float.isFinite(x)||!Float.isFinite(y)||!Double.isFinite(z)||length<30*density||
                x<55*density||x>width-55*density||y<top||y>height-bottom)return false;
        for(Label l:list)if(Math.abs(z-l.rl)<.005||(Math.abs(x-l.x)<108*density&&Math.abs(y-l.y)<24*density))return false;
        list.add(new Label(x,y,color,z));return true;
    }
    static boolean horizontal(double a,double b){return Math.abs(a-b)<=.005;}
}
