package com.habilabdillah.miningar;

/** Monotonic, accuracy-aware location and true-to-grid heading. */
final class MapFix {
    final double lat,lon,accuracy;final long time;final boolean mock;
    MapFix(double lat,double lon,double accuracy,long time,boolean mock){this.lat=lat;this.lon=lon;this.accuracy=accuracy;this.time=time;this.mock=mock;}
    boolean fresh(long now){return Double.isFinite(lat)&&Double.isFinite(lon)&&Math.abs(lat)<=90&&Math.abs(lon)<=180&&Double.isFinite(accuracy)&&accuracy>0&&accuracy<=5000&&now>=time&&now-time<=30_000;}
    boolean betterThan(MapFix other,long now){return fresh(now)&&(other==null||!other.fresh(now)||mock==other.mock&&(accuracy+(now-time)/1000d)<=(other.accuracy+(now-other.time)/1000d)||!mock&&other.mock);}
    static final class Plotted {
        final double e,n,accuracy,heading;final boolean mock;
        Plotted(double e,double n,double accuracy,double heading,boolean mock){this.e=e;this.n=n;this.accuracy=accuracy;this.heading=heading;this.mock=mock;}
    }
    Plotted project(Utm.Crs crs,double trueHeading){
        Utm.Point p=crs.forward(lat,lon);
        if(p.e<100000||p.e>900000||p.n<0||p.n>10000000)throw new IllegalArgumentException("Lokasi di luar grid proyek");
        double grid=Double.NaN;
        if(Double.isFinite(trueHeading)){double[] f=crs.localFrame(lat,lon);double h=Math.toRadians(trueHeading);grid=Math.toDegrees(Math.atan2(Math.sin(h)*f[0]+Math.cos(h)*f[2],Math.sin(h)*f[1]+Math.cos(h)*f[3]));}
        return new Plotted(p.e,p.n,accuracy,grid,mock);
    }
}
