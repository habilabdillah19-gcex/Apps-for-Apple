package com.habilabdillah.miningar;
import java.util.*;
import java.io.*;
public class MeasureChecks {
 static DigitizedShape.Point p(double e,double n){return new DigitizedShape.Point(500000+e,9100000+n);}
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 static void near(double a,double b){check(Math.abs(a-b)<.00001,a+" != "+b);}
 static void rejects(List<DigitizedShape.Point> pts,boolean polygon){try{new DigitizedShape("Bad",polygon,true,pts);throw new AssertionError("Invalid accepted");}catch(IllegalArgumentException ok){}}
 public static void main(String[] args)throws Exception{
  DigitizedShape line=new DigitizedShape("Jalur",false,true,Arrays.asList(p(0,0),p(3,4),p(6,8)));
  near(line.length,10);
  DigitizedShape square=new DigitizedShape("Area",true,true,Arrays.asList(p(0,0),p(100,0),p(100,100),p(0,100)));
  near(square.length,400);near(square.area,10000);
  DigitizedShape concave=new DigitizedShape("Concave",true,true,Arrays.asList(p(0,0),p(4,0),p(4,4),p(2,2),p(0,4)));
  near(concave.area,12);List<DigitizedShape.Point> reverse=new ArrayList<>(concave.points);Collections.reverse(reverse);near(DigitizedShape.area(reverse),12);
  rejects(Arrays.asList(p(0,0),p(10,10),p(0,10),p(10,0)),true);
  rejects(Arrays.asList(p(0,0),p(10,0),p(5,0),p(10,10)),true);
  rejects(Arrays.asList(p(0,0),p(0,0)),false);
  rejects(Arrays.asList(p(0,0),p(5,0),p(10,0)),true);
  rejects(Arrays.asList(p(0,0),p(3,0),p(0,3),p(0,0)),true);
  try{new DigitizedShape.Point(99999,0);throw new AssertionError("Outside CRS accepted");}catch(IllegalArgumentException ok){}
  try{DigitizedShape.validateAll(Collections.nCopies(101,line));throw new AssertionError("Limit accepted");}catch(IllegalArgumentException ok){}
  ProjectCodec.Snapshot snap=new ProjectCodec.Snapshot("Uji ukur",new Utm.Crs(50,true),Collections.emptyMap(),null,null,"",Collections.emptySet(),Collections.emptyMap(),Geometry.Window.ALL,false,true,null,true,75,null,null,0,true,Arrays.asList(line,square.rename("Area uji").show(false)));
  ProjectCodec.Snapshot restored=ProjectCodec.decode(new ByteArrayInputStream(ProjectCodec.encode(snap)));
  check(restored.measurements.size()==2&&restored.crs.epsg()==32750,"snapshot CRS and objects");
  near(restored.measurements.get(0).length,10);near(restored.measurements.get(1).area,10000);
  check(!restored.measurements.get(1).visible&&restored.measurements.get(1).name.equals("Area uji"),"name and visibility");
  // v3 has no measurement count; old snapshots must decode to an empty result list.
  Design ds=new Design(Collections.singletonList(new Design.StringLine("test",Arrays.asList(new Design.Vertex(500000,9100000,100),new Design.Vertex(500010,9100010,101)),false)),0,6);
  ProjectCodec.Snapshot empty=new ProjectCodec.Snapshot("Legacy",new Utm.Crs(50,true),Collections.emptyMap(),ds,null,"",ds.layers(),Collections.emptyMap(),Geometry.Window.ALL,false,true);
  byte[] v4=ProjectCodec.encode(empty);byte[] legacy=Arrays.copyOfRange(v4,20,v4.length-4);java.util.zip.CRC32 crc=new java.util.zip.CRC32();crc.update(legacy);
  ByteArrayOutputStream bout=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(bout);out.writeInt(ProjectCodec.MAGIC);out.writeInt(3);out.writeInt(legacy.length);out.writeLong(crc.getValue());out.write(legacy);
  check(ProjectCodec.decode(new ByteArrayInputStream(bout.toByteArray())).measurements.isEmpty(),"v3 compatible");
  System.out.println("PASS measurement length, area, topology, bounds, limits, snapshot v4 and legacy");
 }
}
