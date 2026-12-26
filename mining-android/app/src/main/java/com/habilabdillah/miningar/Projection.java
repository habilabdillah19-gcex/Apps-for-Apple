package com.habilabdillah.miningar;

/** Sensor preview projection: true ENU -> magnetic ENU -> camera axes. No world anchor. */
final class Projection {
    static double[] camera(Design.Vertex p,Utm.Point origin,double cameraZ,double[] local,float[] matrix,double declination){
        double e=p.e-origin.e,n=p.n-origin.n,up=p.z-cameraZ;
        double te=e*local[0]+n*local[1],tn=e*local[2]+n*local[3];
        double a=Math.toRadians(declination),me=te*Math.cos(a)-tn*Math.sin(a),mn=te*Math.sin(a)+tn*Math.cos(a);
        return new double[]{matrix[0]*me+matrix[3]*mn+matrix[6]*up,matrix[1]*me+matrix[4]*mn+matrix[7]*up,-(matrix[2]*me+matrix[5]*mn+matrix[8]*up)};
    }
    static double[] segment(double[] a,double[] b,double fx,double fy,double cx,double cy){
        // Clip at the front plane, and at a 120 m local viewing sphere.
        double dx=b[0]-a[0],dy=b[1]-a[1],dz=b[2]-a[2],min=0,max=1;
        double aa=dx*dx+dy*dy+dz*dz,bb=2*(a[0]*dx+a[1]*dy+a[2]*dz),cc=a[0]*a[0]+a[1]*a[1]+a[2]*a[2]-14400;
        if(aa<1e-12){if(cc>0)return null;}else{
            double det=bb*bb-4*aa*cc;if(det<0)return null;
            min=Math.max(min,(-bb-Math.sqrt(det))/(2*aa));max=Math.min(max,(-bb+Math.sqrt(det))/(2*aa));
        }
        if(Math.abs(dz)<1e-12){if(a[2]<.5)return null;}else if(dz>0)min=Math.max(min,(.5-a[2])/dz);else max=Math.min(max,(.5-a[2])/dz);
        if(min>max)return null;
        double z1=a[2]+min*dz,z2=a[2]+max*dz;
        return new double[]{cx+fx*(a[0]+min*dx)/z1,cy-fy*(a[1]+min*dy)/z1,cx+fx*(a[0]+max*dx)/z2,cy-fy*(a[1]+max*dy)/z2};
    }
}
