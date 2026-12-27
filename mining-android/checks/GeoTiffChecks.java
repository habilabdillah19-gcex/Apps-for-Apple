package com.habilabdillah.miningar;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;

/** GDAL-generated synthetic fixtures; no mine data required by CI. */
public final class GeoTiffChecks {
    static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
    static void near(double a,double b,double tol,String s){check(Math.abs(a-b)<=tol,s+": "+a+" != "+b);}
    static File fixture(String name)throws IOException{
        byte[] bytes=Base64.getMimeDecoder().decode(Files.readAllBytes(Paths.get("checks/fixtures/"+name+".b64")));
        File f=File.createTempFile("mining-test-", ".tif");f.deleteOnExit();Files.write(f.toPath(),bytes);return f;
    }
    static GeoRaster read(String name,int side)throws IOException{return GeoTiffReader.read(fixture(name),name+".tif",32750,side);}
    static int rgb(int x,int y){return 0xff000000|(((x*13+y*3)%256)<<16)|(((x*3+y*11)%256)<<8)|((x*7+y*17)%256);}
    static void rejects(File f,int epsg,String label)throws IOException{
        try{GeoTiffReader.read(f,"test",epsg,1536);throw new AssertionError(label+" accepted");}catch(IOException expected){}
    }
    public static void main(String[] args)throws Exception{
        for(String name:new String[]{"rgb_lzw_tile","rgb_deflate_rotated","rgb_packbits_point","rgb_separate"}){
            GeoRaster g=read(name,1536);
            for(int y=0;y<g.height;y++)for(int x=0;x<g.width;x++)check(g.pixels[y*g.width+x]==rgb(x,y),name+" pixels");
            near(g.e0,499950,1e-8,name+" corner E");near(g.n0,9100150,1e-8,name+" corner N");
            GeoRaster small=read(name,7);
            for(int i=0;i<8;i++)near(g.corners()[i],small.corners()[i],0,"decimated footprint");
            for(int y=0;y<small.height;y++)for(int x=0;x<small.width;x++)check(small.pixels[y*small.width+x]==rgb((int)((x+.5)*g.width/small.width),(int)((y+.5)*g.height/small.height)),"decimated pixels");
        }
        GeoRaster rotated=read("rgb_deflate_rotated",1536);
        near(rotated.e(40,30),499973,1e-8,"rotated E");near(rotated.n(40,30),9100137,1e-8,"rotated N");
        for(String name:new String[]{"int16_big","float32"}){
            GeoRaster g=read(name,1536);check(g.pixels[0]==0,name+" nodata");
            check(g.pixels[1]==0xff000000&&g.pixels[g.pixels.length-1]==0xffffffff,name+" min-max stretch");
        }
        GeoRaster jpeg=GeoTiffReader.read(fixture("rgb_jpeg"),"jpeg.tif",32750,1536,(bytes,w,h)->{
            java.awt.image.BufferedImage img=javax.imageio.ImageIO.read(new ByteArrayInputStream(bytes));
            if(img==null||img.getWidth()!=w||img.getHeight()!=h)throw new IOException("JPEG dimensions");
            return img.getRGB(0,0,w,h,null,0,w);
        });
        for(int y=0;y<jpeg.height;y++)for(int x=0;x<jpeg.width;x++){
            int v=jpeg.pixels[y*jpeg.width+x];for(int i=1;i<=3;i++)near((v>>((3-i)*8))&255,i*30+x*2+y,5,"JPEG decoded color");
        }
        File source=fixture("rgb_lzw_tile");rejects(source,32751,"wrong project zone");
        File truncated=File.createTempFile("truncated-", ".tif");truncated.deleteOnExit();Files.write(truncated.toPath(),Arrays.copyOf(Files.readAllBytes(source.toPath()),20));rejects(truncated,32750,"truncated file");
        GeoRaster g=read("rgb_lzw_tile",1536);Utm.Crs crs=new Utm.Crs(50,true);
        Design d=DxfReader.read(new StringReader(MiningChecks.dxf(MiningChecks.line)));
        // The original line is outside this small raster fixture; verify both overlap and no-overlap.
        check(!g.overlaps(d),"non-overlap alert");
        Design within=new Design(Collections.singletonList(new Design.StringLine("A",Arrays.asList(new Design.Vertex(g.e(2,2),g.n(2,2),100),new Design.Vertex(g.e(5,5),g.n(5,5),101)),false)),0,6);
        check(g.overlaps(within),"same-grid raster and design");
        Map<String,Design> files=Collections.singletonMap("design.dxf",within);Design merged=ProjectDesign.merge(files);
        ProjectCodec.Snapshot snap=new ProjectCodec.Snapshot("Raster",crs,files,null,null,"",merged.layers(),Collections.emptyMap(),Geometry.Window.ALL,false,true,g,false,42);
        ProjectCodec.Snapshot restored=ProjectCodec.decode(new ByteArrayInputStream(ProjectCodec.encode(snap)));
        check(restored.raster!=null&&restored.rasterOpacity==42&&!restored.rasterOn&&Arrays.equals(restored.raster.pixels,g.pixels),"raster persistence");
        check(Arrays.equals(g.corners(),restored.raster.corners()),"exact affine after restore");
        near(restored.design.lines.get(0).points.get(1).z,101,0,"RL unaffected");
        ProjectCodec.Snapshot noRaster=new ProjectCodec.Snapshot("Legacy",crs,files,null,null,"",merged.layers(),Collections.emptyMap(),Geometry.Window.ALL,false,true);
        byte[] old=ProjectCodec.encode(noRaster);byte[] payload=Arrays.copyOfRange(old,20,old.length-16);CRC32 crc=new CRC32();crc.update(payload);
        byte[] legacy=ByteBuffer.allocate(20+payload.length).putInt(ProjectCodec.MAGIC).putInt(1).putInt(payload.length).putLong(crc.getValue()).put(payload).array();
        check(ProjectCodec.decode(new ByteArrayInputStream(legacy)).raster==null,"alpha.5 snapshot migration");
        byte[] v4=ProjectCodec.encode(snap),v2Payload=Arrays.copyOfRange(v4,20,v4.length-15);CRC32 v2crc=new CRC32();v2crc.update(v2Payload);
        byte[] v2=ByteBuffer.allocate(20+v2Payload.length).putInt(ProjectCodec.MAGIC).putInt(2).putInt(v2Payload.length).putLong(v2crc.getValue()).put(v2Payload).array();
        check(ProjectCodec.decode(new ByteArrayInputStream(v2)).rasterOpacity==42,"alpha.6 raster snapshot migration");
        System.out.println("GeoTIFF: LZW tiled and separate bands, DEFLATE rotated, PackBits PixelIsPoint, JPEG YCbCr tiled, big-endian Int16, Float32, NoData, affine/downsample, EPSG/invalid gate, DXF overlay and v1/v2 snapshot passed");
    }
}
