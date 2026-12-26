package com.habilabdillah.miningar;
import java.io.*;
import java.util.*;
public final class MiningChecks {
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    static void near(double a,double b,double t,String s){check(Math.abs(a-b)<=t,s+": "+a+" vs "+b);}
    static String dxf(String body){return "0\nSECTION\n2\nHEADER\n9\n$INSUNITS\n70\n6\n0\nENDSEC\n0\nSECTION\n2\nENTITIES\n"+body+"0\nENDSEC\n0\nEOF\n";}
    static String line="0\nLINE\n8\nCREST\n10\n500000\n20\n9100000\n30\n40\n11\n500030\n21\n9100010\n31\n45\n";
    public static void main(String[] args)throws Exception{
        Utm.Crs north=new Utm.Crs(31,false),south=new Utm.Crs(31,true);
        near(north.forward(0,3).e,500000,.001,"central meridian easting");near(north.forward(0,3).n,0,.001,"equator north");
        near(south.forward(0,3).n,10000000,.001,"false northing");
        near(north.forward(45,3).n,4982950.4,1,"45 degree north reference");
        near(south.forward(-45,3).n,5017049.6,1,"45 degree south reference");
        check(south.epsg()==32731&&north.epsg()==32631,"EPSG mapping");
        try{south.forward(5,3);throw new AssertionError("hemisphere not rejected");}catch(IllegalArgumentException expected){}
        try{north.forward(45,50);throw new AssertionError("zone not rejected");}catch(IllegalArgumentException expected){}
        double[] grid=north.localFrame(45,3);near(grid[0],1,.000001,"central local east");near(grid[3],1,.000001,"central local north");
        String poly="0\nLWPOLYLINE\n8\nTOE\n90\n3\n70\n1\n38\n30\n10\n500000\n20\n9100000\n10\n500010\n20\n9100000\n10\n500010\n20\n9100010\n";
        Design d=DxfReader.read(new StringReader(dxf(line+poly)));
        check(d.lines.size()==2&&d.vertices==5&&d.layers().size()==2,"DXF layers/vertices");
        near(d.minZ,30,0,"minimum RL");near(d.maxZ,45,0,"maximum RL");check(d.lines.get(1).segments()==3&&d.utmBounds(),"closed geometry");
        String p3="0\nPOLYLINE\n8\nRAMP\n70\n8\n0\nVERTEX\n70\n32\n10\n500000\n20\n9100000\n30\n100\n0\nVERTEX\n70\n32\n10\n500005\n20\n9100005\n30\n105\n0\nSEQEND\n";
        Design a=DxfReader.read(new StringReader(dxf(p3)));near(a.maxZ,105,0,"3D vertex");
        Design partial=DxfReader.read(new StringReader(dxf(line+"0\nCIRCLE\n8\nUNKNOWN\n")));check(partial.skipped==1,"unsupported counted");
        try{DxfReader.read(new StringReader(dxf(line).replace("\n70\n6\n","\n70\n4\n")));throw new AssertionError("millimetres accepted");}catch(IOException expected){}
        try{DxfReader.read(new StringReader("0\nSECTION\n2\nENTITIES\n"+line));throw new AssertionError("truncation accepted");}catch(IOException expected){}
        double[] seg=Projection.segment(new double[]{0,0,-2},new double[]{0,0,10},100,100,50,50);
        check(seg!=null,"near plane clip");near(seg[0],50,0,"center projection");
        check(Projection.segment(new double[]{0,0,-20},new double[]{0,0,-1},100,100,50,50)==null,"behind camera");
        check(Projection.segment(new double[]{200,0,20},new double[]{250,0,25},100,100,50,50)==null,"range gate");
        System.out.println("UTM, DXF, Z, layer and camera clipping checks passed");
    }
}
