package com.habilabdillah.miningar;
import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.util.*;

/** Private app storage (not shared storage); atomic writes retain prior snapshot on failure. */
final class ProjectStore {
    private static final String EXT=".marp";
    final File directory;
    ProjectStore(Context ctx){directory=new File(ctx.getFilesDir(),"projects");}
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
        byte[] bytes=ProjectCodec.encode(s);AtomicFile af=new AtomicFile(path(s.title));FileOutputStream out=null;
        try{out=af.startWrite();out.write(bytes);af.finishWrite(out);out=null;}catch(IOException|RuntimeException ex){if(out!=null)af.failWrite(out);throw ex;}
        try(FileInputStream verify=af.openRead()){byte[] b=new byte[8192];int off=0,n;while((n=verify.read(b))!=-1){if(off+n>bytes.length)throw new IOException("Verifikasi penyimpanan gagal");for(int i=0;i<n;i++)if(b[i]!=bytes[off+i])throw new IOException("Verifikasi penyimpanan gagal");off+=n;}if(off!=bytes.length)throw new IOException("Verifikasi penyimpanan gagal");}
    }
    ProjectCodec.Snapshot load(String name)throws IOException{
        AtomicFile af=new AtomicFile(path(name));try(FileInputStream in=af.openRead()){
            if(in.getChannel().size()>ProjectCodec.MAX_BYTES+20L)throw new IOException("Proyek terlalu besar");
            ProjectCodec.Snapshot s=ProjectCodec.decode(in);if(!s.title.equals(name))throw new IOException("Nama proyek tidak cocok");return s;
        }
    }
    void delete(String name){new AtomicFile(path(name)).delete();}
}
