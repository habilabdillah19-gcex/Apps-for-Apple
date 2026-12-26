package com.habilabdillah.miningar;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;

final class PlanView extends View {
    static final int MINT=0xff52ffc0,WHITE=0xffeaf4f2,NAVY=0xff10151d;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    final ScaleGestureDetector pinch; Design design,routes; Set<String> visible=new HashSet<>();
    Geometry.Window window=Geometry.Window.ALL;
    Geometry geometry=Geometry.build(null,window),routeGeometry=geometry;
    double centerE,centerN,centerZ;float zoom=1,panX,panY,lastX,lastY;boolean panning,orbit,panMode;
    double yaw=35,pitch=52;
    float[] pixels=new float[0];Map<String,Integer> colors=Collections.emptyMap();boolean labels=true;RlLabels annotations;
    SurfaceMesh surface;boolean textureSurface=true;final SurfacePaint surfacePaint=new SurfacePaint();
    GeoRaster raster;Bitmap rasterBitmap;boolean rasterOn=true,fitTargetRaster=false;int rasterOpacity=75;
    final Paint rasterPaint=new Paint(Paint.FILTER_BITMAP_FLAG);final Matrix rasterMatrix=new Matrix();
    final float[] rasterSrc=new float[6],rasterDst=new float[6];
    PlanView(Context c){super(c);setContentDescription("Denah UTM 2D / model string 3D");
        pinch=new ScaleGestureDetector(c,new ScaleGestureDetector.SimpleOnScaleGestureListener(){@Override public boolean onScale(ScaleGestureDetector d){zoom=Math.max(.2f,Math.min(50f,zoom*d.getScaleFactor()));invalidate();return true;}});
    }
    void setData(Design d,Design r,Set<String> v,Geometry.Window f){
        design=d;routes=r;visible=v;window=f;geometry=Geometry.build(d,window);routeGeometry=Geometry.build(r,Geometry.Window.ALL);fit();
    }
    void setRaster(GeoRaster next,boolean show,int opacity){
        boolean changed=raster!=next;raster=next;rasterOn=show;rasterOpacity=opacity;
        if(changed){rasterBitmap=next==null?null:Bitmap.createBitmap(next.pixels,next.width,next.height,Bitmap.Config.ARGB_8888);
            if(design==null&&routes==null||fitTargetRaster)fit();}
        invalidate();
    }
    void fitRaster(){if(raster==null)return;orbit=false;fitTargetRaster=true;centerE=(raster.minE+raster.maxE)/2;centerN=(raster.minN+raster.maxN)/2;centerZ=0;zoom=1;panX=panY=0;invalidate();}
    boolean rasterVisible(){return rasterBitmap!=null&&rasterOn&&!orbit&&rasterOpacity>0;}
    void setSurface(SurfaceMesh mesh,boolean texture){
        boolean changed=surface!=mesh;surface=mesh;textureSurface=texture;
        if(android.os.Build.VERSION.SDK_INT<29)setLayerType(mesh==null?View.LAYER_TYPE_NONE:View.LAYER_TYPE_SOFTWARE,null);
        if(changed&&orbit)fit();else invalidate();
    }
    void setStyles(Map<String,Integer> selected,boolean showLabels){colors=new HashMap<>(selected);labels=showLabels;invalidate();}
    void setWindow(Geometry.Window f){window=f;geometry=Geometry.build(design,f);invalidate();}
    void setOrbit(boolean on){orbit=on;panMode=false;fit();}
    void fit(){
        fitTargetRaster=false;Design d=design!=null?design:routes;if(orbit&&surface!=null){centerE=(surface.minE+surface.maxE)/2;centerN=(surface.minN+surface.maxN)/2;centerZ=(surface.minZ+surface.maxZ)/2;}else if(d!=null){centerE=(d.minE+d.maxE)/2;centerN=(d.minN+d.maxN)/2;centerZ=(d.minZ+d.maxZ)/2;}
        else if(raster!=null){fitRaster();return;}
        else if(surface!=null){centerE=(surface.minE+surface.maxE)/2;centerN=(surface.minN+surface.maxN)/2;centerZ=(surface.minZ+surface.maxZ)/2;}
        zoom=1;panX=panY=0;invalidate();
    }
    float dp(float x){return x*getResources().getDisplayMetrics().density;}
    static int color(String layer){return LayerStyle.color(layer,Collections.emptyMap());}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);c.drawColor(NAVY);float w=getWidth(),h=getHeight();
        p.setColor(0xff25333f);p.setStrokeWidth(1);
        if(!orbit){
            for(float x=w/2%dp(32);x<w;x+=dp(32))c.drawLine(x,0,x,h,p);
            for(float y=h/2%dp(32);y<h;y+=dp(32))c.drawLine(0,y,w,y,p);
        }
        Design d=design!=null?design:routes;
        if(d==null&&raster==null&&surface==null){p.setColor(0xff8495a5);p.setTextSize(dp(15));p.setTextAlign(Paint.Align.CENTER);c.drawText("Impor DXF / STR untuk mulai",w/2,h/2,p);return;}
        boolean meshFit=surface!=null&&(orbit||d==null&&raster==null),rasterFit=!meshFit&&raster!=null&&(fitTargetRaster||d==null);
        double spanE=Math.max(20,meshFit?surface.maxE-surface.minE:rasterFit?raster.maxE-raster.minE:d.maxE-d.minE),spanN=Math.max(20,meshFit?surface.maxN-surface.minN:rasterFit?raster.maxN-raster.minN:d.maxN-d.minN),spanZ=meshFit?surface.maxZ-surface.minZ:rasterFit?0:d.maxZ-d.minZ;
        double side=Math.max(20,Math.sqrt(spanE*spanE+spanN*spanN+spanZ*spanZ));
        double scale=orbit?Math.min(Math.max(1,w-dp(54)),Math.max(1,h-dp(80)))/side*zoom:
            Math.min(Math.max(1,w-dp(54))/spanE,Math.max(1,h-dp(64))/spanN)*zoom;
        double y=Math.toRadians(orbit?yaw:0),t=Math.toRadians(orbit?pitch:90);
        double co=Math.cos(y),si=Math.sin(y),ct=Math.cos(t),st=Math.sin(t);
        float cx=w/2+panX,cy=h/2+panY;
        annotations=labels?new RlLabels(w,h,dp(1),dp(54),dp(42)):null;
        c.save();c.clipRect(0,0,w,h);
        if(orbit&&d!=null)drawGrid(c,d,scale,cx,cy,co,si,ct,st);
        if(rasterVisible())drawRaster(c,scale,cx,cy);
        if(surface!=null&&(orbit||d==null&&raster==null))surfacePaint.draw(c,this,surface,scale,cx,cy,co,si,ct,st);
        draw(c,geometry,scale,cx,cy,co,si,ct,st,false);
        if(!orbit)draw(c,routeGeometry,scale,cx,cy,co,si,ct,st,true);
        if(annotations!=null)RlLabelPaint.draw(c,p,annotations.list,dp(1));
        c.restore();
        p.setColor(WHITE);p.setTextSize(dp(11));p.setTextAlign(Paint.Align.LEFT);
        if(orbit){
            c.drawText("3D • SKALA Z 1:1",dp(12),dp(20),p);
            p.setColor(0xff94a5b5);c.drawText(String.format(Locale.US,"Az %.0f°  /  Elev %.0f°",yaw,pitch),dp(12),dp(36),p);
            // Axis triad indicates grid orientation, not a magnetic compass.
            float ax=dp(36),ay=h-dp(38),len=dp(22);
            axis(c,"E",ax,ay,len*co,len*si*st,0xffffce74);
            axis(c,"N",ax,ay,-len*si,len*co*st,0xff52ffc0);
            axis(c,"Z",ax,ay,0,len*ct,0xff6cbdfd);
        }else{
            c.drawText("N",dp(16),dp(22),p);p.setStrokeWidth(dp(1));c.drawLine(dp(20),dp(28),dp(20),dp(47),p);
            double metres=Math.pow(10,Math.floor(Math.log10(dp(80)/scale)));float length=(float)(metres*scale);
            c.drawLine(dp(14),h-dp(20),dp(14)+length,h-dp(20),p);c.drawText(String.format(Locale.US,"%g m",metres),dp(14),h-dp(26),p);
        }
        p.setColor(WHITE);p.setTextAlign(Paint.Align.RIGHT);c.drawText(orbit?(surface==null?"MODEL STRING 3D":surface.dem?"DEM SAMPEL":"TIN PERKIRAAN"):rasterVisible()?"GEOTIFF · GRID N":"DENAH UTM · GRID N",w-dp(12),dp(20),p);
        if(geometry.visibleCount(visible)==0&&design!=null){p.setColor(0xffffce74);p.setTextAlign(Paint.Align.CENTER);c.drawText("Tidak ada segmen desain dalam filter",w/2,h/2,p);}
    }
    void drawRaster(Canvas c,double scale,float cx,float cy){
        // 3 corner pairs uniquely determine the source-pixel affine, including rotated/skewed TIFFs.
        rasterSrc[0]=0;rasterSrc[1]=0;rasterSrc[2]=raster.width;rasterSrc[3]=0;rasterSrc[4]=0;rasterSrc[5]=raster.height;
        double[] q=raster.corners();for(int i=0;i<3;i++){
            rasterDst[2*i]=screenX(q[2*i],q[2*i+1],scale,cx,1,0);
            rasterDst[2*i+1]=screenY(q[2*i],q[2*i+1],0,scale,cy,1,0,0,1);
        }
        if(rasterMatrix.setPolyToPoly(rasterSrc,0,rasterDst,0,3)){
            rasterPaint.setAlpha(Math.round(rasterOpacity*255/100f));c.drawBitmap(rasterBitmap,rasterMatrix,rasterPaint);
        }
    }
    void axis(Canvas c,String s,float x,float y,double dx,double dy,int color){
        p.setColor(color);p.setStrokeWidth(dp(1.5f));p.setTextAlign(Paint.Align.CENTER);
        c.drawLine(x,y,x+(float)dx,y-(float)dy,p);c.drawText(s,x+(float)dx*1.3f,y-(float)dy*1.3f,p);
    }
    float screenX(double e,double n,double s,float cx,double co,double si){return (float)(cx+((e-centerE)*co-(n-centerN)*si)*s);}
    float screenY(double e,double n,double z,double s,float cy,double co,double si,double ct,double st){
        return (float)(cy-(((e-centerE)*si+(n-centerN)*co)*st+(z-centerZ)*ct)*s);
    }
    void drawGrid(Canvas c,Design d,double s,float cx,float cy,double co,double si,double ct,double st){
        p.setColor(0xff263746);p.setStrokeWidth(dp(.75f));
        double z=d.minZ,spanE=Math.max(10,d.maxE-d.minE),spanN=Math.max(10,d.maxN-d.minN);
        for(int i=0;i<=8;i++){
            double e=d.minE+spanE*i/8,n=d.minN+spanN*i/8;
            gridLine(c,e,d.minN,e,d.minN+spanN,z,s,cx,cy,co,si,ct,st);
            gridLine(c,d.minE,n,d.minE+spanE,n,z,s,cx,cy,co,si,ct,st);
        }
    }
    void gridLine(Canvas c,double a,double b,double e,double n,double z,double s,float cx,float cy,double co,double si,double ct,double st){
        c.drawLine(screenX(a,b,s,cx,co,si),screenY(a,b,z,s,cy,co,si,ct,st),screenX(e,n,s,cx,co,si),screenY(e,n,z,s,cy,co,si,ct,st),p);
    }
    void draw(Canvas c,Geometry g,double s,float cx,float cy,double co,double si,double ct,double st,boolean route){
        for(Geometry.Batch batch:g.batches){
            if(!route&&!visible.contains(batch.layer))continue;
            int color=route?0xffffce74:LayerStyle.color(batch.layer,colors);p.setColor(color);p.setStrokeWidth(dp(route?2.2f:1.25f));
            double[] a=batch.xyz;int size=a.length/3*2;if(pixels.length<size)pixels=new float[size];
            for(int i=0,j=0;i<a.length;i+=3){
                pixels[j++]=screenX(a[i],a[i+1],s,cx,co,si);pixels[j++]=screenY(a[i],a[i+1],a[i+2],s,cy,co,si,ct,st);
            }
            if(rasterVisible()){p.setColor(0x99202832);p.setStrokeWidth(dp(route?4f:3f));c.drawLines(pixels,0,size,p);p.setColor(color);p.setStrokeWidth(dp(route?2.2f:1.25f));}
            c.drawLines(pixels,0,size,p);
            if(!route&&annotations!=null&&!annotations.full())for(int i=0,j=0;i<a.length&&!annotations.full();i+=6,j+=4){
                if(!RlLabels.horizontal(a[i+2],a[i+5]))continue;
                float x=(pixels[j]+pixels[j+2])/2,y=(pixels[j+1]+pixels[j+3])/2;
                annotations.add(x,y,(a[i+2]+a[i+5])/2,color,Math.hypot(pixels[j]-pixels[j+2],pixels[j+1]-pixels[j+3]));
            }
        }
    }
    @Override public boolean onTouchEvent(android.view.MotionEvent e){
        pinch.onTouchEvent(e);
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:lastX=e.getX();lastY=e.getY();panning=true;return true;
            case MotionEvent.ACTION_POINTER_DOWN:panning=false;return true;
            case MotionEvent.ACTION_MOVE:if(panning&&e.getPointerCount()==1){
                float dx=e.getX()-lastX,dy=e.getY()-lastY;
                if(orbit&&!panMode){yaw=((yaw+dx*.4)%360+360)%360;pitch=Math.max(10,Math.min(89,pitch+dy*.25));}
                else{panX+=dx;panY+=dy;}
                lastX=e.getX();lastY=e.getY();invalidate();}return true;
            case MotionEvent.ACTION_UP:performClick();panning=false;return true;
            case MotionEvent.ACTION_CANCEL:panning=false;return true;
            default:return true;
        }
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
