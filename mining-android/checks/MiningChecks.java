package com.habilabdillah.miningar;
import java.io.*;
import java.util.*;
public final class MiningChecks {
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    static void near(double a,double b,double t,String s){check(Math.abs(a-b)<=t,s+": "+a+" vs "+b);}
    static String dxf(String body){return "0\nSECTION\n2\nHEADER\n9\n$INSUNITS\n70\n6\n0\nENDSEC\n0\nSECTION\n2\nENTITIES\n"+body+"0\nENDSEC\n0\nEOF\n";}
    static String line="0\nLINE\n8\nCREST\n10\n500000\n20\n9100000\n30\n40\n11\n500030\n21\n9100010\n31\n45\n";
    static void record(DataOutputStream out,int id,double n,double e,double z,String label)throws IOException{
        out.writeInt(id);out.writeDouble(n);out.writeDouble(e);out.writeDouble(z);
        out.writeBytes(label);out.writeByte(0);
    }
    static byte[] str()throws IOException{
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(buffer);
        out.writeBytes("synthetic,01-Jan-26,,test.ssi\r\n0,0,0,0,0,0,0\r\n");out.write(new byte[5]);
        record(out,1,9100000,500000,100,",CREST");record(out,1,9100002,500003,105,",CREST");record(out,0,0,0,0,"");
        record(out,1,9100010,500010,90,",CREST");record(out,1,9100012,500011,91,",CREST");record(out,0,0,0,0,"");record(out,0,0,0,0,"END");
        return buffer.toByteArray();
    }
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
        byte[] binary=str();Design st=StrReader.read(binary);
        check(st.lines.size()==2&&st.vertices==4&&st.lines.get(0).segments()==1&&st.lines.get(1).segments()==1,"STR separators never bridge");
        near(st.lines.get(0).points.get(0).e,500000,0,"STR easting");near(st.lines.get(0).points.get(0).n,9100000,0,"STR northing");near(st.maxZ,105,0,"STR RL");
        try{StrReader.read(Arrays.copyOf(binary,binary.length-1));throw new AssertionError("truncated STR accepted");}catch(IOException expected){}
        Map<String,Design> files=new LinkedHashMap<>();files.put("test.dxf",d);files.put("test.str",st);
        Design combined=ProjectDesign.merge(files);check(combined.vertices==9&&combined.lines.size()==4&&combined.layers().size()==3,"project merge");
        Geometry.Window band=Geometry.Window.finite(42,43);
        Geometry sliced=Geometry.build(d,band);check(sliced.segments==1&&sliced.batches.size()==1,"RL cut selects correct segment");
        double[] xyz=sliced.batches.get(0).xyz;
        near(xyz[0],500012,1e-8,"RL clip east minimum");near(xyz[2],42,1e-9,"RL minimum");near(xyz[3],500018,1e-8,"RL clip east maximum");near(xyz[5],43,1e-9,"RL maximum");
        check(Geometry.build(d,Geometry.Window.ALL).segments==4,"closed polygon segments preserved");
        check(Geometry.build(d,Geometry.Window.finite(30,30)).segments==3,"level slice keeps true horizontal string");
        check(Geometry.build(d,Geometry.Window.finite(1000,1001)).segments==0,"empty slice");
        check(Geometry.build(st,Geometry.Window.ALL).segments==2,"batch preserves STR breaks");
        try{Geometry.Window.finite(20,10);throw new AssertionError("inverted filter accepted");}catch(IllegalArgumentException expected){}
        double[] view=new double[3];ManualPose manual=new ManualPose(500000,9100000,100,0,0);
        manual.camera(500001,9100010,102,view);near(view[0],1,1e-9,"manual right");near(view[1],2,1e-9,"manual up");near(view[2],10,1e-9,"manual forward");
        manual=new ManualPose(500000,9100000,100,90,0);manual.camera(500010,9100000,100,view);near(view[0],0,1e-9,"manual east center");near(view[2],10,1e-9,"manual east forward");
        manual=new ManualPose(500000,9100000,100,0,45);manual.camera(500000,9100010,110,view);near(view[1],0,1e-8,"tilt center");near(view[2],Math.sqrt(200),1e-8,"tilt forward");
        try{new ManualPose(500000,9100000,100,360,0);throw new AssertionError("invalid heading accepted");}catch(IllegalArgumentException expected){}
        ControlAlignment align=new ControlAlignment(new Design.Vertex(500000,9100000,100),new Design.Vertex(500004,9100000,100.2));
        ControlAlignment.Fit fit=align.fit(0,.2,-4);check(fit!=null,"two control fit");near(fit.ex,0,1e-8,"E basis x");near(fit.ez,-1,1e-8,"E basis z");
        check(align.fit(0,.2,-5)==null&&align.fit(0,1,-4)==null,"A/B residual gates");
        float[] localClip=new float[6];check(align.clip(new double[]{499990,9100000,100,500010,9100000,100},0,localClip),"line clips into 8m local sphere");near(localClip[0],-8,1e-6,"sphere entry");near(localClip[3],8,1e-6,"sphere exit");
        ControlAlignment northAlign=new ControlAlignment(new Design.Vertex(500000,9100000,100),new Design.Vertex(500000,9100004,100));fit=northAlign.fit(0,0,-4);near(fit.ex,1,1e-8,"north fit east right");near(fit.ez,0,1e-8,"north fit east z");
        Set<String> selected=new HashSet<>(combined.layers());String styled=selected.iterator().next();selected.remove(styled);
        Map<String,Integer> colors=new HashMap<>();colors.put(styled,LayerStyle.PALETTE[7]);
        ProjectCodec.Snapshot snapshot=new ProjectCodec.Snapshot("Proyek uji",south,files,null,st,"route.geojson",selected,colors,band,true,false);
        byte[] saved=ProjectCodec.encode(snapshot);ProjectCodec.Snapshot restored=ProjectCodec.decode(new ByteArrayInputStream(saved));
        check(restored.design.vertices==9&&restored.routes.vertices==4&&restored.files.size()==2,"project geometry/route round trip");
        check(restored.crs.epsg()==south.epsg()&&restored.visible.equals(selected)&&restored.colors.equals(colors)&&restored.orbit&&!restored.labels,"project settings round trip");
        near(restored.window.min,42,0,"saved RL minimum");near(restored.window.max,43,0,"saved RL maximum");
        for(int i=0;i<combined.lines.size();i++){
            Design.StringLine before=combined.lines.get(i),after=restored.design.lines.get(i);
            check(before.closed==after.closed&&before.layer.equals(after.layer),"string identity preserved");
            for(int j=0;j<before.points.size();j++){Design.Vertex v=before.points.get(j),w=after.points.get(j);near(v.e,w.e,0,"Easting exact");near(v.n,w.n,0,"Northing exact");near(v.z,w.z,0,"RL exact");}
        }
        byte[] corrupt=saved.clone();corrupt[corrupt.length-1]^=1;
        try{ProjectCodec.decode(new ByteArrayInputStream(corrupt));throw new AssertionError("corrupt checksum accepted");}catch(IOException expected){}
        try{ProjectCodec.decode(new ByteArrayInputStream(Arrays.copyOf(saved,saved.length-1)));throw new AssertionError("truncated project accepted");}catch(IOException expected){}
        try{ProjectCodec.projectName("../private");throw new AssertionError("path traversal accepted");}catch(IllegalArgumentException expected){}
        ProjectCodec.Snapshot demo=new ProjectCodec.Snapshot("Contoh",south,Collections.emptyMap(),d,null,"",d.layers(),Collections.emptyMap(),Geometry.Window.ALL,false,true);
        check(ProjectCodec.decode(new ByteArrayInputStream(ProjectCodec.encode(demo))).sample,"synthetic flag persists and cannot activate field AR");
        check(DesignLevels.find(d,d.layers()).size()==1,"only horizontal RL level detected");
        near(DesignLevels.find(d,d.layers()).get(0).rl,30,0,"actual level");
        RlLabels label=new RlLabels(500,900,1,50,50);
        check(label.add(120,120,30,LayerStyle.PALETTE[0],40),"label accepted");
        check(!label.add(140,125,40,LayerStyle.PALETTE[1],45),"label collision suppressed");
        check(!label.add(300,500,30,LayerStyle.PALETTE[1],45),"duplicate RL suppressed");
        check(!label.add(10,10,50,LayerStyle.PALETTE[1],45),"offscreen label suppressed");
        System.out.println("UTM, DXF, STR, project merge, geometry, camera, atomic snapshot codec, palette and RL annotation checks passed");
    }
}
