package com.habilabdillah.geoar;

/** Geographic POI and reachable route endpoint are distinct. The landmark pin is never
 * moved to a convenient screen location or to the end of the road polyline.
 * A mapped height, when available, is an estimate above local ground, not visual recognition. */
final class LandmarkMath {
    static double height(String raw){
        if(raw==null)return Double.NaN;
        String s=raw.trim().toLowerCase(java.util.Locale.ROOT);
        if(s.endsWith("m"))s=s.substring(0,s.length()-1).trim();
        if(!s.matches("[0-9]+(?:\\.[0-9]+)?"))return Double.NaN;
        try{return validatedHeight(Double.parseDouble(s));}catch(NumberFormatException e){return Double.NaN;}
    }
    static double validatedHeight(double metres){
        return Double.isFinite(metres)&&metres>0&&metres<=300?metres:Double.NaN;
    }
    static float anchorHeight(double mappedHeight){
        return Double.isFinite(validatedHeight(mappedHeight))?(float)mappedHeight:0f;
    }
    static boolean near(RouteGeometry.Point camera,RouteGeometry.Point poi,double remaining,double accuracy){
        if(camera==null||poi==null||!Double.isFinite(remaining)||remaining<0||remaining>80||
            !Double.isFinite(accuracy)||accuracy<0||accuracy>15)return false;
        double d=RouteGeometry.distance(camera,poi);
        return d>Math.max(2,accuracy*.5)&&d<=65;
    }
    static boolean inFrame(double x,double y,double depth){
        return Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(depth)&&depth>1&&Math.abs(x)<.97&&Math.abs(y)<.97;
    }
    /** Screen-size cue for a geographically projected POI. Distances use the POI, not the route endpoint.
     * Its tip is immovable; the body can breathe slightly without shifting the geographical reference.
     * Return half width and height in dp. Reduced motion uses a fixed size. */
    static float[] markerSize(double metres,long elapsed,boolean motion){
        double d=Double.isFinite(metres)?Math.max(3,Math.min(65,metres)):65;
        double base=11+9*(1-(d-3)/62);
        double pulse=motion?1+.055*Math.sin((elapsed%2200)*Math.PI*2/2200):1;
        float half=(float)(base*pulse);
        return new float[]{half,half*1.25f};
    }
    /** Fit a triangle without moving its tip. Hide instead of pinning it to a screen edge. */
    static float markerFit(float x,float y,float width,float top,float bottom,float half,float height,float glow){
        if(!Float.isFinite(x)||!Float.isFinite(y)||half<=0||height<=0||x<=glow||x>=width-glow||y>=bottom-glow)return 0;
        float fit=Math.min(1,Math.min((Math.min(x,width-x)-glow)/half,(y-top-glow)/height));
        return fit>=.62f?fit:0;
    }
    /** Return a text centre and baseline; pin remains unchanged. Text moves left/right or
     * below the pin to avoid clipping, and a leader preserves the geographic reference. */
    static float[] label(float pinX,float pinY,float textWidth,float width,float top,float bottom,float margin,float textHeight){
        if(pinX<margin/2||pinX>width-margin/2||pinY<=top||pinY>=bottom||textWidth>width-2*margin)return null;
        float x=Math.max(margin+textWidth/2,Math.min(width-margin-textWidth/2,pinX));
        float y=pinY-margin;
        if(y-textHeight<top)y=pinY+margin+textHeight;
        if(y>=bottom||y-textHeight<top)return null;
        return new float[]{x,y};
    }
}
