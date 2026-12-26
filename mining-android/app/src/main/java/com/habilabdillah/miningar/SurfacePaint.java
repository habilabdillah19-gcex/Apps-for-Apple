package com.habilabdillah.miningar;
import android.graphics.*;
import java.util.*;

/** Orthographic painter over generated triangles. Texture coordinates use inverse GeoTIFF affine.
 * Ordering is far-to-near; original linework remains an explicit x-ray overlay. */
final class SurfacePaint {
    private SurfaceMesh last;private double lastYaw=Double.NaN,lastPitch=Double.NaN;
    private Integer[] order;private double[] depth;
    private float[] xy=new float[0],uv=new float[0];private int[] colors=new int[0];
    private final float[] t=new float[6];private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private Bitmap bitmap;private BitmapShader shader;
    void draw(Canvas c,PlanView v,SurfaceMesh m,double scale,float cx,float cy,double co,double si,double ct,double st){
        int n=m.count();if(last!=m){
            order=new Integer[n];depth=new double[n];for(int i=0;i<n;i++)order[i]=i;
            xy=new float[n*6];uv=new float[n*6];colors=new int[n*3];last=m;lastYaw=Double.NaN;
        }
        if(lastYaw!=v.yaw||lastPitch!=v.pitch){
            for(int i=0;i<n;i++){double d=0;for(int j=0;j<3;j++){Design.Vertex a=m.points[m.faces[i*3+j]];d+=((a.e-m.minE)*si+(a.n-m.minN)*co)*ct-a.z*st;}depth[i]=d;}
            Arrays.sort(order,(a,b)->Double.compare(depth[b],depth[a]));lastYaw=v.yaw;lastPitch=v.pitch;
        }
        boolean canTexture=v.textureSurface&&v.rasterBitmap!=null&&v.rasterOn&&v.rasterOpacity>0;
        if(bitmap!=v.rasterBitmap){bitmap=v.rasterBitmap;shader=bitmap==null?null:new BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);}
        int faces=0;boolean runTexture=false;
        for(int index:order){int k=index*3;if(!m.within(k,v.window))continue;
            Design.Vertex a=m.points[m.faces[k]],b=m.points[m.faces[k+1]],d=m.points[m.faces[k+2]];
            boolean textured=canTexture&&v.raster.texture(a.e,a.n,t,0)&&v.raster.texture(b.e,b.n,t,2)&&v.raster.texture(d.e,d.n,t,4);
            if(faces>0&&runTexture!=textured){flush(c,faces,runTexture,v.rasterOpacity);faces=0;}
            runTexture=textured;int at=faces*6;
            xy[at]=v.screenX(a.e,a.n,scale,cx,co,si);xy[at+1]=v.screenY(a.e,a.n,a.z,scale,cy,co,si,ct,st);
            xy[at+2]=v.screenX(b.e,b.n,scale,cx,co,si);xy[at+3]=v.screenY(b.e,b.n,b.z,scale,cy,co,si,ct,st);
            xy[at+4]=v.screenX(d.e,d.n,scale,cx,co,si);xy[at+5]=v.screenY(d.e,d.n,d.z,scale,cy,co,si,ct,st);
            if(textured)System.arraycopy(t,0,uv,at,6);
            int color=shade(m,a,b,d);colors[faces*3]=colors[faces*3+1]=colors[faces*3+2]=color;
            faces++;if(faces>=4096){flush(c,faces,runTexture,v.rasterOpacity);faces=0;}
        }
        if(faces>0)flush(c,faces,runTexture,v.rasterOpacity);
        p.setShader(null);p.setAlpha(255);
    }
    void flush(Canvas c,int count,boolean textured,int opacity){
        p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);
        // Draw opaque shaded terrain beneath the texture, so opacity reveals the actual mesh.
        p.setShader(null);p.setAlpha(255);c.drawVertices(Canvas.VertexMode.TRIANGLES,count*6,xy,0,null,0,colors,0,null,0,0,p);
        if(textured){p.setShader(shader);p.setAlpha(Math.round(opacity*2.55f));c.drawVertices(Canvas.VertexMode.TRIANGLES,count*6,xy,0,uv,0,null,0,null,0,0,p);p.setShader(null);p.setAlpha(255);}
    }
    static int shade(SurfaceMesh m,Design.Vertex a,Design.Vertex b,Design.Vertex c){
        double ux=b.e-a.e,uy=b.n-a.n,uz=b.z-a.z,vx=c.e-a.e,vy=c.n-a.n,vz=c.z-a.z;
        double nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx,len=Math.sqrt(nx*nx+ny*ny+nz*nz);
        double light=.43+.57*Math.max(0,(-.45*nx+.35*ny+.82*nz)/len);
        double range=Math.max(.01,m.maxZ-m.minZ),f=((a.z+b.z+c.z)/3-m.minZ)/range;
        int r=(int)((m.dem?90+75*f:48+110*f)*light),g=(int)((m.dem?119+65*f:105+90*f)*light),bl=(int)((m.dem?93+48*f:130+60*f)*light);
        return Color.rgb(Math.min(255,r),Math.min(255,g),Math.min(255,bl));
    }
}
