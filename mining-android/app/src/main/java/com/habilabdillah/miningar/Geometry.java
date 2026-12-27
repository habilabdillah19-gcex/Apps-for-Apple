package com.habilabdillah.miningar;

import java.util.*;

/** Segment batches shared by plan, orbit and camera; never connect unrelated strings. */
final class Geometry {
    static final class Window {
        static final Window ALL=new Window(Double.NEGATIVE_INFINITY,Double.POSITIVE_INFINITY);
        final double min,max;
        Window(double min,double max){
            if(Double.isNaN(min)||Double.isNaN(max)||min>max||min==Double.POSITIVE_INFINITY||max==Double.NEGATIVE_INFINITY)
                throw new IllegalArgumentException("Rentang RL tidak valid");
            this.min=min;this.max=max;
        }
        boolean all(){return min==Double.NEGATIVE_INFINITY&&max==Double.POSITIVE_INFINITY;}
        static Window finite(double a,double b){if(!Double.isFinite(a)||!Double.isFinite(b))throw new IllegalArgumentException("Masukkan RL valid");return new Window(a,b);}
    }
    static final class Batch {
        final String layer;
        final double[] xyz;
        private SegmentIndex spatial;
        Batch(String l,double[] x){layer=l;xyz=x;}
        int size(){return xyz.length/6;}
        synchronized SegmentIndex spatial(){if(spatial==null)spatial=new SegmentIndex(xyz);return spatial;}
    }
    static final class Builder {
        double[] a=new double[96];int size;
        void add(double[] v){if(size+6>a.length)a=Arrays.copyOf(a,a.length*2);System.arraycopy(v,0,a,size,6);size+=6;}
    }
    final List<Batch> batches;final int segments;
    Geometry(List<Batch> b,int n){batches=Collections.unmodifiableList(b);segments=n;}
    static Geometry build(Design d,Window w){
        Map<String,Builder> map=new LinkedHashMap<>();int total=0;double[] out=new double[6];
        if(d!=null)for(Design.StringLine l:d.lines)for(int i=0;i<l.segments();i++){
            Design.Vertex a=l.points.get(i),b=l.points.get((i+1)%l.points.size());
            if(clip(a,b,w,out)){map.computeIfAbsent(l.layer,k->new Builder()).add(out);total++;}
        }
        List<Batch> result=new ArrayList<>();
        for(Map.Entry<String,Builder> e:map.entrySet())result.add(new Batch(e.getKey(),Arrays.copyOf(e.getValue().a,e.getValue().size)));
        return new Geometry(result,total);
    }
    /** Clips 3D segments exactly at slice planes, including sloping segments. */
    static boolean clip(Design.Vertex a,Design.Vertex b,Window w,double[] out){
        double dz=b.z-a.z,t0=0,t1=1;
        if(dz==0){if(a.z<w.min||a.z>w.max)return false;}
        else{
            double u=(w.min-a.z)/dz,v=(w.max-a.z)/dz;
            t0=Math.max(0,Math.min(u,v));t1=Math.min(1,Math.max(u,v));
            if(t0>t1)return false;
        }
        out[0]=a.e+(b.e-a.e)*t0;out[1]=a.n+(b.n-a.n)*t0;out[2]=a.z+dz*t0;
        out[3]=a.e+(b.e-a.e)*t1;out[4]=a.n+(b.n-a.n)*t1;out[5]=a.z+dz*t1;
        // Single-point tangencies are not drawn as misleading lines.
        return out[0]!=out[3]||out[1]!=out[4]||out[2]!=out[5];
    }
    int visibleCount(Set<String> enabled){int n=0;for(Batch b:batches)if(enabled.contains(b.layer))n+=b.size();return n;}
}
