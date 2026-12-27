package com.habilabdillah.miningar;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.CRC32;
import java.util.zip.CheckedOutputStream;
import java.nio.ByteBuffer;

/** Bounded versioned snapshot of parsed geometry, view settings and CRS. No source URI dependency. */
final class ProjectCodec {
    static final int MAGIC=0x4d415250,VERSION=6,MAX_BYTES=96*1024*1024,MAX_FILES=128,MAX_TEXT=4096;
    static final class Snapshot {
        final String title,routeName;final Utm.Crs crs;final SourceCoordinates source;final Map<String,Design> files;final Design sampleDesign,design,routes;
        final Set<String> visible;final Map<String,Integer> colors;final Geometry.Window window;
        final List<DigitizedShape> measurements;final boolean sample,orbit,labels,rasterOn;final GeoRaster raster;final int rasterOpacity;final SurfaceMesh tin,dem;final int surfaceMode;final boolean texture;
        Snapshot(String title,Utm.Crs crs,Map<String,Design> files,Design sampleDesign,Design routes,String routeName,Set<String> visible,Map<String,Integer> colors,Geometry.Window window,boolean orbit,boolean labels){
            this(title,crs,files,sampleDesign,routes,routeName,visible,colors,window,orbit,labels,null,true,75);
        }
        Snapshot(String title,Utm.Crs crs,Map<String,Design> files,Design sampleDesign,Design routes,String routeName,Set<String> visible,Map<String,Integer> colors,Geometry.Window window,boolean orbit,boolean labels,GeoRaster raster,boolean rasterOn,int rasterOpacity){
            this(title,crs,files,sampleDesign,routes,routeName,visible,colors,window,orbit,labels,raster,rasterOn,rasterOpacity,null,null,0,true);
        }
        Snapshot(String title,Utm.Crs crs,Map<String,Design> files,Design sampleDesign,Design routes,String routeName,Set<String> visible,Map<String,Integer> colors,Geometry.Window window,boolean orbit,boolean labels,GeoRaster raster,boolean rasterOn,int rasterOpacity,SurfaceMesh tin,SurfaceMesh dem,int surfaceMode,boolean texture){
            this(title,crs,files,sampleDesign,routes,routeName,visible,colors,window,orbit,labels,raster,rasterOn,rasterOpacity,tin,dem,surfaceMode,texture,Collections.emptyList());
        }
        Snapshot(String title,Utm.Crs crs,Map<String,Design> files,Design sampleDesign,Design routes,String routeName,Set<String> visible,Map<String,Integer> colors,Geometry.Window window,boolean orbit,boolean labels,GeoRaster raster,boolean rasterOn,int rasterOpacity,SurfaceMesh tin,SurfaceMesh dem,int surfaceMode,boolean texture,List<DigitizedShape> measurements){
            this(title,crs,files,sampleDesign,routes,routeName,visible,colors,window,orbit,labels,raster,rasterOn,rasterOpacity,tin,dem,surfaceMode,texture,measurements,SourceCoordinates.DEFAULT);
        }
        Snapshot(String title,Utm.Crs crs,Map<String,Design> files,Design sampleDesign,Design routes,String routeName,Set<String> visible,Map<String,Integer> colors,Geometry.Window window,boolean orbit,boolean labels,GeoRaster raster,boolean rasterOn,int rasterOpacity,SurfaceMesh tin,SurfaceMesh dem,int surfaceMode,boolean texture,List<DigitizedShape> measurements,SourceCoordinates source){
            this.source=Objects.requireNonNull(source);
            DigitizedShape.validateAll(measurements);this.measurements=Collections.unmodifiableList(new ArrayList<>(measurements));
            this.title=projectName(title);this.crs=Objects.requireNonNull(crs);this.files=Collections.unmodifiableMap(new LinkedHashMap<>(files));this.sampleDesign=sampleDesign;sample=sampleDesign!=null;
            if(files.size()>MAX_FILES||sample&&!files.isEmpty())throw new IllegalArgumentException("Proyek kosong atau melebihi batas");
            design=sample?sampleDesign:files.isEmpty()?null:ProjectDesign.merge(files);
            if(sample&&routes!=null)throw new IllegalArgumentException("Contoh sintetis tidak boleh digabung rute");
            if(raster!=null&&(raster.epsg!=crs.epsg()||sample))throw new IllegalArgumentException("CRS raster tidak cocok dengan proyek");
            if(rasterOpacity<0||rasterOpacity>100)throw new IllegalArgumentException("Opasitas raster tidak valid");
            this.raster=raster;this.rasterOn=rasterOn;this.rasterOpacity=rasterOpacity;
            if(tin!=null&&(tin.dem||design==null)||dem!=null&&(!dem.dem||sample)||surfaceMode<0||surfaceMode>2||surfaceMode==1&&tin==null||surfaceMode==2&&dem==null)
                throw new IllegalArgumentException("Permukaan tidak cocok dengan proyek");
            this.tin=tin;this.dem=dem;this.surfaceMode=surfaceMode;this.texture=texture;
            this.routes=routes;this.routeName=routes==null?"":Objects.requireNonNull(routeName);
            Set<String> known=design==null?Collections.emptySet():design.layers();
            if(!known.containsAll(visible)||!known.containsAll(colors.keySet()))throw new IllegalArgumentException("Layer proyek tidak cocok");
            this.visible=Collections.unmodifiableSet(new HashSet<>(visible));
            for(int c:colors.values())if(!LayerStyle.valid(c))throw new IllegalArgumentException("Warna layer tidak valid");
            this.colors=Collections.unmodifiableMap(new HashMap<>(colors));this.window=Objects.requireNonNull(window);this.orbit=orbit;this.labels=labels;
        }
    }
    static String projectName(String s){
        if(s==null)throw new IllegalArgumentException("Nama proyek diperlukan");
        s=s.trim();if(!s.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} ._-]{0,49}")||s.endsWith("."))throw new IllegalArgumentException("Nama 1–50 karakter: huruf, angka, spasi, titik, - atau _");
        return s;
    }
    static void putText(DataOutputStream out,String s)throws IOException{
        byte[] b=s.getBytes(StandardCharsets.UTF_8);
        if(b.length>MAX_TEXT)throw new IOException("Nama/atribut proyek terlalu panjang");
        out.writeInt(b.length);out.write(b);
    }
    static String text(DataInputStream in)throws IOException{
        int n=count(in.readInt(),MAX_TEXT,"panjang teks");byte[] b=new byte[n];in.readFully(b);return new String(b,StandardCharsets.UTF_8);
    }
    static int count(int n,int max,String label)throws IOException{if(n<0||n>max)throw new IOException("Batas "+label+" tidak valid");return n;}
    static void putDesign(DataOutputStream out,Design d)throws IOException{
        if(d.vertices>DxfReader.MAX_VERTICES||d.lines.size()>DxfReader.MAX_VERTICES)throw new IOException("Desain terlalu besar");
        out.writeInt(d.skipped);out.writeInt(d.units);out.writeInt(d.lines.size());
        for(Design.StringLine l:d.lines){
            putText(out,l.layer);out.writeBoolean(l.closed);out.writeInt(l.points.size());
            for(Design.Vertex v:l.points){out.writeDouble(v.e);out.writeDouble(v.n);out.writeDouble(v.z);}
        }
    }
    static Design readDesign(DataInputStream in,int[] vertices)throws IOException{
        int skipped=count(in.readInt(),DxfReader.MAX_VERTICES*10,"entitas dilewati"),units=in.readInt(),lines=count(in.readInt(),DxfReader.MAX_VERTICES,"string");
        if(units!=0&&units!=6)throw new IOException("Satuan desain tidak didukung");
        List<Design.StringLine> ls=new ArrayList<>();
        for(int i=0;i<lines;i++){
            String layer=text(in);boolean closed=in.readBoolean();int n=count(in.readInt(),DxfReader.MAX_VERTICES-vertices[0],"vertex");
            if(n<2)throw new IOException("String kurang dari dua vertex");
            vertices[0]+=n;List<Design.Vertex> p=new ArrayList<>(n);
            for(int j=0;j<n;j++)p.add(new Design.Vertex(in.readDouble(),in.readDouble(),in.readDouble()));
            ls.add(new Design.StringLine(layer,p,closed));
        }
        return new Design(ls,skipped,units);
    }
    static void putMesh(DataOutputStream out,SurfaceMesh mesh)throws IOException{
        out.writeBoolean(mesh!=null);if(mesh==null)return;putText(out,mesh.name);out.writeBoolean(mesh.dem);out.writeDouble(mesh.maxEdge);out.writeInt(mesh.skipped);
        out.writeInt(mesh.points.length);for(Design.Vertex v:mesh.points){out.writeDouble(v.e);out.writeDouble(v.n);out.writeDouble(v.z);}
        out.writeInt(mesh.faces.length);for(int f:mesh.faces)out.writeInt(f);
    }
    static SurfaceMesh readMesh(DataInputStream in)throws IOException{
        if(!in.readBoolean())return null;String name=text(in);boolean dem=in.readBoolean();double edge=in.readDouble();int skipped=count(in.readInt(),1_000_000,"face dilewati");
        Design.Vertex[] p=new Design.Vertex[count(in.readInt(),SurfaceMesh.MAX_VERTICES,"vertex mesh")];for(int i=0;i<p.length;i++)p[i]=new Design.Vertex(in.readDouble(),in.readDouble(),in.readDouble());
        int[] faces=new int[count(in.readInt(),SurfaceMesh.MAX_FACES*3,"indeks mesh")];for(int i=0;i<faces.length;i++)faces[i]=in.readInt();
        return new SurfaceMesh(name,dem,p,faces,edge,skipped);
    }
    /** Payload format remains compatible; version 5 raises limits and streams instead of duplicating buffers. */
    static void writePayload(DataOutputStream out,Snapshot s)throws IOException{
            putText(out,s.title);out.writeInt(s.crs.zone);out.writeBoolean(s.crs.south);out.writeBoolean(s.sample);
            out.writeInt(s.files.size());for(Map.Entry<String,Design> f:s.files.entrySet()){putText(out,f.getKey());putDesign(out,f.getValue());}
            if(s.sample)putDesign(out,s.sampleDesign);
            out.writeBoolean(s.routes!=null);if(s.routes!=null){putText(out,s.routeName);putDesign(out,s.routes);}
            out.writeInt(s.visible.size());for(String l:new TreeSet<>(s.visible))putText(out,l);
            out.writeInt(s.colors.size());for(String l:new TreeSet<>(s.colors.keySet())){putText(out,l);out.writeInt(s.colors.get(l));}
            out.writeBoolean(s.window.all());if(!s.window.all()){out.writeDouble(s.window.min);out.writeDouble(s.window.max);}
            out.writeBoolean(s.orbit);out.writeBoolean(s.labels);
            out.writeBoolean(s.raster!=null);if(s.raster!=null){GeoRaster g=s.raster;putText(out,g.name);out.writeInt(g.epsg);out.writeInt(g.sourceWidth);out.writeInt(g.sourceHeight);out.writeInt(g.width);out.writeInt(g.height);
                for(double v:new double[]{g.e0,g.n0,g.a,g.b,g.c,g.d})out.writeDouble(v);
                for(int pixel:g.pixels)out.writeInt(pixel);out.writeBoolean(s.rasterOn);out.writeInt(s.rasterOpacity);
            }
            putMesh(out,s.tin);putMesh(out,s.dem);out.writeInt(s.surfaceMode);out.writeBoolean(s.texture);
            out.writeInt(s.measurements.size());for(DigitizedShape m:s.measurements){putText(out,m.name);out.writeBoolean(m.polygon);out.writeBoolean(m.visible);out.writeInt(m.points.size());for(DigitizedShape.Point p:m.points){out.writeDouble(p.e);out.writeDouble(p.n);}}
            out.writeInt(s.source.kind);for(double v:s.source.controls)out.writeDouble(v);
    }
    static final class BoundedOutput extends OutputStream {
        final OutputStream out;int count;
        BoundedOutput(OutputStream out){this.out=out;}
        void check(int n)throws IOException{if(n<0||count>MAX_BYTES-n)throw new IOException("Proyek terlalu besar");}
        @Override public void write(int b)throws IOException{check(1);out.write(b);count++;}
        @Override public void write(byte[] b,int o,int n)throws IOException{check(n);out.write(b,o,n);count+=n;}
        @Override public void flush()throws IOException{out.flush();}
    }
    /** Legacy in-memory helper retained for small test fixtures. Production storage uses write(). */
    static byte[] encode(Snapshot s)throws IOException{
        ByteArrayOutputStream buf=new ByteArrayOutputStream();BoundedOutput bounded=new BoundedOutput(buf);
        DataOutputStream out=new DataOutputStream(bounded);writePayload(out,s);out.flush();
        byte[] payload=buf.toByteArray();CRC32 crc=new CRC32();crc.update(payload);
        ByteArrayOutputStream result=new ByteArrayOutputStream(payload.length+20);
        DataOutputStream header=new DataOutputStream(result);header.writeInt(MAGIC);header.writeInt(VERSION);header.writeInt(payload.length);header.writeLong(crc.getValue());header.write(payload);return result.toByteArray();
    }
    /** Single streaming pass to AtomicFile, followed by fixing the length/CRC header. */
    static void write(FileOutputStream file,Snapshot s)throws IOException{
        DataOutputStream header=new DataOutputStream(file);header.writeInt(MAGIC);header.writeInt(VERSION);header.writeInt(0);header.writeLong(0);
        CRC32 crc=new CRC32();BoundedOutput bounded=new BoundedOutput(new CheckedOutputStream(file,crc));
        DataOutputStream data=new DataOutputStream(new BufferedOutputStream(bounded,65536));writePayload(data,s);data.flush();
        ByteBuffer patch=ByteBuffer.allocate(12);patch.putInt(bounded.count).putLong(crc.getValue());((java.nio.Buffer)patch).flip();
        file.getChannel().position(8);while(patch.hasRemaining())file.getChannel().write(patch);
        file.getChannel().position(20L+bounded.count);
    }
    static final class PayloadInput extends InputStream {
        final InputStream in;final CRC32 crc=new CRC32();int remaining;
        PayloadInput(InputStream in,int n){this.in=in;remaining=n;}
        @Override public int read()throws IOException{
            if(remaining==0)return -1;
            int x=in.read();if(x<0)throw new EOFException("Proyek terpotong");remaining--;crc.update(x);return x;
        }
        @Override public int read(byte[] b,int o,int n)throws IOException{
            if(n==0)return 0;if(remaining==0)return -1;int k=in.read(b,o,Math.min(n,remaining));
            if(k<0)throw new EOFException("Proyek terpotong");remaining-=k;crc.update(b,o,k);return k;
        }
    }
    static Snapshot decode(InputStream input)throws IOException{return decode(input,GeoRaster.MAX_SIDE);}
    static Snapshot decode(InputStream input,int maxRasterSide)throws IOException{
        DataInputStream stream=new DataInputStream(new BufferedInputStream(input,65536));
        if(stream.readInt()!=MAGIC)throw new IOException("Format proyek tidak didukung");int version=stream.readInt();if(version<1||version>VERSION)throw new IOException("Versi proyek tidak didukung");
        int size=count(stream.readInt(),version<5?24*1024*1024:MAX_BYTES,"ukuran proyek");long expected=stream.readLong();
        PayloadInput payload=new PayloadInput(stream,size);
        try{
            DataInputStream in=new DataInputStream(new BufferedInputStream(payload,65536));
            String title=text(in);Utm.Crs crs=new Utm.Crs(in.readInt(),in.readBoolean());boolean sample=in.readBoolean();
            Map<String,Design> files=new LinkedHashMap<>();int[] total={0};
            int n=count(in.readInt(),MAX_FILES,"file");for(int i=0;i<n;i++){
                String file=text(in);if(files.containsKey(file))throw new IOException("Nama file ganda");files.put(file,readDesign(in,total));
            }
            Design sampleDesign=sample?readDesign(in,total):null;Design route=null;String routeName="";
            if(in.readBoolean()){routeName=text(in);route=readDesign(in,new int[]{0});}
            Set<String> visible=new HashSet<>();n=count(in.readInt(),DxfReader.MAX_VERTICES,"layer");
            for(int i=0;i<n;i++)if(!visible.add(text(in)))throw new IOException("Layer ganda");
            Map<String,Integer> colors=new HashMap<>();n=count(in.readInt(),DxfReader.MAX_VERTICES,"warna");
            for(int i=0;i<n;i++)if(colors.put(text(in),in.readInt())!=null)throw new IOException("Warna ganda");
            Geometry.Window window=in.readBoolean()?Geometry.Window.ALL:Geometry.Window.finite(in.readDouble(),in.readDouble());
            boolean orbit=in.readBoolean(),labels=in.readBoolean();GeoRaster raster=null;boolean rasterOn=true;int opacity=75;
            if(version>=2&&in.readBoolean()){
                String rasterName=text(in);int epsg=in.readInt(),sw=in.readInt(),sh=in.readInt(),w=count(in.readInt(),version<5?1536:GeoRaster.MAX_SIDE,"lebar raster"),h=count(in.readInt(),version<5?1536:GeoRaster.MAX_SIDE,"tinggi raster");
                if(w==0||h==0||w>sw||h>sh||(long)w*h*4L>size)throw new IOException("Dimensi raster tidak valid");
                if(w>maxRasterSide||h>maxRasterSide)throw new IOException("Preview raster proyek melebihi kapasitas heap perangkat; buka di perangkat lebih mampu.");
                double e0=in.readDouble(),n0=in.readDouble(),a=in.readDouble(),b=in.readDouble(),c=in.readDouble(),d=in.readDouble();
                int[] pixels=new int[w*h];for(int i=0;i<pixels.length;i++)pixels[i]=in.readInt();
                raster=new GeoRaster(rasterName,epsg,sw,sh,w,h,e0,n0,a,b,c,d,pixels);rasterOn=in.readBoolean();opacity=in.readInt();
            }
            SurfaceMesh tin=null,dem=null;int mode=0;boolean texture=true;
            if(version>=3){tin=readMesh(in);dem=readMesh(in);mode=in.readInt();texture=in.readBoolean();}
            List<DigitizedShape> measurements=new ArrayList<>();if(version>=4){int totalMeasures=0;int k=count(in.readInt(),DigitizedShape.MAX_SHAPES,"hasil digitasi");
                for(int i=0;i<k;i++){String label=text(in);boolean polygon=in.readBoolean(),show=in.readBoolean();int pc=count(in.readInt(),Math.min(DigitizedShape.MAX_POINTS,DigitizedShape.MAX_TOTAL-totalMeasures),"titik digitasi");totalMeasures+=pc;List<DigitizedShape.Point> pts=new ArrayList<>();for(int j=0;j<pc;j++)pts.add(new DigitizedShape.Point(in.readDouble(),in.readDouble()));measurements.add(new DigitizedShape(label,polygon,show,pts));}}
            SourceCoordinates source=SourceCoordinates.DEFAULT;if(version>=6){int kind=in.readInt();double[] controls=kind==SourceCoordinates.LOCAL?new double[12]:null;if(controls!=null)for(int i=0;i<controls.length;i++)controls[i]=in.readDouble();source=new SourceCoordinates(kind,controls);}
            if(in.read()!=-1||payload.remaining!=0||stream.read()!=-1)throw new IOException("Data proyek tidak valid");
            if(payload.crc.getValue()!=expected)throw new IOException("Checksum proyek tidak cocok");
            return new Snapshot(title,crs,files,sampleDesign,route,routeName,visible,colors,window,orbit,labels,raster,rasterOn,opacity,tin,dem,mode,texture,measurements,source);
        }catch(IllegalArgumentException|NullPointerException e){throw new IOException("Isi proyek tidak valid",e);}
    }
}
