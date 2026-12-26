package com.habilabdillah.miningar;

import java.util.*;

/** Immutable sampled raster. Affine maps original pixel CORNERS to projected metres. */
final class GeoRaster {
    static final int MAX_SIDE=1536,MAX_SOURCE_SIDE=100000;
    final String name;final int epsg,width,height,sourceWidth,sourceHeight;final int[] pixels;
    final double e0,n0,a,b,c,d,minE,maxE,minN,maxN;
    GeoRaster(String name,int epsg,int sourceWidth,int sourceHeight,int width,int height,
              double e0,double n0,double a,double b,double c,double d,int[] pixels){
        this.name=Objects.requireNonNull(name);
        if(name.isEmpty()||name.length()>512||!validEpsg(epsg)||sourceWidth<1||sourceHeight<1||
            sourceWidth>MAX_SOURCE_SIDE||sourceHeight>MAX_SOURCE_SIDE||width<1||height<1||
            width>Math.min(MAX_SIDE,sourceWidth)||height>Math.min(MAX_SIDE,sourceHeight)||pixels.length!=width*height)
            throw new IllegalArgumentException("Metadata raster tidak valid");
        this.epsg=epsg;this.width=width;this.height=height;this.sourceWidth=sourceWidth;this.sourceHeight=sourceHeight;
        this.e0=e0;this.n0=n0;this.a=a;this.b=b;this.c=c;this.d=d;this.pixels=pixels;
        double det=a*d-b*c;
        if(!Double.isFinite(det)||Math.abs(det)<1e-12)throw new IllegalArgumentException("Transformasi raster tidak valid");
        double loE=Double.POSITIVE_INFINITY,loN=loE,hiE=Double.NEGATIVE_INFINITY,hiN=hiE;
        for(int i=0;i<4;i++){double e=e((i&1)==0?0:sourceWidth,(i&2)==0?0:sourceHeight),n=n((i&1)==0?0:sourceWidth,(i&2)==0?0:sourceHeight);
            if(!Double.isFinite(e)||!Double.isFinite(n)||e<100000||e>900000||n<0||n>10000000)
                throw new IllegalArgumentException("Cakupan raster di luar rentang UTM");
            loE=Math.min(loE,e);hiE=Math.max(hiE,e);loN=Math.min(loN,n);hiN=Math.max(hiN,n);
        }
        minE=loE;maxE=hiE;minN=loN;maxN=hiN;
    }
    static boolean validEpsg(int e){return e>=32601&&e<=32660||e>=32701&&e<=32760;}
    double e(double x,double y){return e0+a*x+b*y;}double n(double x,double y){return n0+c*x+d*y;}
    boolean texture(double e,double n,float[] out,int off){
        double de=e-e0,dn=n-n0,det=a*d-b*c,x=(de*d-b*dn)/det,y=(a*dn-c*de)/det;
        if(x<-.000001||x>sourceWidth+.000001||y<-.000001||y>sourceHeight+.000001)return false;
        out[off]=(float)(Math.max(0,Math.min(sourceWidth,x))*width/sourceWidth);
        out[off+1]=(float)(Math.max(0,Math.min(sourceHeight,y))*height/sourceHeight);return true;
    }
    double pixelE(){return Math.hypot(a,c);}double pixelN(){return Math.hypot(b,d);}
    boolean overlaps(Design v){return v==null||minE<=v.maxE&&maxE>=v.minE&&minN<=v.maxN&&maxN>=v.minN;}
    // Polarized footprint: bounds are for fitting only, pixels use the exact affine.
    double[] corners(){return new double[]{e(0,0),n(0,0),e(sourceWidth,0),n(sourceWidth,0),e(0,sourceHeight),n(0,sourceHeight),e(sourceWidth,sourceHeight),n(sourceWidth,sourceHeight)};}
}
