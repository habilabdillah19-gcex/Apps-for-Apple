package com.habilabdillah.miningar;
import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.util.*;

/** Private app storage (not shared storage); atomic writes retain prior snapshot on failure. */
final class ProjectStore {
    private static final String EXT=".marp";
    final File directory;final Context context;
    ProjectStore(Context ctx){context=ctx.getApplicationContext();directory=new File(ctx.getFilesDir(),"projects");}
    File path(String name){return new File(directory,ProjectCodec.projectName(name)+EXT);}
    boolean exists(String name){return path(name).isFile()||new File(path(name).getPath()+".bak").isFile();}
    List<String> names(){
        TreeSet<String> names=new TreeSet<>();
        File[] files=directory.listFiles();if(files!=null)for(File f:files){
            String n=f.getName();if(n.endsWith(EXT+".bak"))n=n.substring(0,n.length()-4);
            if(n.endsWith(EXT)){String title=n.substring(0,n.length()-EXT.length());try{names.add(ProjectCodec.projectName(title));}catch(IllegalArgumentException ignored){}}
        }
        return new ArrayList<>(names);
    }
    void save(ProjectCodec.Snapshot s)throws IOException{
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Penyimpanan proyek tidak tersedia");
        if(!exists(s.title)&&names().size()>=24)throw new IOException("Maksimum 24 proyek tersimpan");
        AtomicFile af=new AtomicFile(path(s.title));FileOutputStream out=null;
        try{out=af.startWrite();ProjectCodec.write(out,s);af.finishWrite(out);out=null;}catch(IOException|RuntimeException ex){if(out!=null)af.failWrite(out);throw ex;}
        // Verify persisted header, byte count and checksum without allocating a second raster.
        try(DataInputStream verify=new DataInputStream(new BufferedInputStream(af.openRead(),65536))){
            if(verify.readInt()!=ProjectCodec.MAGIC||verify.readInt()!=ProjectCodec.VERSION)throw new IOException("Verifikasi penyimpanan gagal");
            int remaining=ProjectCodec.count(verify.readInt(),ProjectCodec.MAX_BYTES,"ukuran proyek");long expected=verify.readLong();
            java.util.zip.CRC32 crc=new java.util.zip.CRC32();byte[] buf=new byte[65536];
            while(remaining>0){int n=verify.read(buf,0,Math.min(remaining,buf.length));if(n<0)throw new EOFException("Proyek terpotong");crc.update(buf,0,n);remaining-=n;}
            if(verify.read()!=-1||crc.getValue()!=expected)throw new IOException("Verifikasi penyimpanan gagal");
        }
    }
    ProjectCodec.Snapshot load(String name)throws IOException{
        AtomicFile af=new AtomicFile(path(name));try(FileInputStream in=af.openRead()){
            if(in.getChannel().size()>ProjectCodec.MAX_BYTES+20L)throw new IOException("Proyek terlalu besar");
            ProjectCodec.Snapshot s=ProjectCodec.decode(in,new DeviceProfile(context).rasterSide());if(!s.title.equals(name))throw new IOException("Nama proyek tidak cocok");return s;
        }
    }
    void delete(String name){new AtomicFile(path(name)).delete();}
}
