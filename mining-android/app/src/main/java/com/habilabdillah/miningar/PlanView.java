package com.habilabdillah.miningar;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.*;

final class PlanView extends View {
    static final int MINT=0xffb7e18e,WHITE=0xfff9f3e1,NAVY=0xff171b16;
    MiningUi palette=new MiningUi(false);
    static final class Selection {final String layer;final double e,n,z,length;Selection(String l,double e,double n,double z,double length){layer=l;this.e=e;this.n=n;this.z=z;this.length=length;}}
    List<DigitizedShape> measurements=Collections.emptyList();List<DigitizedShape.Point> draft=Collections.emptyList();
    boolean digitizing,draftPolygon;java.util.function.Consumer<DigitizedShape.Point> onDigitize;
    final Paint measurePaint=new Paint(Paint.ANTI_ALIAS_FLAG);final Path measurePath=new Path();
    Selection selected;java.util.function.Consumer<Selection> onSelection;float downX,downY;boolean moved;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    final ScaleGestureDetector pinch; Design design,routes; Set<String> visible=new HashSet<>();
    Geometry.Window window=Geometry.Window.ALL;
    Geometry geometry=Geometry.build(null,window),routeGeometry=geometry;
    double centerE,centerN,centerZ;float zoom=1,panX,panY,lastX,lastY;boolean panning,orbit,panMode;
    double yaw=35,pitch=52;
    MapFix.Plotted userLocation;final Paint userPaint=new Paint(Paint.ANTI_ALIAS_FLAG);final Path headingPath=new Path();
    void setUserLocation(MapFix.Plotted position){if(userLocation==null&&position==null)return;userLocation=position;invalidate();}
    void centerUser(MapFix.Plotted position){centerE=position.e;centerN=position.n;panX=panY=0;invalidate();}
    boolean userOnScreen(MapFix.Plotted position){double s=baseScale(false)*zoom;float x=screenX(position.e,position.n,s,getWidth()/2f+panX,1,0),y=screenY(position.e,position.n,0,s,getHeight()/2f+panY,1,0,0,1);return x>=0&&x<=getWidth()&&y>=0&&y<=getHeight();}
    void drawUser(Canvas c,double scale,float cx,float cy){
        MapFix.Plotted f=userLocation;if(f==null)return;
        float x=screenX(f.e,f.n,scale,cx,1,0),y=screenY(f.e,f.n,0,scale,cy,1,0,0,1),radius=(float)(f.accuracy*scale);
        Paint q=userPaint;int blue=0xff2169e8;q.setStyle(Paint.Style.FILL);q.setColor(0x272169e8);if(Float.isFinite(radius)&&radius>1)c.drawCircle(x,y,radius,q);
        if(radius>dp(10)&&Float.isFinite(radius)){q.setStyle(Paint.Style.STROKE);q.setColor(0x922169e8);q.setStrokeWidth(dp(1));c.drawCircle(x,y,radius,q);q.setStyle(Paint.Style.FILL);}
        if(!userOnScreen(f))return;
        if(Double.isFinite(f.heading)){c.save();c.translate(x,y);c.rotate((float)f.heading);headingPath.reset();headingPath.moveTo(0,-dp(19));headingPath.lineTo(-dp(6),-dp(6));headingPath.lineTo(dp(6),-dp(6));headingPath.close();q.setColor(0xffffffff);q.setStrokeWidth(dp(2));q.setStyle(Paint.Style.FILL_AND_STROKE);c.drawPath(headingPath,q);q.setStyle(Paint.Style.FILL);q.setColor(blue);c.drawPath(headingPath,q);c.restore();}
        q.setColor(0xffffffff);c.drawCircle(x,y,dp(8.5f),q);q.setColor(blue);c.drawCircle(x,y,dp(6),q);
    }
    float[] pixels=new float[0];int[] spatialOffsets=new int[0];Map<String,Integer> colors=Collections.emptyMap();boolean labels=true;RlLabels annotations;
    SurfaceMesh surface;boolean textureSurface=true;final SurfacePaint surfacePaint=new SurfacePaint();
    GeoRaster raster;Bitmap rasterBitmap;boolean rasterOn=true,fitTargetRaster=false;int rasterOpacity=75;
    final Paint rasterPaint=new Paint(Paint.FILTER_BITMAP_FLAG);final Matrix rasterMatrix=new Matrix();
    final float[] rasterSrc=new float[6],rasterDst=new float[6];
    PlanView(Context c){super(c);setContentDescription("Denah UTM 2D / model string 3D");
        pinch=new ScaleGestureDetector(c,new ScaleGestureDetector.SimpleOnScaleGestureListener(){@Override public boolean onScale(ScaleGestureDetector d){zoom=Math.max(.2f,Math.min(50f,zoom*d.getScaleFactor()));invalidate();return true;}});
    }
    void setPalette(MiningUi ui){palette=ui;invalidate();}
    void setMeasurements(List<DigitizedShape> saved,List<DigitizedShape.Point> current,boolean drawing,boolean polygon){measurements=saved;draft=current;digitizing=drawing;draftPolygon=polygon;invalidate();}
    boolean onlyMeasurements(){return design==null&&routes==null&&raster==null&&surface==null&&!measurements.isEmpty();}
    double[] measurementBounds(){double a=Double.POSITIVE_INFINITY,b=a,c=Double.NEGATIVE_INFINITY,d=c;for(DigitizedShape m:measurements){a=Math.min(a,m.minE);b=Math.min(b,m.minN);c=Math.max(c,m.maxE);d=Math.max(d,m.maxN);}return new double[]{a,b,c,d};}
    void focusMeasurement(DigitizedShape m){orbit=false;panMode=false;select(null);centerE=(m.minE+m.maxE)*.5;centerN=(m.minN+m.maxN)*.5;panX=panY=0;
        double wanted=Math.min(Math.max(1,getWidth()-dp(72))/Math.max(5,m.maxE-m.minE),Math.max(1,getHeight()-dp(100))/Math.max(5,m.maxN-m.minN));
        zoom=(float)Math.max(.2,Math.min(50,wanted/baseScale(false)));invalidate();}
    DigitizedShape.Point mapPoint(float x,float y){double scale=baseScale(false)*zoom;if(orbit||!Double.isFinite(scale)||scale<=0)throw new IllegalArgumentException("Peta 2D belum tersedia");return new DigitizedShape.Point(centerE+(x-getWidth()/2d-panX)/scale,centerN-(y-getHeight()/2d-panY)/scale);}

