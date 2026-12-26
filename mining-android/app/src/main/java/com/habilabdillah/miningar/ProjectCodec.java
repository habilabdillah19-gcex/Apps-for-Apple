package com.habilabdillah.miningar;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.CRC32;

/** Bounded versioned snapshot of parsed geometry, view settings and CRS. No source URI dependency. */
final class ProjectCodec {
    static final int MAGIC=0x4d415250,VERSION=1,MAX_BYTES=24*1024*1024,MAX_FILES=128,MAX_TEXT=4096;
    static final class Snapshot {
        final String title,routeName;final Utm.Crs crs;final Map<String,Design> files;final Design sampleDesign,design,routes;
        final Set<String> visible;final Map<String,Integer> colors;final Geometry.Window window;
        final boolean sample,orbit,labels;
        Snapshot(String title,Utm.Crs crs,Map<String,Design> files,Design sampleDesign,Design routes,String routeName,Set<String> visible,Map<String,Integer> colors,Geometry.Window window,boolean orbit,boolean labels){
            this.title=projectName(title);this.crs=Objects.requireNonNull(crs);this.files=Collections.unmodifiableMap(new LinkedHashMap<>(files));this.sampleDesign=sampleDesign;sample=sampleDesign!=null;
            if(files.size()>MAX_FILES||sample&&!files.isEmpty()||!sample&&files.isEmpty()&&routes==null)throw new IllegalArgumentException("Proyek kosong atau melebihi batas");
            design=sample?sampleDesign:files.isEmpty()?null:ProjectDesign.merge(files);
            if(sample&&routes!=null)throw new IllegalArgumentException("Contoh sintetis tidak boleh digabung rute");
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
    static byte[] encode(Snapshot s)throws IOException{
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        OutputStream bounded=new OutputStream(){
            void check(int n)throws IOException{if(n<0||buf.size()>MAX_BYTES-n)throw new IOException("Proyek terlalu besar");}
            @Override public void write(int b)throws IOException{check(1);buf.write(b);}
            @Override public void write(byte[] b,int o,int n)throws IOException{check(n);buf.write(b,o,n);}
        };
        try(DataOutputStream out=new DataOutputStream(bounded)){
            putText(out,s.title);out.writeInt(s.crs.zone);out.writeBoolean(s.crs.south);out.writeBoolean(s.sample);
            out.writeInt(s.files.size());for(Map.Entry<String,Design> f:s.files.entrySet()){putText(out,f.getKey());putDesign(out,f.getValue());}
            if(s.sample)putDesign(out,s.sampleDesign);
            out.writeBoolean(s.routes!=null);if(s.routes!=null){putText(out,s.routeName);putDesign(out,s.routes);}
            out.writeInt(s.visible.size());for(String l:new TreeSet<>(s.visible))putText(out,l);
            out.writeInt(s.colors.size());for(String l:new TreeSet<>(s.colors.keySet())){putText(out,l);out.writeInt(s.colors.get(l));}
            out.writeBoolean(s.window.all());if(!s.window.all()){out.writeDouble(s.window.min);out.writeDouble(s.window.max);}
            out.writeBoolean(s.orbit);out.writeBoolean(s.labels);
        }
        byte[] payload=buf.toByteArray();if(payload.length>MAX_BYTES)throw new IOException("Proyek terlalu besar untuk disimpan");
        CRC32 crc=new CRC32();crc.update(payload);ByteArrayOutputStream result=new ByteArrayOutputStream(payload.length+20);
        try(DataOutputStream out=new DataOutputStream(result)){out.writeInt(MAGIC);out.writeInt(VERSION);out.writeInt(payload.length);out.writeLong(crc.getValue());out.write(payload);}
        return result.toByteArray();
    }
    static Snapshot decode(InputStream input)throws IOException{
        DataInputStream stream=new DataInputStream(input);
        if(stream.readInt()!=MAGIC||stream.readInt()!=VERSION)throw new IOException("Format proyek tidak didukung");
        int size=count(stream.readInt(),MAX_BYTES,"ukuran proyek");long expected=stream.readLong();byte[] bytes=new byte[size];stream.readFully(bytes);
        if(stream.read()!=-1)throw new IOException("Data tambahan tidak dikenal");
        CRC32 crc=new CRC32();crc.update(bytes);if(crc.getValue()!=expected)throw new IOException("Checksum proyek tidak cocok");
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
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
            boolean orbit=in.readBoolean(),labels=in.readBoolean();if(in.read()!=-1)throw new IOException("Data proyek tidak valid");
            return new Snapshot(title,crs,files,sampleDesign,route,routeName,visible,colors,window,orbit,labels);
        }catch(IllegalArgumentException|NullPointerException e){throw new IOException("Isi proyek tidak valid",e);}
    }
}
