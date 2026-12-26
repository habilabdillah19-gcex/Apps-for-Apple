package com.habilabdillah.miningar;
import java.util.*;

/** Difference of two piecewise-linear 2.5D meshes over their common projected XY footprint.
 * Integrates positive/negative regions separately; does not extrapolate. */
final class SurfaceVolume {
    final double cut,fill,area,designArea,actualArea;final int pairs;
    SurfaceVolume(double c,double f,double a,double d,double act,int n){cut=c;fill=f;area=a;designArea=d;actualArea=act;pairs=n;}
    static final int GRID=64,MAX_WORK=8_000_000;
    static int cell(double v,double lo,double span){return Math.max(0,Math.min(GRID-1,(int)((v-lo)/span*GRID)));}
    static int[] bounds(SurfaceMesh s,int k,double e,double n,double w,double h){
        Design.Vertex a=s.points[s.faces[k]],b=s.points[s.faces[k+1]],c=s.points[s.faces[k+2]];
        return new int[]{cell(Math.min(a.e,Math.min(b.e,c.e)),e,w),cell(Math.max(a.e,Math.max(b.e,c.e)),e,w),cell(Math.min(a.n,Math.min(b.n,c.n)),n,h),cell(Math.max(a.n,Math.max(b.n,c.n)),n,h)};
    }
    static SurfaceVolume compare(SurfaceMesh design,SurfaceMesh actual){
        if(design==null||actual==null||design.dem||!actual.dem)throw new IllegalArgumentException("TIN desain dan DEM aktual diperlukan");
        double e=design.minE,n=design.minN,w=design.maxE-e,h=design.maxN-n;
        if(w<=0||h<=0||actual.maxE<=e||actual.minE>=design.maxE||actual.maxN<=n||actual.minN>=design.maxN)throw new IllegalArgumentException("Tidak ada irisan permukaan");
        SurfaceMesh.Ints[] index=new SurfaceMesh.Ints[GRID*GRID];int work=0;
        for(int i=0;i<design.faces.length;i+=3){int[] b=bounds(design,i,e,n,w,h);
            for(int y=b[2];y<=b[3];y++)for(int x=b[0];x<=b[1];x++){if(++work>MAX_WORK)throw new IllegalArgumentException("Mesh terlalu kompleks untuk volume");
                int k=y*GRID+x;if(index[k]==null)index[k]=new SurfaceMesh.Ints();index[k].add(i);}
        }
        int[] seen=new int[design.count()];Arrays.fill(seen,-1);double[] result=new double[3];int pairs=0;
        double[][] p=new double[12][3],q=new double[12][3],pos=new double[12][3],neg=new double[12][3];
        for(int i=0;i<actual.faces.length;i+=3){
            if(Thread.currentThread().isInterrupted())throw new IllegalArgumentException("Perbandingan dibatalkan");
            Design.Vertex a=actual.points[actual.faces[i]],b=actual.points[actual.faces[i+1]],c=actual.points[actual.faces[i+2]];
            if(Math.max(a.e,Math.max(b.e,c.e))<e||Math.min(a.e,Math.min(b.e,c.e))>design.maxE||
                Math.max(a.n,Math.max(b.n,c.n))<n||Math.min(a.n,Math.min(b.n,c.n))>design.maxN)continue;
            int[] cells=bounds(actual,i,e,n,w,h);
            for(int y=cells[2];y<=cells[3];y++)for(int x=cells[0];x<=cells[1];x++){
                SurfaceMesh.Ints bucket=index[y*GRID+x];if(bucket==null)continue;
                for(int k=0;k<bucket.n;k++){int j=bucket.a[k];if(++work>MAX_WORK)throw new IllegalArgumentException("Irisan terlalu kompleks; gunakan permukaan lebih kecil");
                    if(seen[j/3]==i)continue;seen[j/3]=i;
                    Design.Vertex d=design.points[design.faces[j]],f=design.points[design.faces[j+1]],g=design.points[design.faces[j+2]];
                    if(intersect(a,b,c,d,f,g,p,q,pos,neg,result))pairs++;
                }
            }
        }
        if(result[2]<=1e-9)throw new IllegalArgumentException("Tidak ada luas irisan valid");
        if(result[2]>Math.min(design.area,actual.area)*1.00001+1e-6)throw new IllegalArgumentException("Mesh memiliki area bertumpuk / hasil tidak valid");
        return new SurfaceVolume(result[0],result[1],result[2],design.area,actual.area,pairs);
    }
    static double cross(double ax,double ay,double bx,double by,double px,double py){return (bx-ax)*(py-ay)-(by-ay)*(px-ax);}
    static void set(double[] p,double x,double y,double h){p[0]=x;p[1]=y;p[2]=h;}
    // Clip actual triangle by design triangle; local origin a avoids large UTM cancellation.
    static boolean intersect(Design.Vertex a,Design.Vertex b,Design.Vertex c,Design.Vertex d,Design.Vertex f,Design.Vertex g,
                             double[][] p,double[][] q,double[][] pos,double[][] neg,double[] result){
        set(p[0],0,0,0);set(p[1],b.e-a.e,b.n-a.n,0);set(p[2],c.e-a.e,c.n-a.n,0);
        int n=clip(p,3,q,d.e-a.e,d.n-a.n,f.e-a.e,f.n-a.n);if(n<3)return false;
        n=clip(q,n,p,f.e-a.e,f.n-a.n,g.e-a.e,g.n-a.n);if(n<3)return false;
        n=clip(p,n,q,g.e-a.e,g.n-a.n,d.e-a.e,d.n-a.n);if(n<3)return false;
        double ar=area(q,n);if(ar<=1e-10)return false;
        for(int i=0;i<n;i++){double e=a.e+q[i][0],north=a.n+q[i][1];
            q[i][2]=SurfaceMesh.height(a,b,c,e,north)-SurfaceMesh.height(d,f,g,e,north);}
        int pn=sign(q,n,pos,1),nn=sign(q,n,neg,-1);
        result[0]+=Math.max(0,volume(pos,pn));result[1]+=Math.max(0,-volume(neg,nn));result[2]+=ar;return true;
    }
    static int clip(double[][] in,int n,double[][] out,double ax,double ay,double bx,double by){
        int m=0;double[] a=in[n-1];double pa=cross(ax,ay,bx,by,a[0],a[1]);
        for(int i=0;i<n;i++){double[] b=in[i];double pb=cross(ax,ay,bx,by,b[0],b[1]);boolean ia=pa>=0,ib=pb>=0;
            if(ia!=ib){double t=pa/(pa-pb);set(out[m++],a[0]+(b[0]-a[0])*t,a[1]+(b[1]-a[1])*t,0);}
            if(ib)set(out[m++],b[0],b[1],0);a=b;pa=pb;
        }return m;
    }
    static int sign(double[][] in,int n,double[][] out,int sign){
        int m=0;double[] a=in[n-1];double pa=sign*a[2];
        for(int i=0;i<n;i++){double[] b=in[i];double pb=sign*b[2];boolean ia=pa>=0,ib=pb>=0;
            if(ia!=ib){double t=pa/(pa-pb);set(out[m++],a[0]+(b[0]-a[0])*t,a[1]+(b[1]-a[1])*t,0);}
            if(ib)set(out[m++],b[0],b[1],b[2]);a=b;pa=pb;
        }return m;
    }
    static double area(double[][] p,int n){double a=0;for(int i=1;i<n-1;i++)a+=Math.abs(cross(p[0][0],p[0][1],p[i][0],p[i][1],p[i+1][0],p[i+1][1]))/2;return a;}
    static double volume(double[][] p,int n){double v=0;for(int i=1;i<n-1;i++){double a=Math.abs(cross(p[0][0],p[0][1],p[i][0],p[i][1],p[i+1][0],p[i+1][1]))/2;v+=a*(p[0][2]+p[i][2]+p[i+1][2])/3;}return v;}
}
