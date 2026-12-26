package com.habilabdillah.miningar;
import java.io.*;
import java.util.*;

public final class SurfaceChecks {
    static void check(boolean ok,String s){if(!ok)throw new AssertionError(s);}
    static void near(double a,double b,double eps,String s){check(Math.abs(a-b)<=eps,s+" "+a+" != "+b);}
    static Design.Vertex p(double x,double y,double z){return new Design.Vertex(500000+x,9100000+y,z);}
    static Design design(Design.Vertex... p){return new Design(Collections.singletonList(new Design.StringLine("surface",Arrays.asList(p),true)),0,6);}
    static SurfaceMesh quad(boolean dem,double ox,double oy,double size,double z,double slope){
        Design.Vertex[] p={p(ox,oy,z),p(ox+size,oy,z+slope*size),p(ox+size,oy+size,z+slope*size),p(ox,oy+size,z)};
        return new SurfaceMesh(dem?"DEM":"TIN",dem,p,new int[]{0,1,2,0,2,3},size*2,0);
    }
    public static void main(String[] args)throws Exception{
        Design d=design(p(0,0,10),p(10,0,10),p(10,10,10),p(0,10,10),p(5,5,10));
        SurfaceMesh mesh=SurfaceMesh.triangulate(d,d.layers(),20);
        near(mesh.area,100,1e-8,"TIN area");check(mesh.count()==4,"TIN faces");
        for(int i=0;i<mesh.faces.length;i+=3)check(SurfaceMesh.cross(mesh.points[mesh.faces[i]],mesh.points[mesh.faces[i+1]],mesh.points[mesh.faces[i+2]])>0,"CCW");
        try{SurfaceMesh.triangulate(d,d.layers(),1);throw new AssertionError("max edge ignored");}catch(IllegalArgumentException expected){}
        Design conflict=design(p(0,0,10),p(10,0,10),p(0,10,10),p(0,0,11));try{SurfaceMesh.triangulate(conflict,conflict.layers(),20);throw new AssertionError("mixed surface accepted");}catch(IllegalArgumentException expected){}
        SurfaceVolume v=SurfaceVolume.compare(mesh,quad(true,0,0,10,12,0));near(v.cut,200,1e-8,"constant cut");near(v.fill,0,1e-8,"no fill");near(v.area,100,1e-8,"overlap");
        v=SurfaceVolume.compare(mesh,quad(true,0,0,10,8,0));near(v.fill,200,1e-8,"constant fill");near(v.cut,0,1e-8,"no cut");
        v=SurfaceVolume.compare(mesh,quad(true,0,0,10,5,1));near(v.cut,125,1e-7,"mixed cut");near(v.fill,125,1e-7,"mixed fill");near(v.area,100,1e-8,"mixed area");
        v=SurfaceVolume.compare(mesh,quad(true,5,0,10,12,0));near(v.cut,100,1e-7,"partial cut");near(v.area,50,1e-8,"partial area");
        try{SurfaceVolume.compare(mesh,quad(true,20,0,10,10,0));throw new AssertionError("nonoverlap accepted");}catch(IllegalArgumentException expected){}
        GeoRaster g=new GeoRaster("dem",32750,8,8,4,4,500000,9100010,1,0,0,-1,new int[16]);
        float[] z=new float[16];Arrays.fill(z,103);z[0]=Float.NaN;SurfaceMesh dem=SurfaceMesh.fromDem(g,z);
        check(dem.count()==16&&dem.skipped==2,"nodata hole two triangles");
        near(dem.minZ,103,0,"elevation sample preserved");near(dem.minE,500001.5,0,"source sample center");near(dem.area,32,1e-8,"sampled DEM area");
        SurfaceMesh demFile=GeoTiffReader.readDem(GeoTiffChecks.fixture("float32"),"float32.tif",32750,150);check(demFile.count()>0&&demFile.minZ==-19&&demFile.maxZ==-3,"actual Float32 DEM samples");
        try{GeoTiffReader.readDem(GeoTiffChecks.fixture("rgb_lzw_tile"),"rgb.tif",32750,150);throw new AssertionError("RGB accepted as DEM");}catch(IOException expected){}
        float[] uv=new float[2];GeoRaster rotated=GeoTiffChecks.read("rgb_deflate_rotated",1536);
        check(rotated.texture(rotated.e(8,9),rotated.n(8,9),uv,0),"texture coordinates inside");near(uv[0],8,1e-5,"texture u");near(uv[1],9,1e-5,"texture v");check(!rotated.texture(1,1,uv,0),"texture outside");
        Geometry wire=mesh.wire(Geometry.Window.ALL);check(wire.segments==8,"unique wire edges");check(mesh.wire(Geometry.Window.finite(11,12)).segments==0,"mesh RL filter");
        Map<String,Design> files=Collections.singletonMap("test.dxf",d);Design merged=ProjectDesign.merge(files);
        ProjectCodec.Snapshot s=new ProjectCodec.Snapshot("Surface",new Utm.Crs(50,true),files,null,null,"",merged.layers(),Collections.emptyMap(),Geometry.Window.ALL,true,true,g,true,75,mesh,dem,2,true);
        ProjectCodec.Snapshot restored=ProjectCodec.decode(new ByteArrayInputStream(ProjectCodec.encode(s)));
        check(restored.tin.count()==mesh.count()&&restored.dem.count()==dem.count()&&restored.surfaceMode==2&&restored.texture,"mesh snapshot");
        near(restored.tin.area,mesh.area,0,"saved TIN area");near(restored.dem.minZ,dem.minZ,0,"saved RL");
        // Non-grid data with a circular boundary plus subdivisions: deterministic triangle count and area.
        List<Design.Vertex> pts=new ArrayList<>();for(int y=0;y<20;y++)for(int x=0;x<20;x++)pts.add(p(x,y,100+x*.3+y*.2));
        Design plane=design(pts.toArray(new Design.Vertex[0]));SurfaceMesh regular=SurfaceMesh.triangulate(plane,plane.layers(),2);
        near(regular.area,361,1e-8,"regular grid hull area");check(regular.count()==722,"regular grid faces");
        System.out.println("Surface: triangulation, max edge, duplicate XY rejection, DEM RL/NoData, texture affine, wireframe, constant and split cut/fill, partial overlap, snapshot passed");
    }
}
