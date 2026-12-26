package com.habilabdillah.miningar;

/** Rigid horizontal-grid alignment using two known physical control points; no scaling or GNSS guess. */
final class ControlAlignment {
    static final double RADIUS=8;
    final Design.Vertex a,b;
    final double length;
    ControlAlignment(Design.Vertex a,Design.Vertex b){
        this.a=a;this.b=b;length=Math.hypot(b.e-a.e,b.n-a.n);
        if(length<2||length>8||Math.abs(b.z-a.z)>3)throw new IllegalArgumentException("Jarak horizontal A–B 2–8 m, beda RL maksimum 3 m");
    }
    boolean near(Design d){return a.e>=d.minE-RADIUS&&a.e<=d.maxE+RADIUS&&a.n>=d.minN-RADIUS&&a.n<=d.maxN+RADIUS;}
    static final class Fit {
        final double ex,ez,baselineError,verticalError;
        Fit(double ex,double ez,double h,double v){this.ex=ex;this.ez=ez;baselineError=h;verticalError=v;}
    }
    Fit fit(double dx,double dy,double dz){
        double measured=Math.hypot(dx,dz),h=Math.abs(measured-length),v=Math.abs(dy-(b.z-a.z));
        if(!Double.isFinite(measured)||!Double.isFinite(dy)||measured<1||h>Math.max(.20,.05*length)||v>.25)return null;
        double e=(b.e-a.e)/length,n=(b.n-a.n)/length,x=dx/measured,z=dz/measured;
        return new Fit(e*x-n*z,n*x+e*z,h,v);
    }
    // Clip a design line to a local 8m sphere around point A; no distant world-anchor claims.
    boolean clip(double[] xyz,int i,float[] out){
        double x=xyz[i]-a.e,y=xyz[i+2]-a.z,z=xyz[i+1]-a.n;
        double dx=xyz[i+3]-xyz[i],dy=xyz[i+5]-xyz[i+2],dz=xyz[i+4]-xyz[i+1];
        double aa=dx*dx+dy*dy+dz*dz,bb=2*(x*dx+y*dy+z*dz),cc=x*x+y*y+z*z-RADIUS*RADIUS;
        if(aa<1e-12)return false;
        double det=bb*bb-4*aa*cc;if(det<0)return false;double root=Math.sqrt(det);
        double t0=Math.max(0,(-bb-root)/(2*aa)),t1=Math.min(1,(-bb+root)/(2*aa));if(t0>=t1)return false;
        out[0]=(float)(x+t0*dx);out[1]=(float)(y+t0*dy);out[2]=(float)(z+t0*dz);
        out[3]=(float)(x+t1*dx);out[4]=(float)(y+t1*dy);out[5]=(float)(z+t1*dz);return true;
    }
}
