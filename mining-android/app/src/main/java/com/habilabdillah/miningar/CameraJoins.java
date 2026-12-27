package com.habilabdillah.miningar;
import java.util.*;

/** Optional display-only links. Never edit survey vertices or infer a closure from screen coordinates. */
final class CameraJoins {
    static final double LIMIT=.05;
    static String source(String layer){
        int i=layer.indexOf(" / ");
        return i<0?"":layer.substring(0,i);
    }
    static Geometry build(Design design, Geometry.Window window,Set<String> visible,boolean enabled){
        Geometry original=Geometry.build(design,window);
        if(!enabled||design==null)return original;
        Map<String,List<Design.StringLine>> files=new LinkedHashMap<>();
        for(Design.StringLine l:design.lines)if(visible.contains(l.layer))
            files.computeIfAbsent(source(l.layer),key->new ArrayList<>()).add(l);
        Map<String,Geometry.Builder> links=new LinkedHashMap<>();
        for(List<Design.StringLine> lines:files.values())join(lines,window,links);
        List<Geometry.Batch> batches=new ArrayList<>(original.batches);
        int total=original.segments;
        for(Map.Entry<String,Geometry.Builder> e:links.entrySet()){
            Geometry.Builder b=e.getValue();
            batches.add(new Geometry.Batch(e.getKey(),Arrays.copyOf(b.a,b.size)));
            total+=b.size/6;
        }
        return new Geometry(batches,total);
    }
    static void join(List<Design.StringLine> lines,Geometry.Window w,Map<String,Geometry.Builder> links){
        int count=0;
        for(Design.StringLine l:lines)count+=l.segments();
        if(count==0)return;
        double[] xyz=new double[count*6];int[] owner=new int[count],hits=new int[count];
        int k=0;
        for(int id=0;id<lines.size();id++){
            Design.StringLine l=lines.get(id);
            for(int i=0;i<l.segments();i++){
                Design.Vertex a=l.points.get(i),b=l.points.get((i+1)%l.points.size());
                owner[k/6]=id;
                xyz[k++]=a.e;xyz[k++]=a.n;xyz[k++]=a.z;
                xyz[k++]=b.e;xyz[k++]=b.n;xyz[k++]=b.z;
            }
        }
        SegmentIndex index=new SegmentIndex(xyz);
        Set<String> used=new HashSet<>();
        long budget=2000000;
        for(int id=0;id<lines.size();id++){
            Design.StringLine line=lines.get(id);
            if(line.closed||line.points.size()<2)continue;
            Design.Vertex first=line.points.get(0),last=line.points.get(line.points.size()-1);
            if(distance(first,last)<1e-7)continue;
            for(Design.Vertex p:new Design.Vertex[]{first,last}){
                if(p.z<w.min||p.z>w.max)continue;
                int n=index.query(p.e-LIMIT,p.n-LIMIT,p.e+LIMIT,p.n+LIMIT,hits);
                if((budget-=n)<0)return;
                Design.Vertex q=null;
                boolean blocked=false;
                // Only a complete chain with at least three distinct corners can close on itself.
                if(line.points.size()>=4&&distance(first,last)<=LIMIT)q=p==first?last:first;
                for(int h=0;h<n;h++){
                    int j=hits[h];if(owner[j/6]==id)continue;
                    double x=xyz[j],y=xyz[j+1],z=xyz[j+2],dx=xyz[j+3]-x,dy=xyz[j+4]-y,dz=xyz[j+5]-z;
                    double len=dx*dx+dy*dy+dz*dz;if(len<1e-14)continue;
                    double t=Math.max(0,Math.min(1,((p.e-x)*dx+(p.n-y)*dy+(p.z-z)*dz)/len));
                    Design.Vertex v=new Design.Vertex(x+t*dx,y+t*dy,z+t*dz);
                    double gap=distance(p,v);
                    if(gap>LIMIT||v.z<w.min||v.z>w.max)continue;
                    if(gap<1e-7||(q!=null&&distance(q,v)>.0001)){blocked=true;break;}
                    Design.Vertex prev=line.points.get(p==first?1:line.points.size()-2);
                    double ux=p.e-prev.e,uy=p.n-prev.n,uz=p.z-prev.z;
                    double dot=ux*dx+uy*dy+uz*dz;
                    if(dot*dot>.95*len*(ux*ux+uy*uy+uz*uz) &&
                       ((t>0&&t<1)||((v.e-p.e)*ux+(v.n-p.n)*uy+(v.z-p.z)*uz)<=0)){blocked=true;break;}
                    q=v;
                }
                if(blocked||q==null||q.z<w.min||q.z>w.max)continue;
                String a=key(p),b=key(q);
                if(!used.add(a.compareTo(b)<0?a+"|"+b:b+"|"+a))continue;
                links.computeIfAbsent(line.layer,l->new Geometry.Builder()).add(new double[]{p.e,p.n,p.z,q.e,q.n,q.z});
            }
        }
    }
    static String key(Design.Vertex p){return Math.round(p.e*1e6)+","+Math.round(p.n*1e6)+","+Math.round(p.z*1e6);}
    static double distance(Design.Vertex a,Design.Vertex b){return Math.hypot(Math.hypot(a.e-b.e,a.n-b.n),a.z-b.z);}
}
