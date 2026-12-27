package com.habilabdillah.miningar;

import java.util.*;

/** Exact intersection of a digitized XY polyline with the sampled/interpolated triangle surface.
 * No extrapolation across uncovered areas; station is cumulative horizontal grid length. */
final class SurfaceSection {
    static final class Span {
        final double start,end,z0,z1;
        Span(double s,double e,double a,double b){start=s;end=e;z0=a;z1=b;}
        double at(double t){return z0+(z1-z0)*(t-start)/(end-start);}
    }
    final List<Span> spans;final double length,covered,min,max;
    SurfaceSection(List<Span> parts,double length){
        this.spans=Collections.unmodifiableList(parts);this.length=length;
        double lo=Double.POSITIVE_INFINITY,hi=Double.NEGATIVE_INFINITY,sum=0;
        for(Span p:parts){lo=Math.min(lo,Math.min(p.z0,p.z1));hi=Math.max(hi,Math.max(p.z0,p.z1));sum+=p.end-p.start;}
        covered=sum;min=lo;max=hi;
    }
    static SurfaceSection from(DigitizedShape line,SurfaceMesh mesh){
        if(line.polygon||mesh==null)throw new IllegalArgumentException("Garis dan permukaan diperlukan");
        int count=mesh.count();double[] boxes=new double[count*6];
        for(int i=0;i<count;i++){
            int k=i*3;Design.Vertex a=mesh.points[mesh.faces[k]],b=mesh.points[mesh.faces[k+1]],c=mesh.points[mesh.faces[k+2]];
            boxes[i*6]=Math.min(a.e,Math.min(b.e,c.e));boxes[i*6+1]=Math.min(a.n,Math.min(b.n,c.n));
            boxes[i*6+3]=Math.max(a.e,Math.max(b.e,c.e));boxes[i*6+4]=Math.max(a.n,Math.max(b.n,c.n));
        }
        SegmentIndex index=new SegmentIndex(boxes);int[] out=new int[count];List<Span> result=new ArrayList<>();double station=0;long work=0;
        for(int i=1;i<line.points.size();i++){
            if(Thread.currentThread().isInterrupted())throw new IllegalArgumentException("Profil dibatalkan");
            DigitizedShape.Point a=line.points.get(i-1),b=line.points.get(i);double len=DigitizedShape.distance(a,b);
            int found=index.query(Math.min(a.e,b.e),Math.min(a.n,b.n),Math.max(a.e,b.e),Math.max(a.n,b.n),out);
            List<Span> spans=new ArrayList<>();
            for(int j=0;j<found;j++){
                if(++work>2_000_000)throw new IllegalArgumentException("Profil terlalu kompleks; gunakan garis lebih pendek");
                int k=out[j]/2;Design.Vertex p=mesh.points[mesh.faces[k]],q=mesh.points[mesh.faces[k+1]],r=mesh.points[mesh.faces[k+2]];
                double[] t={0,1};if(!clip(a,b,p,q,t)||!clip(a,b,q,r,t)||!clip(a,b,r,p,t)||t[1]-t[0]<1e-10)continue;
                double e0=a.e+(b.e-a.e)*t[0],n0=a.n+(b.n-a.n)*t[0],e1=a.e+(b.e-a.e)*t[1],n1=a.n+(b.n-a.n)*t[1];
                spans.add(new Span(station+len*t[0],station+len*t[1],SurfaceMesh.height(p,q,r,e0,n0),SurfaceMesh.height(p,q,r,e1,n1)));
            }
            spans.sort(Comparator.comparingDouble(x->x.start));
            for(Span p:spans){
                if(!result.isEmpty()){
                    Span last=result.get(result.size()-1);
                    // Shared triangle edges are duplicated in clipping. Reject conflicting overlaps.
                    if(p.start<last.end-1e-7){
                        double end=Math.min(last.end,p.end),start=Math.max(last.start,p.start);
                        if(end>start&&(Math.abs(last.at(start)-p.at(start))>1e-4||Math.abs(last.at(end)-p.at(end))>1e-4))
                            throw new IllegalArgumentException("Permukaan bertumpuk dengan RL berbeda");
                        if(p.end<=last.end+1e-7)continue;
                        p=new Span(last.end,p.end,p.at(last.end),p.z1);
                    }else if(p.start<last.end){if(p.end<=last.end)continue;p=new Span(last.end,p.end,p.at(last.end),p.z1);}
                }
                if(result.size()>=100_000)throw new IllegalArgumentException("Terlalu banyak segmen profil");
                result.add(p);
            }
            station+=len;
        }
        return new SurfaceSection(result,line.length);
    }
    static boolean clip(DigitizedShape.Point a,DigitizedShape.Point b,Design.Vertex p,Design.Vertex q,double[] t){
        double x=q.e-p.e,y=q.n-p.n;
        double fa=x*(a.n-p.n)-y*(a.e-p.e),fb=x*(b.n-p.n)-y*(b.e-p.e);
        if(fa<0&&fb<0)return false;
        if(fa<0)t[0]=Math.max(t[0],fa/(fa-fb));else if(fb<0)t[1]=Math.min(t[1],fa/(fa-fb));
        return t[0]<=t[1];
    }
}
