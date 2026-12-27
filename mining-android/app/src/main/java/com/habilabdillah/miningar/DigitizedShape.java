package com.habilabdillah.miningar;
import java.util.*;

/** Manual 2D digitization in the project's WGS84 UTM grid, not a ground/slope survey. */
final class DigitizedShape {
    static final int MAX_POINTS=512,MAX_SHAPES=100,MAX_TOTAL=12000;
    static final double EPS=1e-6;
    static final class Point {
        final double e,n;
        Point(double e,double n){
            if(!Double.isFinite(e)||!Double.isFinite(n)||e<100000||e>900000||n<0||n>10000000)throw new IllegalArgumentException("Titik di luar rentang UTM");
            this.e=e;this.n=n;
        }
    }
    final String name;final boolean polygon,visible;final List<Point> points;
    final double length,area,minE,maxE,minN,maxN;
    DigitizedShape(String name,boolean polygon,boolean visible,List<Point> points){
        this.name=validName(name);this.polygon=polygon;this.visible=visible;
        if(points.size()<(polygon?3:2)||points.size()>MAX_POINTS)throw new IllegalArgumentException(polygon?"Poligon memerlukan 3–512 titik":"Garis memerlukan 2–512 titik");
        this.points=Collections.unmodifiableList(new ArrayList<>(points));
        double e0=Double.POSITIVE_INFINITY,n0=e0,e1=Double.NEGATIVE_INFINITY,n1=e1;
        for(int i=0;i<points.size();i++){
            Point p=Objects.requireNonNull(points.get(i));e0=Math.min(e0,p.e);e1=Math.max(e1,p.e);n0=Math.min(n0,p.n);n1=Math.max(n1,p.n);
            if(i>0&&distance(points.get(i-1),p)<EPS)throw new IllegalArgumentException("Titik berurutan tidak boleh sama");
        }
        if(polygon){if(distance(points.get(0),points.get(points.size()-1))<EPS)throw new IllegalArgumentException("Poligon ditutup otomatis; jangan ulangi titik awal");
            if(!simple(points))throw new IllegalArgumentException("Poligon berpotongan atau bersinggungan dengan dirinya");
        }
        length=length(points,polygon);area=polygon?area(points):0;
        if(!Double.isFinite(length)||length<EPS||polygon&&(!Double.isFinite(area)||area<EPS))throw new IllegalArgumentException("Geometri terlalu kecil atau tidak valid");
        minE=e0;minN=n0;maxE=e1;maxN=n1;
    }
    static String validName(String s){if(s==null)throw new IllegalArgumentException("Nama diperlukan");s=s.trim();if(s.isEmpty()||s.length()>60||s.matches("(?s).*\\p{Cntrl}.*"))throw new IllegalArgumentException("Nama 1–60 karakter");return s;}
    DigitizedShape rename(String s){return new DigitizedShape(s,polygon,visible,points);}
    DigitizedShape show(boolean v){return new DigitizedShape(name,polygon,v,points);}
    static void validateAll(List<DigitizedShape> shapes){
        if(shapes.size()>MAX_SHAPES)throw new IllegalArgumentException("Maksimum 100 hasil per proyek");
        int total=0;for(DigitizedShape s:shapes){total+=s.points.size();if(total>MAX_TOTAL)throw new IllegalArgumentException("Maksimum 12.000 titik digitasi per proyek");}
    }
    static double distance(Point a,Point b){return Math.hypot(a.e-b.e,a.n-b.n);}
    static double length(List<Point> p,boolean closed){double sum=0;for(int i=1;i<p.size();i++)sum+=distance(p.get(i-1),p.get(i));if(closed&&p.size()>2)sum+=distance(p.get(p.size()-1),p.get(0));return sum;}
    static double area(List<Point> p){
        if(p.size()<3)return 0;Point o=p.get(0);double sum=0;
        // Translated shoelace avoids catastrophic cancellation with million-metre UTM northings.
        for(int i=1;i+1<p.size();i++)sum+=cross(o,p.get(i),p.get(i+1));
        return Math.abs(sum)*.5;
    }
    static double cross(Point a,Point b,Point c){return (b.e-a.e)*(c.n-a.n)-(b.n-a.n)*(c.e-a.e);}
    static int sign(Point a,Point b,Point c){double x=cross(a,b,c),tol=EPS*Math.max(1,distance(a,b));return x>tol?1:x< -tol?-1:0;}
    static boolean on(Point a,Point b,Point c){return sign(a,b,c)==0&&c.e>=Math.min(a.e,b.e)-EPS&&c.e<=Math.max(a.e,b.e)+EPS&&c.n>=Math.min(a.n,b.n)-EPS&&c.n<=Math.max(a.n,b.n)+EPS;}
    static boolean intersect(Point a,Point b,Point c,Point d){
        int x=sign(a,b,c),y=sign(a,b,d),z=sign(c,d,a),w=sign(c,d,b);
        return x*y<0&&z*w<0||x==0&&on(a,b,c)||y==0&&on(a,b,d)||z==0&&on(c,d,a)||w==0&&on(c,d,b);
    }
    static boolean simple(List<Point> p){
        int n=p.size();if(n<3)return false;
        for(int i=0;i<n;i++){
            Point a=p.get(i),b=p.get((i+1)%n),c=p.get((i+2)%n);
            if(distance(a,b)<EPS||on(a,b,c)||on(b,c,a))return false; // reject overlapping adjoining edges
            for(int j=i+2;j<n;j++){if(i==0&&j==n-1)continue;if(intersect(a,b,p.get(j),p.get((j+1)%n)))return false;}
        }
        return true;
    }
    String metric(){return polygon?String.format(Locale.US,"%,.2f m²  ·  %.3f ha",area,area/10000):String.format(Locale.US,"%,.2f m",length);}
}
