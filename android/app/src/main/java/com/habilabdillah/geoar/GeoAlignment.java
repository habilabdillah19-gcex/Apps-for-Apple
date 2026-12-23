package com.habilabdillah.geoar;

/** Gate geographic pose quality, and derive horizontal true heading from ARCore's EUS quaternion. */
final class GeoAlignment {
    static boolean usable(double horizontal,double yaw){return Double.isFinite(horizontal)&&Double.isFinite(yaw)&&horizontal>=0&&horizontal<=8&&yaw>=0&&yaw<=15;}
    static double heading(float[] q){
        if(q==null||q.length!=4)return Double.NaN;
        double x=q[0],y=q[1],z=q[2],w=q[3],norm=Math.sqrt(x*x+y*y+z*z+w*w);
        if(!Double.isFinite(norm)||norm<.9||norm>1.1)return Double.NaN;
        x/=norm;y/=norm;z/=norm;w/=norm;
        // Rotate camera forward (0,0,-1) into east/up/south.
        double east=-2*(x*z+w*y),south=-(1-2*(x*x+y*y));
        return Math.hypot(east,south)<.25?Double.NaN:Math.toDegrees(Math.atan2(east,-south));
    }
}
