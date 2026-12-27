package com.habilabdillah.miningar;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/** Optional private-data regression. Inputs stay local; no hardcoded source filenames. */
public final class RealDataChecks {
    public static void main(String[] args)throws Exception{
        Map<String,Design> files=new LinkedHashMap<>();
        try(java.util.stream.Stream<Path> stream=Files.list(Paths.get(args[0]))){
            for(Path p:(Iterable<Path>)stream.sorted()::iterator){
                String name=p.getFileName().toString(), ext=name.toLowerCase(Locale.ROOT);
                if(!ext.endsWith(".str")&&!ext.endsWith(".dxf"))continue;
                Design d=ext.endsWith(".str")?StrReader.read(Files.readAllBytes(p)):DxfReader.read(Files.newBufferedReader(p,StandardCharsets.UTF_8));
                Geometry g=Geometry.build(d,Geometry.Window.ALL);
                System.out.printf(Locale.ROOT,"%s: %d strings, %d vertices, %d drawable segments, %d layers, %d skipped, UTM bounds=%b%n",name,d.lines.size(),d.vertices,g.segments,d.layers().size(),d.skipped,d.utmBounds());
                files.put(name,d);
            }
        }
        if(files.isEmpty())throw new AssertionError("No source files");
        Design d=ProjectDesign.merge(files);Geometry g=Geometry.build(d,Geometry.Window.ALL);
        // Placeholder CRS is for roundtrip testing only; actual source CRS is not inferred.
        ProjectCodec.Snapshot snapshot=new ProjectCodec.Snapshot("Private QA",new Utm.Crs(50,true),files,null,null,"",d.layers(),Collections.emptyMap(),Geometry.Window.ALL,false,true);
        byte[] data=ProjectCodec.encode(snapshot);
        ProjectCodec.Snapshot copy=ProjectCodec.decode(new java.io.ByteArrayInputStream(data));
        Geometry restored=Geometry.build(copy.design,Geometry.Window.ALL);
        if(g.segments!=restored.segments||g.batches.size()!=restored.batches.size())throw new AssertionError("Roundtrip geometry");
        Random r=new Random(120);
        long queries=0;
        for(int b=0;b<g.batches.size();b++){
            Geometry.Batch batch=g.batches.get(b);double[] x=batch.xyz;int[] out=new int[batch.size()];
            if(!batch.layer.equals(restored.batches.get(b).layer)||!Arrays.equals(x,restored.batches.get(b).xyz))throw new AssertionError("Roundtrip coordinates");
            for(int j=0;j<40;j++){
                int q=r.nextInt(batch.size())*6;double e=x[q],n=x[q+1],rad=1+r.nextDouble()*100;
                int k=batch.spatial().query(e-rad,n-rad,e+rad,n+rad,out),count=0;
                for(int i=0;i<x.length;i+=6)if(Math.min(x[i],x[i+3])<=e+rad&&Math.max(x[i],x[i+3])>=e-rad&&Math.min(x[i+1],x[i+4])<=n+rad&&Math.max(x[i+1],x[i+4])>=n-rad){if(count>=k||out[count++]!=i)throw new AssertionError("BVH mismatch");}
                if(count!=k)throw new AssertionError("BVH count");queries++;
            }
        }
        System.out.printf(Locale.ROOT,"PASS %d files, %d vertices, %d segments, %d skipped, %d spatial queries, exact snapshot roundtrip (%d bytes)%n",files.size(),d.vertices,g.segments,d.skipped,queries,data.length);
    }
}
