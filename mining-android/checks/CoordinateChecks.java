package com.habilabdillah.miningar;
import java.io.*;
import java.util.*;
import java.nio.*;
import java.util.zip.CRC32;
public final class CoordinateChecks {
    static void near(double a,double b,double tolerance){if(!Double.isFinite(a)||Math.abs(a-b)>tolerance)throw new AssertionError(a+" vs "+b);}
    static void bad(Runnable op){try{op.run();throw new AssertionError("Accepted invalid input");}catch(IllegalArgumentException expected){}}
    public static void main(String[] args)throws Exception{
        Utm.Crs crs=new Utm.Crs(50,true);
        Utm.Point known=crs.forward(-8,117),latlon=new SourceCoordinates(1,null).forward(117,-8,crs);
        near(known.e,500000,.001);near(known.n,9115702.148,.02);near(latlon.e,known.e,.001);near(latlon.n,known.n,.001);
        double mercX=Utm.A*Math.toRadians(117),mercY=Utm.A*Math.log(Math.tan(Math.PI/4+Math.toRadians(-8)/2));
        Utm.Point merc=new SourceCoordinates(2,null).forward(mercX,mercY,crs);near(merc.e,known.e,.001);near(merc.n,known.n,.001);
        double[] controls={100,200,500000,9100000,200,200,500000,9100100,100,250,499950,9100000};
        SourceCoordinates local=new SourceCoordinates(3,controls);
        Utm.Point p=local.forward(120,230,crs);near(p.e,499970,.001);near(p.n,9100020,.001);near(local.residual,0,.001);
        double[] wrong=controls.clone();wrong[10]+=2;bad(()->new SourceCoordinates(3,wrong));bad(()->new SourceCoordinates(1,null).forward(-8,117,crs));bad(()->SourceCoordinates.DEFAULT.forward(100,200,crs));bad(()->new SourceCoordinates(2,null).forward(1e8,0,crs));
        Design d=new Design(Collections.singletonList(new Design.StringLine("Road",Arrays.asList(new Design.Vertex(100,200,150),new Design.Vertex(200,200,155)),false)),0,6);
        Design normalized=local.normalize(d,crs);near(normalized.minE,500000,.001);near(normalized.maxN,9100100,.001);near(normalized.maxZ,155,.001);
        Map<String,Design> files=Collections.singletonMap("test.str",normalized);Design merged=ProjectDesign.merge(files);
        ProjectCodec.Snapshot s=new ProjectCodec.Snapshot("CRS test",crs,files,null,null,"",merged.layers(),Collections.emptyMap(),Geometry.Window.ALL,false,true,null,true,75,null,null,0,true,Collections.emptyList(),local);
        ProjectCodec.Snapshot restored=ProjectCodec.decode(new ByteArrayInputStream(ProjectCodec.encode(s)));
        near(restored.source.residual,0,.001);near(restored.source.forward(120,230,crs).e,p.e,.001);near(restored.design.maxN,9100100,.001);
        long now=100000;MapFix fix=new MapFix(-8,117,8,now-500,false);MapFix.Plotted plot=fix.project(crs,90);near(plot.e,500000,.001);near(plot.heading,90,.01);
        if(!fix.fresh(now)||fix.fresh(now+31000)||!Double.isNaN(fix.project(crs,Double.NaN).heading))throw new AssertionError("Freshness/heading");
        if(new MapFix(-8,117,300,now,false).betterThan(fix,now)||new MapFix(-8,117,2,now,true).betterThan(fix,now))throw new AssertionError("Provider selection");
        bad(()->fix.project(new Utm.Crs(48,true),0));System.out.println("PASS UTM, EPSG:4326, EPSG:3857, calibrated local with independent checkpoint, v6 persistence, GNSS freshness and grid heading");
    }
}
