package com.habilabdillah.geoar;

/** True-north tangent plane mapped to the local X/Z axes of a horizontal anchor. */
final class ArCoreAlignment {
    final double ex,ez,nx,nz,originX,originZ;
    private ArCoreAlignment(double ex,double ez,double nx,double nz,double x,double z){
        this.ex=ex;this.ez=ez;this.nx=nx;this.nz=nz;originX=x;originZ=z;
    }
    static ArCoreAlignment fromHeading(double fx,double fz,double heading,double x,double z){
        double length=Math.hypot(fx,fz);
        if(length<.25||!Double.isFinite(length)||!Double.isFinite(heading))return null;
        fx/=length;fz/=length;
        double rx=-fz,rz=fx,h=Math.toRadians(heading),c=Math.cos(h),s=Math.sin(h);
        return new ArCoreAlignment(fx*s+rx*c,fz*s+rz*c,fx*c-rx*s,fz*c-rz*s,x,z);
    }
    float[] point(double east,double north,float height){
        return new float[]{(float)(originX+ex*east+nx*north),height,(float)(originZ+ez*east+nz*north)};
    }
    /** Turns a pose matrix from anchor axes to x east, y up, z south around the reference point. */
    float[] enu(float[] m){
        float[] r=m.clone();
        for(int c=0;c<16;c+=4){
            double x=m[c]-(c==12?originX:0),z=m[c+2]-(c==12?originZ:0);
            r[c]=(float)(ex*x+ez*z);r[c+2]=(float)-(nx*x+nz*z);
        }
        return r;
    }
    static boolean withinAnchor(float[] p){return Math.hypot(p[0],p[2])<=8;}
}