    void zoomBy(float factor){zoom=Math.max(.2f,Math.min(50f,zoom*factor));invalidate();}
    void select(Selection s){selected=s;invalidate();if(onSelection!=null)onSelection.accept(s);}
    void setData(Design d,Design r,Set<String> v,Geometry.Window f){
        design=d;routes=r;visible=v;window=f;geometry=Geometry.build(d,window);routeGeometry=Geometry.build(r,Geometry.Window.ALL);select(null);fit();
    }
    void setRaster(GeoRaster next,boolean show,int opacity){
        boolean changed=raster!=next;raster=next;rasterOn=show;rasterOpacity=opacity;
        if(changed){rasterBitmap=next==null?null:Bitmap.createBitmap(next.pixels,next.width,next.height,Bitmap.Config.ARGB_8888);
            if(design==null&&routes==null||fitTargetRaster)fit();}
        invalidate();
    }
    void fitRaster(){if(raster==null)return;orbit=false;select(null);fitTargetRaster=true;centerE=(raster.minE+raster.maxE)/2;centerN=(raster.minN+raster.maxN)/2;centerZ=0;zoom=1;panX=panY=0;invalidate();}
    boolean rasterVisible(){return rasterBitmap!=null&&rasterOn&&!orbit&&rasterOpacity>0;}
    void setSurface(SurfaceMesh mesh,boolean texture){
        boolean changed=surface!=mesh;surface=mesh;textureSurface=texture;
        if(android.os.Build.VERSION.SDK_INT<29)setLayerType(mesh==null?View.LAYER_TYPE_NONE:View.LAYER_TYPE_SOFTWARE,null);
        if(changed&&orbit)fit();else invalidate();
    }
    void setStyles(Map<String,Integer> selected,boolean showLabels){colors=new HashMap<>(selected);labels=showLabels;invalidate();}
    void setWindow(Geometry.Window f){window=f;geometry=Geometry.build(design,f);select(null);invalidate();}
    void setOrbit(boolean on){orbit=on;panMode=false;select(null);fit();}
    // Preserve the focal XY point and approximate metres/pixel when changing projection.
    void switchOrbit(boolean on){
        if(orbit==on)return;
        double scale=baseScale(orbit)*zoom;
        if(Double.isFinite(scale)&&scale>0){
            double a=Math.toRadians(orbit?yaw:0),t=Math.toRadians(orbit?pitch:90);
            double x=-panX/scale,y=panY/(scale*Math.max(.15,Math.sin(t)));
            centerE+=x*Math.cos(a)+y*Math.sin(a);centerN+=-x*Math.sin(a)+y*Math.cos(a);
        }
        panX=panY=0;orbit=on;panMode=false;
        if(on){fitTargetRaster=false;if(surface!=null)centerZ=(surface.minZ+surface.maxZ)/2;else if(design!=null)centerZ=(design.minZ+design.maxZ)/2;}
        double next=baseScale(on);if(Double.isFinite(next)&&next>0&&Double.isFinite(scale))zoom=(float)Math.max(.2,Math.min(50,scale/next));
        select(null);invalidate();
    }
    double baseScale(boolean isOrbit){
        Design d=design!=null?design:routes;
        if(d==null&&raster==null&&surface==null){if(measurements.isEmpty())return 1;double[] b=measurementBounds();return Math.min(Math.max(1,getWidth()-dp(54))/Math.max(20,b[2]-b[0]),Math.max(1,getHeight()-dp(64))/Math.max(20,b[3]-b[1]));}
        boolean meshFit=surface!=null&&(isOrbit||d==null&&raster==null),rasterFit=!meshFit&&raster!=null&&(fitTargetRaster||d==null);
        double spanE=Math.max(20,meshFit?surface.maxE-surface.minE:rasterFit?raster.maxE-raster.minE:d.maxE-d.minE);
        double spanN=Math.max(20,meshFit?surface.maxN-surface.minN:rasterFit?raster.maxN-raster.minN:d.maxN-d.minN);
        double spanZ=meshFit?surface.maxZ-surface.minZ:rasterFit?0:d.maxZ-d.minZ;
        double side=Math.max(20,Math.sqrt(spanE*spanE+spanN*spanN+spanZ*spanZ));
        return isOrbit?Math.min(Math.max(1,getWidth()-dp(54)),Math.max(1,getHeight()-dp(80)))/side:
            Math.min(Math.max(1,getWidth()-dp(54))/spanE,Math.max(1,getHeight()-dp(64))/spanN);
    }
    void fit(){
        fitTargetRaster=false;Design d=design!=null?design:routes;if(orbit&&surface!=null){centerE=(surface.minE+surface.maxE)/2;centerN=(surface.minN+surface.maxN)/2;centerZ=(surface.minZ+surface.maxZ)/2;}else if(d!=null){centerE=(d.minE+d.maxE)/2;centerN=(d.minN+d.maxN)/2;centerZ=(d.minZ+d.maxZ)/2;}
        else if(raster!=null){fitRaster();return;}
        else if(surface!=null){centerE=(surface.minE+surface.maxE)/2;centerN=(surface.minN+surface.maxN)/2;centerZ=(surface.minZ+surface.maxZ)/2;}else if(!measurements.isEmpty()){double[] b=measurementBounds();centerE=(b[0]+b[2])/2;centerN=(b[1]+b[3])/2;centerZ=0;}
        zoom=1;panX=panY=0;invalidate();
    }
    float dp(float x){return x*getResources().getDisplayMetrics().density;}
    static int color(String layer){return LayerStyle.color(layer,Collections.emptyMap());}
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);c.drawColor(palette.canvas);float w=getWidth(),h=getHeight();
        p.setColor(palette.grid);p.setStrokeWidth(1);
        if(!orbit){
            for(float x=w/2%dp(32);x<w;x+=dp(32))c.drawLine(x,0,x,h,p);
            for(float y=h/2%dp(32);y<h;y+=dp(32))c.drawLine(0,y,w,y,p);
        }
        Design d=design!=null?design:routes;
        if(d==null&&raster==null&&surface==null&&measurements.isEmpty()){p.setColor(palette.secondary);p.setTextSize(dp(15));p.setTextAlign(Paint.Align.CENTER);c.drawText("Impor DXF / STR untuk mulai",w/2,h/2,p);return;}
        double scale=baseScale(orbit)*zoom;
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
        if(!orbit){for(DigitizedShape m:measurements)if(m.visible)drawMeasure(c,m.points,m.polygon,false,m.name,scale,cx,cy);if(digitizing)drawMeasure(c,draft,draftPolygon,true,"",scale,cx,cy);}
        if(annotations!=null)RlLabelPaint.draw(c,p,annotations.list,dp(1),palette.light&&!rasterVisible());
        if(!orbit&&selected!=null&&visible.contains(selected.layer)){float x=screenX(selected.e,selected.n,scale,cx,1,0),sy=screenY(selected.e,selected.n,selected.z,scale,cy,1,0,0,1);p.setColor(palette.light&&!rasterVisible()?palette.accent:WHITE);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));c.drawCircle(x,sy,dp(7),p);p.setStyle(Paint.Style.FILL);c.drawCircle(x,sy,dp(2),p);}
        if(!orbit)drawUser(c,scale,cx,cy);
        c.restore();
        p.setColor(rasterVisible()?WHITE:palette.text);p.setTypeface(Typeface.create("sans-serif-condensed",Typeface.NORMAL));p.setTextSize(dp(10));p.setTextAlign(Paint.Align.LEFT);
        if(orbit){
            c.drawText("3D • SKALA Z 1:1",dp(12),dp(20),p);
            p.setColor(palette.secondary);c.drawText(String.format(Locale.US,"Az %.0f°  /  Elev %.0f°",yaw,pitch),dp(12),dp(36),p);
            // Axis triad indicates grid orientation, not a magnetic compass.
            float ax=dp(36),ay=h-dp(38),len=dp(22);
            axis(c,"E",ax,ay,len*co,len*si*st,0xffffce74);
            axis(c,"N",ax,ay,-len*si,len*co*st,0xff52ffc0);
            axis(c,"Z",ax,ay,0,len*ct,0xff6cbdfd);
        }else{
            // A restrained map HUD: grid north and a metric scale, not phone heading.
            if(rasterVisible())p.setShadowLayer(dp(2),0,dp(1),0xb5000000);
            float nx=w-dp(27),ny=h-dp(45);p.setTextAlign(Paint.Align.CENTER);c.drawText("N",nx,ny-dp(10),p);
            Path arrow=new Path();arrow.moveTo(nx,ny);arrow.lineTo(nx-dp(6),ny+dp(17));arrow.lineTo(nx,ny+dp(13));arrow.lineTo(nx+dp(6),ny+dp(17));arrow.close();c.drawPath(arrow,p);
            p.setTextAlign(Paint.Align.LEFT);p.setStrokeWidth(dp(1.5f));
            double raw=dp(92)/scale,power=Math.pow(10,Math.floor(Math.log10(raw))),metres=(raw/power>=5?5:raw/power>=2?2:1)*power;float length=(float)(metres*scale),x=dp(14),ybar=h-dp(19);
            c.drawLine(x,ybar,x+length,ybar,p);c.drawLine(x,ybar-dp(5),x,ybar,p);c.drawLine(x+length,ybar-dp(5),x+length,ybar,p);
            c.drawText(String.format(Locale.US,metres>=1?"%.0f m":"%.2f m",metres),x,ybar-dp(8),p);p.clearShadowLayer();
        }
        p.setColor(rasterVisible()?WHITE:palette.text);p.setTextAlign(Paint.Align.RIGHT);
        if(rasterVisible())p.setShadowLayer(dp(2),0,dp(1),0xb5000000);
        c.drawText(orbit?(surface==null?"MODEL STRING 3D":surface.dem?"DEM SAMPEL":"TIN PERKIRAAN"):rasterVisible()?"RASTER · GRID N":"PETA UTM · GRID N",w-dp(12),dp(20),p);p.clearShadowLayer();
        if(geometry.visibleCount(visible)==0&&design!=null){p.setColor(palette.warning);p.setTextAlign(Paint.Align.CENTER);c.drawText("Tidak ada segmen desain dalam filter",w/2,h/2,p);}
    }
    void drawMeasure(Canvas c,List<DigitizedShape.Point> pts,boolean polygon,boolean active,String name,double s,float cx,float cy){
        if(pts.isEmpty())return;int col=polygon?0xff659c40:0xffda744c;int ink=polygon?(palette.light?0xff315c16:0xffc4ef9e):(palette.light?0xff9c3c1b:0xffffb28a);
        Paint q=measurePaint;Path path=measurePath;path.reset();float mx=0,my=0;
        for(int i=0;i<pts.size();i++){DigitizedShape.Point pt=pts.get(i);float x=screenX(pt.e,pt.n,s,cx,1,0),y=screenY(pt.e,pt.n,0,s,cy,1,0,0,1);if(i==0)path.moveTo(x,y);else path.lineTo(x,y);mx+=x;my+=y;}
        if(polygon&&pts.size()>=3){path.close();q.setStyle(Paint.Style.FILL);q.setColor((col&0xffffff)|0x35000000);c.drawPath(path,q);}
        q.setStyle(Paint.Style.STROKE);q.setStrokeJoin(Paint.Join.ROUND);q.setStrokeCap(Paint.Cap.ROUND);q.setColor(palette.light?0xaa362b19:0xaa080d08);q.setStrokeWidth(dp(active?4.6f:4));c.drawPath(path,q);
        q.setColor(col);q.setStrokeWidth(dp(active?2.9f:2.4f));c.drawPath(path,q);q.setStyle(Paint.Style.FILL);
        if(active){for(int i=0;i<pts.size();i++){DigitizedShape.Point pt=pts.get(i);float x=screenX(pt.e,pt.n,s,cx,1,0),y=screenY(pt.e,pt.n,0,s,cy,1,0,0,1);q.setColor(0xfffff9df);c.drawCircle(x,y,dp(5.5f),q);q.setColor(col);c.drawCircle(x,y,dp(3.6f),q);q.setTypeface(Typeface.create("monospace",Typeface.NORMAL));q.setTextSize(dp(10));q.setColor(rasterVisible()?WHITE:ink);c.drawText(String.valueOf(i+1),x+dp(7),y-dp(6),q);}}
        else if(pts.size()>1){q.setColor(rasterVisible()?WHITE:ink);q.setTypeface(Typeface.create("sans-serif-condensed-medium",Typeface.NORMAL));q.setTextSize(dp(11));q.setTextAlign(Paint.Align.CENTER);if(rasterVisible())q.setShadowLayer(dp(2),0,dp(1),0xc0151a10);c.drawText(name.length()>28?name.substring(0,27)+"…":name,mx/pts.size(),my/pts.size()-dp(9),q);q.clearShadowLayer();q.setTextAlign(Paint.Align.LEFT);}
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
        p.setColor(palette.grid);p.setStrokeWidth(dp(.75f));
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
    int query(Geometry.Batch b,double e0,double n0,double e1,double n1){
        if(spatialOffsets.length<b.size())spatialOffsets=new int[b.size()];
        return b.spatial().query(e0,n0,e1,n1,spatialOffsets);
    }
    void draw(Canvas c,Geometry g,double s,float cx,float cy,double co,double si,double ct,double st,boolean route){
        for(Geometry.Batch batch:g.batches){
            if(!route&&!visible.contains(batch.layer))continue;
            int color=route?0xffffce74:LayerStyle.color(batch.layer,colors);p.setColor(color);p.setStrokeWidth(dp(route?2.2f:1.25f));
            double[] a=batch.xyz;
            int count=batch.size();
            if(!orbit){
                double pad=dp(3),e0=centerE+(-cx-pad)/s,e1=centerE+(getWidth()-cx+pad)/s;
                double n0=centerN+(cy-getHeight()-pad)/s,n1=centerN+(cy+pad)/s;
                count=query(batch,e0,n0,e1,n1);
            }
            int size=count*4;if(size==0)continue;if(pixels.length<size)pixels=new float[size];
            int j=0;
            for(int k=0;k<count;k++){
                int i=orbit?k*6:spatialOffsets[k];
                pixels[j++]=screenX(a[i],a[i+1],s,cx,co,si);pixels[j++]=screenY(a[i],a[i+1],a[i+2],s,cy,co,si,ct,st);
                pixels[j++]=screenX(a[i+3],a[i+4],s,cx,co,si);pixels[j++]=screenY(a[i+3],a[i+4],a[i+5],s,cy,co,si,ct,st);
            }
            if(rasterVisible()||palette.light){p.setColor(0x99202832);p.setStrokeWidth(dp(route?4f:3f));c.drawLines(pixels,0,size,p);p.setColor(color);p.setStrokeWidth(dp(route?2.2f:1.25f));}
            c.drawLines(pixels,0,size,p);
            if(!route&&annotations!=null&&!annotations.full())for(int k=0;k<count&&!annotations.full();k++){
                int i=orbit?k*6:spatialOffsets[k];j=k*4;
                if(!RlLabels.horizontal(a[i+2],a[i+5]))continue;
                float x=(pixels[j]+pixels[j+2])/2,y=(pixels[j+1]+pixels[j+3])/2;
                annotations.add(x,y,(a[i+2]+a[i+5])/2,color,Math.hypot(pixels[j]-pixels[j+2],pixels[j+1]-pixels[j+3]));
            }
        }
    }
    void inspect(float x,float y){
        if(orbit||design==null){select(null);return;}
        double s=baseScale(false)*zoom;float cx=getWidth()/2f+panX,cy=getHeight()/2f+panY;
        double best=dp(14)*dp(14);Selection hit=null;
        if(!Double.isFinite(s)||s<=0){select(null);return;}
        double e=centerE+(x-cx)/s,n=centerN-(y-cy)/s,rad=dp(14)/s;
        for(Geometry.Batch b:geometry.batches){
            if(!visible.contains(b.layer))continue;double[] a=b.xyz;
            int count=query(b,e-rad,n-rad,e+rad,n+rad);
            for(int k=0;k<count;k++){int i=spatialOffsets[k];
                double ax=screenX(a[i],a[i+1],s,cx,1,0),ay=screenY(a[i],a[i+1],0,s,cy,1,0,0,1);
                double bx=screenX(a[i+3],a[i+4],s,cx,1,0),by=screenY(a[i+3],a[i+4],0,s,cy,1,0,0,1);
                double dx=bx-ax,dy=by-ay,den=dx*dx+dy*dy;if(den<1e-10)continue;
                double t=Math.max(0,Math.min(1,((x-ax)*dx+(y-ay)*dy)/den));
                double q=Math.pow(x-ax-t*dx,2)+Math.pow(y-ay-t*dy,2);
                if(q<best){best=q;hit=new Selection(b.layer,a[i]+t*(a[i+3]-a[i]),a[i+1]+t*(a[i+4]-a[i+1]),a[i+2]+t*(a[i+5]-a[i+2]),Math.hypot(a[i+3]-a[i],a[i+4]-a[i+1]));}
            }
        }
        select(hit);
    }
    @Override public boolean onTouchEvent(android.view.MotionEvent e){
        pinch.onTouchEvent(e);
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:downX=lastX=e.getX();downY=lastY=e.getY();moved=false;panning=true;return true;
            case MotionEvent.ACTION_POINTER_DOWN:moved=true;panning=false;return true;
            case MotionEvent.ACTION_MOVE:if(panning&&e.getPointerCount()==1){
                float dx=e.getX()-lastX,dy=e.getY()-lastY;if(Math.hypot(e.getX()-downX,e.getY()-downY)>dp(6))moved=true;
                if(digitizing&&!moved)return true;
                if(orbit&&!panMode){yaw=((yaw+dx*.4)%360+360)%360;pitch=Math.max(10,Math.min(89,pitch+dy*.25));}
                else{panX+=dx;panY+=dy;}
                lastX=e.getX();lastY=e.getY();invalidate();}return true;
            case MotionEvent.ACTION_UP:if(!moved&&panning){if(digitizing&&!orbit){if(onDigitize!=null)try{onDigitize.accept(mapPoint(e.getX(),e.getY()));}catch(IllegalArgumentException ex){android.widget.Toast.makeText(getContext(),ex.getMessage(),android.widget.Toast.LENGTH_SHORT).show();}}else inspect(e.getX(),e.getY());performClick();}panning=false;return true;
            case MotionEvent.ACTION_CANCEL:panning=false;return true;
            default:return true;
        }
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
