package com.habilabdillah.miningar;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;

/** UI fixture only: generated fictional aerial image, contrived UTM bounds, no surveyed site. */
public class MeasureFixture {
 public static void main(String[] args)throws Exception{
    BufferedImage image=ImageIO.read(new ByteArrayInputStream(Base64.getMimeDecoder().decode(Files.readAllBytes(Paths.get(args[0])))));
    int w=image.getWidth(),h=image.getHeight();int[] pixels=image.getRGB(0,0,w,h,null,0,w);
    GeoRaster raster=new GeoRaster("ILUSTRASI_orthophoto.tif",32750,w,h,w,h,499870,9100130,260d/w,0,0,-260d/h,pixels);
    List<Design.StringLine> lines=new ArrayList<>();
    for(int j=0;j<5;j++){List<Design.Vertex> pts=new ArrayList<>();double r=110-j*16;for(int i=0;i<36;i++){double a=2*Math.PI*i/36;double f=1+.06*Math.sin(a*3);pts.add(new Design.Vertex(500000+r*f*Math.cos(a),9100000+.72*r*f*Math.sin(a),130-j*10));}lines.add(new Design.StringLine(j%2==0?"CREST":"TOE",pts,true));}
    Map<String,Design> files=new LinkedHashMap<>();files.put("ILUSTRASI_pit.dxf",new Design(lines,0,6));Design merged=ProjectDesign.merge(files);
    Map<String,Integer> colors=new HashMap<>();for(String l:merged.layers())colors.put(l,l.endsWith("CREST")?0xffd2b779:0xff94a5b5);
    ProjectCodec.Snapshot snap=new ProjectCodec.Snapshot("Pit_Orthophoto_Contoh",new Utm.Crs(50,true),files,null,null,"",merged.layers(),colors,Geometry.Window.ALL,false,true,raster,true,100);
    Files.write(Paths.get(args[1]),ProjectCodec.encode(snap));
 }
}
