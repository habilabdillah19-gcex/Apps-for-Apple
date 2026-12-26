package com.habilabdillah.miningar;
import java.util.*;

/** Bounded 2.5D surface preview, XY triangles with sampled or original vertex RL. */
final class SurfaceMesh {
    static final int MAX_VERTICES=25000,MAX_FACES=50000;
    static final String PREVIEW_LAYER="\u001fSURFACE_PREVIEW";
    final String name;final boolean dem;final Design.Vertex[] points;final int[] faces;
    final double minE,maxE,minN,maxN,minZ,maxZ,area,maxEdge;final int skipped;
    SurfaceMesh(String name,boolean dem,Design.Vertex[] points,int[] faces,double maxEdge,int skipped){
        if(name==null||name.isEmpty()||name.length()>512||points.length<3||points.length>MAX_VERTICES||
            faces.length<3||faces.length%3!=0||faces.length/3>MAX_FACES||!Double.isFinite(maxEdge)||maxEdge<=0||skipped<0)
            throw new IllegalArgumentException("Permukaan kosong atau melebihi batas");
        this.name=name;this.dem=dem;this.points=points;this.faces=faces;this.maxEdge=maxEdge;this.skipped=skipped;
        double loE=Double.POSITIVE_INFINITY,loN=loE,loZ=loE,hiE=Double.NEGATIVE_INFINITY,hiN=hiE,hiZ=hiE,ar=0;
        for(int i=0;i<faces.length;i+=3){
            for(int j=0;j<3;j++){int index=faces[i+j];if(index<0||index>=points.length)throw new IllegalArgumentException("Indeks mesh tidak valid");
                Design.Vertex p=points[index];if(p.e<100000||p.e>900000||p.n<0||p.n>10000000||Math.abs(p.z)>10000)throw new IllegalArgumentException("Koordinat/RL mesh di luar batas UTM");
                loE=Math.min(loE,p.e);hiE=Math.max(hiE,p.e);loN=Math.min(loN,p.n);hiN=Math.max(hiN,p.n);loZ=Math.min(loZ,p.z);hiZ=Math.max(hiZ,p.z);
            }
            double d=cross(points[faces[i]],points[faces[i+1]],points[faces[i+2]]);
            if(!Double.isFinite(d)||d<=1e-10)throw new IllegalArgumentException("Face mesh degenerat / orientasi tidak valid");
            ar+=d/2;
        }
        minE=loE;maxE=hiE;minN=loN;maxN=hiN;minZ=loZ;maxZ=hiZ;area=ar;
    }
    static double cross(Design.Vertex a,Design.Vertex b,Design.Vertex c){return (b.e-a.e)*(c.n-a.n)-(b.n-a.n)*(c.e-a.e);}
    static double dist(Design.Vertex a,Design.Vertex b){return Math.hypot(a.e-b.e,a.n-b.n);}
    static double height(Design.Vertex a,Design.Vertex b,Design.Vertex c,double e,double n){
        double x=e-a.e,y=n-a.n,d=cross(a,b,c);
        double u=(x*(c.n-a.n)-y*(c.e-a.e))/d,v=((b.e-a.e)*y-(b.n-a.n)*x)/d;
        return a.z+u*(b.z-a.z)+v*(c.z-a.z);
    }
    int count(){return faces.length/3;}
    boolean within(int i,Geometry.Window w){for(int j=0;j<3;j++){double z=points[faces[i+j]].z;if(z<w.min||z>w.max)return false;}return true;}
    static final class Ints {int[] a=new int[192];int n;void add(int v){if(n==a.length)a=Arrays.copyOf(a,a.length*2);a[n++]=v;}int[] result(){return Arrays.copyOf(a,n);}}
    // DEM sample centers use actual source pixel index, not assumed even output centres.
    static SurfaceMesh fromDem(GeoRaster grid,float[] heights){
        int w=grid.width,h=grid.height;if(w<2||h<2||w*h>MAX_VERTICES||heights.length!=w*h)throw new IllegalArgumentException("Grid DEM terlalu kecil/besar");
        Design.Vertex[] p=new Design.Vertex[w*h];int valid=0;
        int[] ids=new int[w*h];Arrays.fill(ids,-1);double maxEdge=0;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int i=y*w+x;float z=heights[i];
            if(!Float.isFinite(z))continue;if(Math.abs(z)>10000)throw new IllegalArgumentException("RL DEM di luar batas ±10.000 m");
            double sx=Math.floor((x+.5)*grid.sourceWidth/w)+.5,sy=Math.floor((y+.5)*grid.sourceHeight/h)+.5;
            ids[i]=valid;p[valid++]=new Design.Vertex(grid.e(sx,sy),grid.n(sx,sy),z);
        }
        Ints faces=new Ints();int skipped=0;
        for(int y=0;y<h-1;y++)for(int x=0;x<w-1;x++){
            int i=y*w+x,a=ids[i],b=ids[i+1],c=ids[i+w],d=ids[i+w+1];
            if(a<0||b<0||c<0||d<0){skipped+=2;continue;}
            addFace(faces,p,a,b,d);addFace(faces,p,a,d,c);maxEdge=Math.max(maxEdge,Math.max(dist(p[a],p[d]),dist(p[b],p[c])));
        }
        return new SurfaceMesh(grid.name+" · DEM "+w+"×"+h,true,Arrays.copyOf(p,valid),faces.result(),maxEdge,skipped);
    }
    static void addFace(Ints out,Design.Vertex[] p,int a,int b,int c){
        double v=cross(p[a],p[b],p[c]);if(Math.abs(v)<=1e-10)return;
        out.add(a);out.add(v>0?b:c);out.add(v>0?c:b);
    }
    /** Delaunay from exactly the selected visible vertex set. No constraint/breakline guarantee. */
    static SurfaceMesh triangulate(Design design,Set<String> selected,double edge){
        if(design==null||design.skipped>0||!design.utmBounds()||!Double.isFinite(edge)||edge<.1||edge>5000)
            throw new IllegalArgumentException("Desain lengkap UTM dan jarak edge 0,1–5000 m diperlukan");
        TreeMap<Design.Vertex,Design.Vertex> unique=new TreeMap<>((a,b)->{int r=Double.compare(a.e,b.e);return r!=0?r:Double.compare(a.n,b.n);});
        for(Design.StringLine line:design.lines)if(selected.contains(line.layer))for(Design.Vertex p:line.points){
            Design.Vertex prev=unique.putIfAbsent(p,p);
            if(prev!=null&&Math.abs(prev.z-p.z)>1e-6)throw new IllegalArgumentException("XY sama mempunyai RL berbeda; pilih satu permukaan/layer dahulu");
            if(unique.size()>MAX_VERTICES)throw new IllegalArgumentException("Pilih ≤25.000 vertex untuk TIN");
        }
        Design.Vertex[] p=unique.values().toArray(new Design.Vertex[0]);int count=p.length;
        if(count<3)throw new IllegalArgumentException("Minimal 3 vertex unik");
        double e0=p[0].e,n0=p[0].n,minN=n0,maxN=n0;
        for(Design.Vertex v:p){minN=Math.min(minN,v.n);maxN=Math.max(maxN,v.n);}
        double side=Math.max(p[count-1].e-e0,maxN-minN);if(side<1e-5)throw new IllegalArgumentException("Sebaran XY terlalu kecil");
        double[] x=new double[count+3],y=new double[count+3];
        for(int i=0;i<count;i++){x[i]=(p[i].e-e0)/side;y[i]=(p[i].n-n0)/side;}
        x[count]=-32;y[count]=-32;x[count+1]=32;y[count+1]=-32;x[count+2]=0;y[count+2]=32;
        ArrayList<Tri> open=new ArrayList<>();open.add(new Tri(count,count+1,count+2,x,y));Ints result=new Ints();int skipped=0;long work=0;
        HashMap<Long,Edge> boundary=new HashMap<>();
        for(int i=0;i<count;i++){
            if(Thread.currentThread().isInterrupted())throw new IllegalArgumentException("TIN dibatalkan");
            boundary.clear();
            for(int j=open.size()-1;j>=0;j--){
                Tri t=open.get(j);if(++work>35_000_000)throw new IllegalArgumentException("TIN terlalu kompleks; pilih lebih sedikit layer");
                if(t.cx+t.r+1e-10<x[i]){remove(open,j);if(!emit(t,p,count,edge,result))skipped++;continue;}
                double dx=x[i]-t.cx,dy=y[i]-t.cy;
                if(dx*dx+dy*dy<=t.r2+1e-12*Math.max(1,t.r2)){
                    remove(open,j);edge(boundary,t.a,t.b);edge(boundary,t.b,t.c);edge(boundary,t.c,t.a);
                }
            }
            if(boundary.isEmpty())throw new IllegalArgumentException("Triangulasi tidak stabil; periksa titik bertumpuk");
            for(Edge b:boundary.values())if(b.count==1){
                Tri t=new Tri(b.a,b.b,i,x,y);if(t.valid)open.add(t);
            }
        }
        for(Tri t:open)if(!emit(t,p,count,edge,result))skipped++;
        if(result.n==0)throw new IllegalArgumentException("Tidak ada face valid; cek collinear atau batas jarak edge");
        return new SurfaceMesh("TIN desain · "+selected.size()+" layer",false,p,result.result(),edge,skipped);
    }
    static void remove(ArrayList<Tri> list,int i){int j=list.size()-1;if(i!=j)list.set(i,list.get(j));list.remove(j);}
    static boolean emit(Tri t,Design.Vertex[] p,int size,double edge,Ints out){
        if(t.a>=size||t.b>=size||t.c>=size)return true;
        Design.Vertex a=p[t.a],b=p[t.b],c=p[t.c];
        if(dist(a,b)>edge||dist(b,c)>edge||dist(c,a)>edge||Math.abs(cross(a,b,c))<=1e-10)return false;
        addFace(out,p,t.a,t.b,t.c);return true;
    }
    static final class Edge{final int a,b;int count=1;Edge(int a,int b){this.a=a;this.b=b;}}
    static void edge(Map<Long,Edge> map,int a,int b){long k=((long)Math.min(a,b)<<32)|(Math.max(a,b)&0xffffffffL);Edge found=map.get(k);if(found==null)map.put(k,new Edge(a,b));else found.count++;}
    static final class Tri {
        final int a,b,c;final double cx,cy,r2,r;final boolean valid;
        Tri(int a,int b,int c,double[] x,double[] y){this.a=a;this.b=b;this.c=c;
            double ax=x[a],ay=y[a],u=x[b]-ax,v=y[b]-ay,s=x[c]-ax,t=y[c]-ay,d=2*(u*t-v*s);
            double q=u*u+v*v,k=s*s+t*t;cx=ax+(q*t-k*v)/d;cy=ay+(u*k-s*q)/d;r2=(cx-ax)*(cx-ax)+(cy-ay)*(cy-ay);r=Math.sqrt(r2);
            valid=Math.abs(d)>1e-17&&Double.isFinite(r2);
        }
    }
    Geometry wire(Geometry.Window w){
        Geometry.Builder out=new Geometry.Builder();Set<Long> seen=new HashSet<>();double[] seg=new double[6];
        for(int i=0;i<faces.length;i+=3){if(!within(i,w))continue;
            for(int j=0;j<3;j++){int a=faces[i+j],b=faces[i+(j+1)%3];long key=((long)Math.min(a,b)<<32)|(Math.max(a,b)&0xffffffffL);
                if(seen.add(key)&&Geometry.clip(points[a],points[b],w,seg))out.add(seg);
            }
        }
        return new Geometry(Collections.singletonList(new Geometry.Batch(PREVIEW_LAYER,Arrays.copyOf(out.a,out.size))),out.size/6);
    }
    static Geometry append(Geometry base,SurfaceMesh mesh,Geometry.Window window){if(mesh==null)return base;Geometry w=mesh.wire(window);List<Geometry.Batch> l=new ArrayList<>(base.batches);l.addAll(w.batches);return new Geometry(l,base.segments+w.segments);}
}
