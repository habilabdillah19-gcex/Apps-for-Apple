package com.habilabdillah.miningar;

import java.util.*;
/** Explicit input CRS, normalized to a single WGS84/UTM project grid in metres. */
final class SourceCoordinates {
    static final int UTM=0,GEOGRAPHIC=1,WEB_MERCATOR=2,LOCAL=3;
    static final SourceCoordinates DEFAULT=new SourceCoordinates(UTM,null);
    final int kind; final double[] controls;
    final double a,b,residual;
    SourceCoordinates(int kind,double[] coordinates){
        if(kind<UTM||kind>LOCAL)throw new IllegalArgumentException("CRS sumber belum didukung");
        this.kind=kind;
        if(kind!=LOCAL){controls=new double[0];a=1;b=0;residual=0;return;}
        if(coordinates==null||coordinates.length!=12)throw new IllegalArgumentException("Grid lokal memerlukan A, B dan titik cek C");
        controls=coordinates.clone();
        for(double v:controls)if(!Double.isFinite(v))throw new IllegalArgumentException("Koordinat kontrol tidak valid");
        for(int i=0;i<12;i+=4)if(controls[i+2]<100000||controls[i+2]>900000||controls[i+3]<0||controls[i+3]>10000000)throw new IllegalArgumentException("Titik kontrol global di luar rentang UTM");
        double dx=controls[4]-controls[0],dy=controls[5]-controls[1],de=controls[6]-controls[2],dn=controls[7]-controls[3],len=Math.hypot(dx,dy);
        if(len<10)throw new IllegalArgumentException("Baseline A–B minimal 10 m");
        double den=len*len;a=(dx*de+dy*dn)/den;b=(dx*dn-dy*de)/den;
        double scale=Math.hypot(a,b);if(scale<.95||scale>1.05)throw new IllegalArgumentException("Skala lokal tidak mendekati meter; periksa unit/titik kontrol");
        double x=controls[8]-controls[0],y=controls[9]-controls[1];
        if(Math.abs(dx*y-dy*x)/len<Math.max(2,.05*len))throw new IllegalArgumentException("Titik cek C harus di luar garis A–B");
        Utm.Point check=local(controls[8],controls[9]);
        residual=Math.hypot(check.e-controls[10],check.n-controls[11]);
        if(!Double.isFinite(residual)||residual>1)throw new IllegalArgumentException("Selisih titik cek C > 1 m; kalibrasi ditolak");
    }
    String title(){switch(kind){case GEOGRAPHIC:return "WGS84 · EPSG:4326";case WEB_MERCATOR:return "Web Mercator · EPSG:3857";case LOCAL:return "Grid lokal · terikat UTM";default:return "UTM proyek";}}
    Utm.Point local(double x,double y){double dx=x-controls[0],dy=y-controls[1];return new Utm.Point(controls[2]+a*dx-b*dy,controls[3]+b*dx+a*dy);}
    Utm.Point forward(double x,double y,Utm.Crs crs){
        if(crs==null||!Double.isFinite(x)||!Double.isFinite(y))throw new IllegalArgumentException("CRS / koordinat tidak valid");
        Utm.Point p;
        switch(kind){
            case GEOGRAPHIC:p=crs.forward(y,x);break; // Explicit X=longitude, Y=latitude.
            case WEB_MERCATOR:
                if(Math.abs(x)>Math.PI*Utm.A||Math.abs(y)>Math.PI*Utm.A)throw new IllegalArgumentException("Koordinat EPSG:3857 di luar batas");
                p=crs.forward(Math.toDegrees(2*Math.atan(Math.exp(y/Utm.A))-Math.PI/2),Math.toDegrees(x/Utm.A));break;
            case LOCAL:p=local(x,y);break;
            default:p=new Utm.Point(x,y);
        }
        if(!Double.isFinite(p.e)||!Double.isFinite(p.n)||p.e<100000||p.e>900000||p.n<0||p.n>10000000)
            throw new IllegalArgumentException("Koordinat di luar batas UTM proyek; periksa CRS sumber");
        return p;
    }
    Design normalize(Design raw,Utm.Crs crs){
        if(kind==UTM){if(!raw.utmBounds())throw new IllegalArgumentException("Bukan rentang UTM; pilih CRS sumber yang benar");return raw;}
        List<Design.StringLine> lines=new ArrayList<>();
        for(Design.StringLine l:raw.lines){List<Design.Vertex> points=new ArrayList<>();for(Design.Vertex v:l.points){Utm.Point p=forward(v.e,v.n,crs);points.add(new Design.Vertex(p.e,p.n,v.z));}lines.add(new Design.StringLine(l.layer,points,l.closed));}
        return new Design(lines,raw.skipped,6);
    }
}
