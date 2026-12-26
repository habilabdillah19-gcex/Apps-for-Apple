package com.habilabdillah.miningar;
import java.util.*;

final class Design {
    static final class Vertex {
        final double e,n,z;
        Vertex(double e,double n,double z){
            if(!Double.isFinite(e)||!Double.isFinite(n)||!Double.isFinite(z))throw new IllegalArgumentException("Koordinat tidak valid");
            this.e=e;this.n=n;this.z=z;
        }
    }
    static final class StringLine {
        final String layer;final List<Vertex> points;final boolean closed;
        StringLine(String layer,List<Vertex> p,boolean closed){this.layer=layer;points=Collections.unmodifiableList(new ArrayList<>(p));this.closed=closed;}
        int segments(){return points.size()-1+(closed?1:0);}
    }
    final List<StringLine> lines;final int skipped,units,vertices;final double minE,minN,maxE,maxN,minZ,maxZ;
    Design(List<StringLine> lines,int skipped,int units){
        if(lines.isEmpty())throw new IllegalArgumentException("Tidak ada geometri LINE atau POLYLINE yang didukung");
        this.lines=Collections.unmodifiableList(new ArrayList<>(lines));this.skipped=skipped;this.units=units;
        double a=Double.POSITIVE_INFINITY,b=a,c=a,d= Double.NEGATIVE_INFINITY,e=d,f=d;int count=0;
        for(StringLine l:lines)for(Vertex v:l.points){
            a=Math.min(a,v.e);b=Math.min(b,v.n);c=Math.min(c,v.z);d=Math.max(d,v.e);e=Math.max(e,v.n);f=Math.max(f,v.z);count++;
        }
        vertices=count;minE=a;minN=b;minZ=c;maxE=d;maxN=e;maxZ=f;
    }
    Set<String> layers(){Set<String>s=new TreeSet<>();for(StringLine l:lines)s.add(l.layer);return s;}
    boolean utmBounds(){return minE>=100000&&maxE<=900000&&minN>=0&&maxN<=10000000;}
}
