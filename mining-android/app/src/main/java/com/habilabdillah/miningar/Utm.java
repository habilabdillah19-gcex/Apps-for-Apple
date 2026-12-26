package com.habilabdillah.miningar;

/** WGS84 Transverse Mercator forward projection; metres. Explicit zone and hemisphere. */
final class Utm {
    static final double A=6378137, F=1/298.257223563, E2=F*(2-F), K=.9996;
    static final class Point {
        final double e,n; Point(double e,double n){this.e=e;this.n=n;}
    }
    static final class Crs {
        final int zone; final boolean south;
        Crs(int zone,boolean south){if(zone<1||zone>60)throw new IllegalArgumentException("Zona UTM harus 1–60");this.zone=zone;this.south=south;}
        int epsg(){return (south?32700:32600)+zone;}
        String title(){return "WGS84 / UTM "+zone+(south?"S":"N")+" · EPSG:"+epsg();}
        Point forward(double lat,double lon){
            if(!Double.isFinite(lat)||!Double.isFinite(lon)||lat < -80||lat>84||Math.abs(lon)>180||south&&lat>0||!south&&lat<0)
                throw new IllegalArgumentException("Posisi di luar hemisfer/UTM yang dipilih");
            double central=zone*6-183,ld=((lon-central+540)%360)-180;
            if(Math.abs(ld)>9)throw new IllegalArgumentException("Posisi jauh dari zona UTM terpilih");
            double p=Math.toRadians(lat),dl=Math.toRadians(ld),sin=Math.sin(p),cos=Math.cos(p),tan=Math.tan(p);
            double n=A/Math.sqrt(1-E2*sin*sin),t=tan*tan,ep=E2/(1-E2),c=ep*cos*cos,d=cos*dl;
            double e4=E2*E2,e6=e4*E2;
            double m=A*((1-E2/4-3*e4/64-5*e6/256)*p-(3*E2/8+3*e4/32+45*e6/1024)*Math.sin(2*p)+(15*e4/256+45*e6/1024)*Math.sin(4*p)-(35*e6/3072)*Math.sin(6*p));
            double east=500000+K*n*(d+(1-t+c)*Math.pow(d,3)/6+(5-18*t+t*t+72*c-58*ep)*Math.pow(d,5)/120);
            double north=K*(m+n*tan*(d*d/2+(5-t+9*c+4*c*c)*Math.pow(d,4)/24+(61-58*t+t*t+600*c-330*ep)*Math.pow(d,6)/720))+(south?10000000:0);
            return new Point(east,north);
        }
        // Numerical convergence and local grid scale using a tiny true-north displacement.
        double[] localFrame(double lat,double lon){
            Point p=forward(lat,lon);double step=(lat>=83.999||south&&lat>-.0001)?-.00001:.00001;
            Point q=forward(lat+step,lon);
            double e=(q.e-p.e)/step,n=(q.n-p.n)/step,len=Math.hypot(e,n);
            return new double[]{n/len,-e/len,e/len,n/len};
        }
    }
}
