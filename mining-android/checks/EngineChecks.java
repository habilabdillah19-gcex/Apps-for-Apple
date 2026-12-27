package com.habilabdillah.miningar;
import java.util.*;
import java.io.*;
public class EngineChecks {
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 static void near(double a,double b){check(Math.abs(a-b)<1e-6,a+" != "+b);}
 public static void main(String[] a)throws Exception{
  check(EngineBudget.rasterSide(64,false)==1024&&EngineBudget.rasterSide(512,false)==4096&&EngineBudget.rasterSide(512,true)==1024,"adaptive raster");
  check(EngineBudget.importSide(512,false,64L*1024*1024)<=1536,"available heap");
  Random r=new Random(13);double[] xyz=new double[100000*6];for(int i=0;i<xyz.length;i+=6){xyz[i]=r.nextInt(10000);xyz[i+1]=r.nextInt(10000);xyz[i+3]=xyz[i]+r.nextInt(100)-50;xyz[i+4]=xyz[i+1]+r.nextInt(100)-50;}
  SegmentIndex index=new SegmentIndex(xyz);int[] out=new int[xyz.length/6];for(int q=0;q<80;q++){
   int x=r.nextInt(10000),y=r.nextInt(10000),count=index.query(x,y,x+200,y+200,out),cursor=0;
   for(int i=0;i<xyz.length;i+=6)if(Math.min(xyz[i],xyz[i+3])<=x+200&&Math.max(xyz[i],xyz[i+3])>=x&&Math.min(xyz[i+1],xyz[i+4])<=y+200&&Math.max(xyz[i+1],xyz[i+4])>=y){check(cursor<count&&out[cursor++]==i,"index result");}
   check(cursor==count,"exact count");
  }
  check(new SegmentIndex(new double[600]).query(0,0,0,0,new int[100])==100,"coincident");
  Design.Vertex[] p={SurfaceChecks.p(0,0,100),SurfaceChecks.p(10,0,110),SurfaceChecks.p(10,10,110),SurfaceChecks.p(0,10,100)};
  SurfaceMesh mesh=new SurfaceMesh("Slope",false,p,new int[]{0,1,2,0,2,3},20,0);
  DigitizedShape line=new DigitizedShape("Section",false,true,Arrays.asList(MeasureChecks.p(-5,5),MeasureChecks.p(15,5)));
  SurfaceSection section=SurfaceSection.from(line,mesh);near(section.length,20);near(section.covered,10);near(section.min,100);near(section.max,110);near(section.spans.get(0).start,5);
  DigitizedShape edge=new DigitizedShape("Edge",false,true,Arrays.asList(MeasureChecks.p(0,0),MeasureChecks.p(10,10)));near(SurfaceSection.from(edge,mesh).covered,Math.sqrt(200));
  streamTest();System.out.println("PASS adaptive heap budget, exact 100k segment index, elevation profile, version 5 streaming large raster, limits and CRC");
 }
 static void streamTest()throws Exception{
  int w=2600,h=2500;int[] pixels=new int[w*h];pixels[42]=0xffaa1234;
  GeoRaster raster=new GeoRaster("Large",32750,w,h,w,h,500000,9100000,1,0,0,-1,pixels);
  ProjectCodec.Snapshot snap=new ProjectCodec.Snapshot("Stream",new Utm.Crs(50,true),Collections.emptyMap(),null,null,"",Collections.emptySet(),Collections.emptyMap(),Geometry.Window.ALL,false,true,raster,true,75);
  File f=File.createTempFile("mining-stream",".marp");try{
   try(FileOutputStream stream=new FileOutputStream(f)){ProjectCodec.write(stream,snap);}
   check(f.length()>24L*1024*1024,"large project");
   try(FileInputStream stream=new FileInputStream(f)){ProjectCodec.Snapshot back=ProjectCodec.decode(stream,4096);check(back.raster.width==w&&back.raster.pixels[42]==pixels[42],"raster persisted");}
   try(FileInputStream stream=new FileInputStream(f)){try{ProjectCodec.decode(stream,1024);throw new AssertionError("device cap ignored");}catch(IOException ok){}}
   try(RandomAccessFile edit=new RandomAccessFile(f,"rw")){edit.seek(1000);edit.writeByte(0xff);}
   try(FileInputStream stream=new FileInputStream(f)){try{ProjectCodec.decode(stream);throw new AssertionError("CRC ignored");}catch(IOException ok){}}
  }finally{f.delete();}
 }
}
