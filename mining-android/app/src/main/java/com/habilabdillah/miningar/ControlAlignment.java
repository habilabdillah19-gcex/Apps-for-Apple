package com.habilabdillah.miningar;

/** Rigid horizontal-grid alignment using two known physical control points; no scaling or GNSS guess. */
final class ControlAlignment {
    static final double RADIUS=8;
    final Design.Vertex a,b,c;
    final double length;
    ControlAlignment(Design.Vertex a,Design.Vertex b){
        this(a,b,null);
    }
    ControlAlignment(Design.Vertex a,Design.Vertex b,Design.Vertex c){
        this.c=c;
        this.a=a;this.b=b;length=Math.hypot(b.e-a.e,b.n-a.n);
        if(length<2||length>8||Math.abs(b.z-a.z)>3)throw new IllegalArgumentException("Jarak horizontal A–B 2–8 m, beda RL maksimum 3 m");
        if(c!=null){
            double de=c.e-a.e,dn=c.n-a.n;
            double offset=Math.abs(de*(b.n-a.n)-dn*(b.e-a.e))/length;
            if(offset<1 || Math.hypot(de,dn)>RADIUS || Math.abs(c.z-a.z)>3)
                throw new IllegalArgumentException("C harus ≥1 m dari garis AB, ≤8 m horizontal dari A dan beda RL ≤3 m");
        }
    }
    // Hold C out of the transform so its residual remains independent.
    double residual(Fit fit,double dx,double dy,double dz){
        if(c==null||fit==null)return Double.POSITIVE_INFINITY;
        double e=c.e-a.e,n=c.n-a.n;
        return Math.hypot(Math.hypot(dx-(fit.ex*e+fit.ez*n),dz-(fit.ez*e-fit.ex*n)),dy-(c.z-a.z));
    }
    static final double MAX_C=.25;
    static final class Stability {
        long first,last; int count; double ax,ay,az,ex,ez;
        void reset(){count=0;}
        boolean accept(long ns,double x,double y,double z,Fit f){
            if(ns<=0||f==null||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)){reset();return false;}
            if(count==0||ns<last||ns-last>250000000L||
               Math.hypot(Math.hypot(x-ax,y-ay),z-az)>.05||Math.hypot(f.ex-ex,f.ez-ez)>.01745){
                first=ns;count=1;ax=x;ay=y;az=z;ex=f.ex;ez=f.ez;
            }else if(ns!=last)count=Math.min(8,count+1);
            last=ns;
            return count>=8&&ns-first>=250000000L;
        }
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
