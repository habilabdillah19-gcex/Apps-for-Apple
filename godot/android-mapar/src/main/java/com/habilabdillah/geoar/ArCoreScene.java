package com.habilabdillah.geoar;

import android.app.Activity;
import android.location.Location;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.os.SystemClock;
import com.google.ar.core.*;
import java.nio.*;
import java.util.*;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** ARCore owns the camera; route chevrons live in a tracked horizontal plane anchor.
 * Geographic alignment is approximate, even when local visual tracking is good. */
final class ArCoreScene extends GLSurfaceView implements GLSurfaceView.Renderer {
    static final class Marker {
        final String name;final float x,y;final boolean landmark;final boolean poi;final double metres;
        Marker(String name,float x,float y,boolean landmark){this(name,x,y,landmark,false,0);}
        Marker(String name,float x,float y,boolean landmark,boolean poi,double metres){this.name=name;this.x=x;this.y=y;this.landmark=landmark;this.poi=poi;this.metres=metres;}
    }
    private static final Marker[] EMPTY=new Marker[0];
    private static final class Input {
        final Network.Route route;final Location fix;
        final double progress,away,heading;final boolean unsafe,reliable,arrived;final Network.Place landmark;final List<SpatialHud.Poi> pois;
        Input(Network.Route r,Location f,double p,double a,double h,boolean u,boolean reliable,Network.Place landmark,boolean arrived,List<SpatialHud.Poi> pois){
            route=r;fix=f==null?null:new Location(f);progress=p;away=a;heading=h;unsafe=u;this.reliable=reliable;this.landmark=landmark;this.arrived=arrived;this.pois=pois;
        }
        boolean valid(){
            return route!=null&&route.lengths.length>1&&DeviceCapabilities.realFix(fix,15,15_000_000_000L)&&fix.hasAccuracy()&&fix.getAccuracy()>=0&&fix.getAccuracy()<=15
                &&SystemClock.elapsedRealtimeNanos()-fix.getElapsedRealtimeNanos()>=0&&SystemClock.elapsedRealtimeNanos()-fix.getElapsedRealtimeNanos()<15_000_000_000L
                &&Double.isFinite(heading)&&Double.isFinite(progress)&&Double.isFinite(away)&&reliable&&!unsafe
                &&away<=Math.max(15,fix.getAccuracy()*1.3);
        }
    }
    private final Activity host;
    private final Session session;
    private final DepthOcclusion depth;
    private final boolean geospatialEnabled,motion;
    private boolean geoAligned=false;
    private double geoAccuracy=Double.NaN;
    private final Runnable failure;
    private volatile boolean started=false,closed=false,failed=false,locked=false;
    private volatile String status="Menyiapkan ARCore…";
    private volatile Marker[] markers=EMPTY;
    private volatile double edgeAngle=Double.NaN;
    private volatile boolean tracking=false;
    private volatile boolean groundVisible=false;
    private volatile long groundFrameAt=0,cameraFrameAt=0;
    private volatile SceneContrast contrast;
    private long lastContrast;
    private final float[] viewSamples=SceneContrast.viewPoints(),imageSamples=new float[SceneContrast.COUNT*2];
    SceneContrast contrast(){return contrast;}
    private void sampleContrast(Frame frame){
        long now=SystemClock.uptimeMillis();
        if(frame.getTimestamp()==0||now-lastContrast<250)return;
        lastContrast=now;
        // Acquire only the CPU luma plane and release it immediately. Failure must not interrupt AR.
        try(android.media.Image image=frame.acquireCameraImage()){
            frame.transformCoordinates2d(Coordinates2d.VIEW_NORMALIZED,viewSamples,Coordinates2d.IMAGE_PIXELS,imageSamples);
            android.media.Image.Plane plane=image.getPlanes()[0];
            ByteBuffer bytes=plane.getBuffer();int base=bytes.position(),limit=bytes.limit();
            float[] values=new float[SceneContrast.COUNT];
            for(int i=0;i<values.length;i++){
                int x=Math.max(0,Math.min(image.getWidth()-1,(int)imageSamples[2*i]));
                int y=Math.max(0,Math.min(image.getHeight()-1,(int)imageSamples[2*i+1]));
                int offset=base+y*plane.getRowStride()+x*plane.getPixelStride();
                values[i]=offset>=base&&offset<limit?SceneContrast.cameraY(bytes.get(offset)&255):.35f;
            }
            contrast=new SceneContrast(values,contrast,now);
        }catch(Exception|LinkageError unavailable){/* retain the last sample until it expires */}
    }
    private Network.Route arrivalRoute;
    private long arrivalStarted=-1;
    private volatile Input input;
    private int width,height,texture,bgProgram,meshProgram,displayRotation=-1;
    private boolean textureBound=false;
    private Anchor anchor;
    private Plane plane;
    private Network.Route alignedRoute;
    private RouteGeometry.Point reference;
    private ArCoreAlignment alignment;
    private double anchorProgress;
    private long lastAnchorAttempt=0,lastSlopeAttempt=0;
    private final Map<Long,Anchor> surfaceAnchors=new HashMap<>();
    private final float[] surfaceModel=new float[16],surfaceMvp=new float[16];
    private final FloatBuffer quad=buffer(-1,-1,1,-1,-1,1,1,1),uv=buffer(0,0,0,0,0,0,0,0);
    private final FloatBuffer vertices=buffer(new float[Math.max(CHEVRON.triangles.length*3,(RING+1)*6)]);
    private final float[] view=new float[16],projection=new float[16],vp=new float[16],model=new float[16],mvp=new float[16];
    private static final int RING=40;
    private static final RoundedChevron CHEVRON=new RoundedChevron(.43,-.23,.5,.13,8);
    private static final double[][] SHAPE=CHEVRON.outline;
    private static final int[] TRIANGLES=CHEVRON.triangles;
    /** Camera and accepted arrow places of one frame, in east/up/south metres around a map point, for Scene3D. */
    static final class Shot {
        final RouteGeometry.Point reference;final float[] camera;final double[] projection;final double[] at,height;final long time;
        Shot(RouteGeometry.Point reference,float[] camera,double[] projection,double[] at,double[] height,long time){this.reference=reference;this.camera=camera;this.projection=projection;this.at=at;this.height=height;this.time=time;}
        double height(double where){
            int best=-1;for(int i=0;i<at.length;i++)if(best<0||Math.abs(at[i]-where)<Math.abs(at[best]-where))best=i;
            return best<0||Math.abs(at[best]-where)>ArExperience.WORLD_INTERVAL/2?Double.NaN:height[best];
        }
    }
    private volatile Shot shot;
    private volatile boolean external=false;
    private final List<double[]> accepted=new ArrayList<>();
    /** When Scene3D draws the arrows, this renderer only decides where they may stand. */
    void setExternal(boolean value){external=value;}
    Shot shot(){Shot s=shot;return s!=null&&SystemClock.uptimeMillis()-s.time<500?s:null;}
    ArCoreScene(Activity host,Session session,Runnable failure,boolean motion){
        super(host);this.host=host;this.session=session;this.failure=failure;this.motion=motion;
        Config config=session.getConfig();depth=new DepthOcclusion(config.getDepthMode()==Config.DepthMode.AUTOMATIC);
        geospatialEnabled=config.getGeospatialMode()==Config.GeospatialMode.ENABLED;
        setContentDescription("Kamera ARCore dan bidang tanah");
        setEGLContextClientVersion(2);
        setEGLConfigChooser(8,8,8,8,16,0);
        setRenderer(this);setRenderMode(RENDERMODE_CONTINUOUSLY);
    }
    void feed(Network.Route r,Location f,double p,double a,double h,boolean u,boolean reliable,Network.Place landmark,boolean arrived,List<SpatialHud.Poi> pois){
        input=new Input(r,f,p,a,h,u,reliable,landmark,arrived,pois);
    }
    String status(){return status;}
    boolean locked(){return tracking;}
    boolean cameraReady(){return started&&!failed&&!closed&&cameraFrameAt>0&&SystemClock.uptimeMillis()-cameraFrameAt<1500;}
    boolean groundVisible(){return groundVisible&&SystemClock.uptimeMillis()-groundFrameAt<500;}
    double edgeAngle(){return edgeAngle;}
    Marker[] markers(){return markers;}
    boolean start(){
        if(closed)return false;
        try{session.resume();started=true;onResume();return true;}
        catch(Exception|LinkageError e){return false;}
    }
    void stop(){
        if(closed)return;started=false;onPause();closed=true;
        try{clearAnchor();}catch(RuntimeException ignored){}
        try{session.pause();}catch(RuntimeException ignored){}
        session.close();
    }
    private void fail(){
        if(failed||closed)return;failed=true;started=false;locked=false;tracking=false;groundVisible=false;edgeAngle=Double.NaN;markers=EMPTY;
        post(failure);
    }
    private void clearAnchor(){
        if(anchor!=null)anchor.detach();
        for(Anchor a:surfaceAnchors.values())a.detach();surfaceAnchors.clear();
        anchor=null;plane=null;alignment=null;reference=null;alignedRoute=null;geoAligned=false;geoAccuracy=Double.NaN;locked=false;markers=EMPTY;
    }
    private static FloatBuffer buffer(float... a){
        FloatBuffer b=ByteBuffer.allocateDirect(a.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(a).position(0);return b;
    }
    private static int shader(int type,String source){
        int s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,source);GLES20.glCompileShader(s);
        int[] success=new int[1];GLES20.glGetShaderiv(s,GLES20.GL_COMPILE_STATUS,success,0);
        if(success[0]==0)throw new IllegalStateException(GLES20.glGetShaderInfoLog(s));return s;
    }
    private static int program(String vertex,String fragment){
        int v=shader(GLES20.GL_VERTEX_SHADER,vertex),f=shader(GLES20.GL_FRAGMENT_SHADER,fragment);
        int p=GLES20.glCreateProgram();GLES20.glAttachShader(p,v);GLES20.glAttachShader(p,f);GLES20.glLinkProgram(p);
        int[] success=new int[1];GLES20.glGetProgramiv(p,GLES20.GL_LINK_STATUS,success,0);
        GLES20.glDeleteShader(v);GLES20.glDeleteShader(f);
        if(success[0]==0)throw new IllegalStateException(GLES20.glGetProgramInfoLog(p));return p;
    }
    @Override public void onSurfaceCreated(GL10 gl,EGLConfig config){
        try{
            GLES20.glClearColor(.04f,.10f,.09f,1);
            int[] textures=new int[1];GLES20.glGenTextures(1,textures,0);texture=textures[0];
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
            bgProgram=program("attribute vec2 aPosition;attribute vec2 aUv;varying vec2 vUv;void main(){vUv=aUv;gl_Position=vec4(aPosition,.99,1.);}",
                "#extension GL_OES_EGL_image_external : require\nprecision mediump float;uniform samplerExternalOES uCamera;varying vec2 vUv;void main(){gl_FragColor=texture2D(uCamera,vUv);}");
            meshProgram=program("uniform mat4 uMvp;attribute vec3 aPosition;varying float vDepth;void main(){gl_Position=uMvp*vec4(aPosition,1.);vDepth=gl_Position.w;}",
                "precision highp float;uniform vec4 uColor;"+DepthOcclusion.UNIFORMS+"void main(){"+DepthOcclusion.TEST+"gl_FragColor=uColor;}");
            depth.create();
            textureBound=false;
            displayRotation=-1;
        }catch(RuntimeException|LinkageError e){fail();}
    }
    @Override public void onSurfaceChanged(GL10 gl,int w,int h){
        width=w;height=h;displayRotation=-1;GLES20.glViewport(0,0,w,h);
    }
    private void background(Frame frame){
        if(frame.getTimestamp()==0)return;
        quad.position(0);uv.position(0);
        frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,quad,Coordinates2d.TEXTURE_NORMALIZED,uv);
        quad.position(0);uv.position(0);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);GLES20.glDepthMask(false);
        GLES20.glUseProgram(bgProgram);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(bgProgram,"uCamera"),0);
        int pos=GLES20.glGetAttribLocation(bgProgram,"aPosition"),tex=GLES20.glGetAttribLocation(bgProgram,"aUv");
        GLES20.glEnableVertexAttribArray(pos);GLES20.glEnableVertexAttribArray(tex);
        GLES20.glVertexAttribPointer(pos,2,GLES20.GL_FLOAT,false,0,quad);GLES20.glVertexAttribPointer(tex,2,GLES20.GL_FLOAT,false,0,uv);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
        GLES20.glDisableVertexAttribArray(pos);GLES20.glDisableVertexAttribArray(tex);GLES20.glDepthMask(true);
    }
    private GeospatialPose bestGeo(){
        if(!geospatialEnabled)return null;
        try{
            Earth earth=session.getEarth();
            if(earth==null||earth.getEarthState()!=Earth.EarthState.ENABLED||earth.getTrackingState()!=TrackingState.TRACKING)return null;
            GeospatialPose pose=earth.getCameraGeospatialPose();
            return GeoAlignment.usable(pose.getHorizontalAccuracy(),pose.getOrientationYawAccuracy())&&Double.isFinite(GeoAlignment.heading(pose.getEastUpSouthQuaternion()))?pose:null;
        }catch(Exception ignored){return null;}
    }
    private void acquire(Frame frame,Camera camera,Input in,GeospatialPose geo){
        if(SystemClock.uptimeMillis()-lastAnchorAttempt<400)return;
        lastAnchorAttempt=SystemClock.uptimeMillis();
        for(float y:new float[]{.70f,.80f,.88f}){
            for(HitResult hit:frame.hitTest(width*.5f,height*y)){
                if(!(hit.getTrackable() instanceof Plane))continue;
                Plane p=(Plane)hit.getTrackable();Pose hp=hit.getHitPose();
                float vertical=camera.getPose().ty()-hp.ty();
                if(p.getTrackingState()!=TrackingState.TRACKING||p.getType()!=Plane.Type.HORIZONTAL_UPWARD_FACING
                    ||!p.isPoseInPolygon(hp)||vertical<.65||vertical>2.4||hit.getDistance()>6)continue;
                Anchor candidate=hit.createAnchor();
                Pose relative=candidate.getPose().inverse().compose(camera.getPose());
                float[] forward=relative.getTransformedAxis(2,-1f);
                double heading=geo==null?in.heading:GeoAlignment.heading(geo.getEastUpSouthQuaternion());
                ArCoreAlignment basis=ArCoreAlignment.fromHeading(forward[0],forward[2],heading,relative.tx(),relative.tz());
                if(basis==null){candidate.detach();continue;}
                anchor=candidate;plane=p;alignment=basis;alignedRoute=in.route;anchorProgress=in.progress;
                reference=geo==null?new RouteGeometry.Point(in.fix.getLatitude(),in.fix.getLongitude()):new RouteGeometry.Point(geo.getLatitude(),geo.getLongitude());
                geoAligned=geo!=null;geoAccuracy=geo==null?Double.NaN:geo.getHorizontalAccuracy();
                return;
            }
        }
    }
    private void mesh(float[][] points,boolean outline,float r,float g,float b,float a,float offset){
        vertices.clear();
        if(outline){for(float[] p:points)vertices.put(p[0]).put(p[1]+offset).put(p[2]);}
        else for(int i:TRIANGLES){float[] p=points[i];vertices.put(p[0]).put(p[1]+offset).put(p[2]);}
        vertices.flip();int pos=GLES20.glGetAttribLocation(meshProgram,"aPosition");
        GLES20.glUniform4f(GLES20.glGetUniformLocation(meshProgram,"uColor"),r,g,b,a);
        GLES20.glEnableVertexAttribArray(pos);GLES20.glVertexAttribPointer(pos,3,GLES20.GL_FLOAT,false,0,vertices);
        if(outline)GLES20.glLineWidth(1.5f);
        GLES20.glDrawArrays(outline?GLES20.GL_LINE_LOOP:GLES20.GL_TRIANGLES,0,outline?points.length:TRIANGLES.length);
        GLES20.glDisableVertexAttribArray(pos);
    }
    private boolean inViewport(float[] matrix,float[] point){
        float[] clip=new float[4];Matrix.multiplyMV(clip,0,matrix,0,new float[]{point[0],point[1],point[2],1},0);
        return clip[3]>0&&Math.abs(clip[0])<=clip[3]&&Math.abs(clip[1])<=clip[3]&&Math.abs(clip[2])<=clip[3];
    }
    private boolean arrow(Frame frame,Camera camera,Input in,double at,Pose anchorPose,float opacity,float pulse,boolean hasDepth){
        RouteGeometry.Point point=ArMath.at(in.route.points,in.route.lengths,at);
        double e=ArMath.east(reference,point),n=ArMath.north(reference,point);
        double[] tangent=ArMath.tangent(in.route.points,in.route.lengths,at);
        float[][] points=new float[SHAPE.length][];boolean inside=true;
        for(int i=0;i<points.length;i++){
            double side=SHAPE[i][0],forward=SHAPE[i][1];
            points[i]=alignment.point(e+tangent[0]*forward+tangent[1]*side,n+tangent[1]*forward-tangent[0]*side,.025f);
        }
        // Do not draw outside the detected ground polygon or far from the anchor.
        for(int i:CHEVRON.bounds){
            if(!ArCoreAlignment.withinAnchor(points[i]))return false;
            if(!plane.isPoseInPolygon(anchorPose.compose(Pose.makeTranslation(points[i][0],0,points[i][2]))))inside=false;
        }
        if(!inside)return hasDepth&&surfaceArrow(frame,camera,at,anchorPose,e,n,tangent,opacity,pulse);
        float[] middle=alignment.point(e,n,.025f);
        if(!inViewport(mvp,middle))return false;
        if(external){accept(at,0,mvp,middle);return true;}
        paintArrow(points,opacity,pulse);return true;
    }
    private void accept(double at,double height,float[] matrix,float[] point){
        float[] clip=new float[4];Matrix.multiplyMV(clip,0,matrix,0,new float[]{point[0],point[1],point[2],1},0);
        // A person or car in front of the arrow hides it.
        if(clip[3]>0&&depth.hides(clip[0]/clip[3],clip[1]/clip[3],clip[3]))return;
        accepted.add(new double[]{at,height});
    }
    private void publish(Camera camera,Pose anchorPose){
        float[] pose=new float[16];anchorPose.inverse().compose(camera.getDisplayOrientedPose()).toMatrix(pose,0);
        double[] p=new double[16];for(int i=0;i<16;i++)p[i]=projection[i];
        double[] at=new double[accepted.size()],height=new double[at.length];for(int i=0;i<at.length;i++){at[i]=accepted.get(i)[0];height[i]=accepted.get(i)[1];}
        shot=new Shot(reference,alignment.enu(pose),p,at,height,SystemClock.uptimeMillis());
    }
    private void paintArrow(float[][] points,float opacity,float pulse){
        mesh(points,false,.08f,.49f,.40f,opacity*.72f,0);
        mesh(points,false,.32f,.78f+.22f*pulse,.75f,opacity,.025f);
        mesh(points,true,.70f,1f,.86f,opacity*.82f,.027f);
    }
    /** Extend only to independently observed nearby upward surfaces, not an infinite flat plane. */
    private boolean surfaceArrow(Frame frame,Camera camera,double at,Pose base,double e,double n,double[] tangent,float opacity,float pulse){
        long key=Math.round(at*100);
        Anchor extra=surfaceAnchors.get(key);
        if(extra!=null&&extra.getTrackingState()==TrackingState.STOPPED){extra.detach();surfaceAnchors.remove(key);extra=null;}
        float[] center=alignment.point(e,n,0);
        float[] expected=base.transformPoint(center);
        if(extra==null){
            if(surfaceAnchors.size()>=4||SystemClock.uptimeMillis()-lastSlopeAttempt<200)return false;
            float[] clip=new float[4];Matrix.multiplyMV(clip,0,mvp,0,new float[]{center[0],0,center[2],1},0);
            if(clip[3]<1)return false;
            float sx=(clip[0]/clip[3]+1)*width/2,sy=(1-clip[1]/clip[3])*height/2;
            if(sx<10||sx>width-10||sy<height*.40||sy>height-10)return false;
            lastSlopeAttempt=SystemClock.uptimeMillis();
            for(HitResult hit:frame.hitTest(sx,sy)){
                Trackable t=hit.getTrackable();Pose hp=hit.getHitPose();
                boolean surface=t instanceof Plane&&((Plane)t).getType()==Plane.Type.HORIZONTAL_UPWARD_FACING&&((Plane)t).isPoseInPolygon(hp)
                    ||t instanceof Point&&((Point)t).getOrientationMode()==Point.OrientationMode.ESTIMATED_SURFACE_NORMAL;
                if(!surface||t.getTrackingState()!=TrackingState.TRACKING)continue;
                float[] up=hp.getTransformedAxis(1,1);
                float heightDiff=camera.getPose().ty()-hp.ty();
                if(up[1]<.85f||heightDiff<.45f||heightDiff>2.4f||Math.hypot(hp.tx()-expected[0],hp.tz()-expected[2])>.45||Math.abs(hp.ty()-expected[1])>.75)continue;
                extra=hit.createAnchor();surfaceAnchors.put(key,extra);break;
            }
        }
        if(extra==null||extra.getTrackingState()!=TrackingState.TRACKING)return false;
        Pose p=extra.getPose();
        if(Math.hypot(p.tx()-expected[0],p.tz()-expected[2])>.65||Math.abs(p.ty()-expected[1])>1)return false;
        float[] world=base.rotateVector(new float[]{(float)(alignment.ex*tangent[0]+alignment.nx*tangent[1]),0,(float)(alignment.ez*tangent[0]+alignment.nz*tangent[1])});
        float[] local=p.inverse().rotateVector(world);double len=Math.hypot(local[0],local[2]);if(len<.3)return false;
        float fx=(float)(local[0]/len),fz=(float)(local[2]/len);
        float[][] mesh=new float[SHAPE.length][];
        for(int i=0;i<mesh.length;i++)mesh[i]=new float[]{(float)(SHAPE[i][1]*fx-SHAPE[i][0]*fz),.035f,(float)(SHAPE[i][1]*fz+SHAPE[i][0]*fx)};
        p.toMatrix(surfaceModel,0);Matrix.multiplyMM(surfaceMvp,0,vp,0,surfaceModel,0);
        if(!inViewport(surfaceMvp,new float[]{0,.035f,0}))return false;
        if(external){accept(at,base.inverse().transformPoint(p.getTranslation())[1],surfaceMvp,new float[]{0,.035f,0});return true;}
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(meshProgram,"uMvp"),1,false,surfaceMvp,0);
        paintArrow(mesh,opacity,pulse);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(meshProgram,"uMvp"),1,false,mvp,0);
        return true;
    }
    private void cardinals(Pose relative,Input in){
        ArrayList<Marker> list=new ArrayList<>();
        String[] names={"N","NE","E","SE","S","SW","W","NW"};
        for(int i=0;i<8;i++){
            double a=i*Math.PI/4;
            float x=(float)(relative.tx()+20*(alignment.ex*Math.sin(a)+alignment.nx*Math.cos(a)));
            float z=(float)(relative.tz()+20*(alignment.ez*Math.sin(a)+alignment.nz*Math.cos(a)));
            float[] clip=new float[4];Matrix.multiplyMV(clip,0,mvp,0,new float[]{x,relative.ty()+2.5f,z,1},0);
            if(clip[3]<1)continue;
            float sx=clip[0]/clip[3],sy=clip[1]/clip[3];
            if(Math.abs(sx)<.92f&&Math.abs(sy)<.92f)list.add(new Marker(names[i],(sx+1)/2,(1-sy)/2,false));
        }
        double total=in.route.lengths[in.route.lengths.length-1];
        RouteGeometry.Point user=new RouteGeometry.Point(in.fix.getLatitude(),in.fix.getLongitude());
        if(!in.arrived&&in.landmark!=null&&LandmarkMath.near(user,in.landmark.point,total-in.progress,in.fix.getAccuracy())){
            // The road endpoint may be snapped to a different sidewalk/entrance.
            RouteGeometry.Point poi=in.landmark.point;
            float[] p=alignment.point(ArMath.east(reference,poi),ArMath.north(reference,poi),LandmarkMath.anchorHeight(in.landmark.heightMeters));
            float[] clip=new float[4];Matrix.multiplyMV(clip,0,mvp,0,new float[]{p[0],p[1],p[2],1},0);
            if(clip[3]>.01&&LandmarkMath.inFrame(clip[0]/clip[3],clip[1]/clip[3],clip[3]))
                list.add(new Marker(ArExperience.shortName(in.landmark.name),(clip[0]/clip[3]+1)/2,(1-clip[1]/clip[3])/2,true));
        }
        if(!in.arrived){
            int count=0;
            for(SpatialHud.Poi poi:in.pois){
                if(!SpatialHud.eligible(user,poi.point,in.fix.getAccuracy()))continue;
                float[] p=alignment.point(ArMath.east(reference,poi.point),ArMath.north(reference,poi.point),0);
                float[] clip=new float[4];Matrix.multiplyMV(clip,0,mvp,0,new float[]{p[0],p[1],p[2],1},0);
                if(clip[3]>1&&LandmarkMath.inFrame(clip[0]/clip[3],clip[1]/clip[3],clip[3])){
                    list.add(new Marker(poi.name,(clip[0]/clip[3]+1)/2,(1-clip[1]/clip[3])/2,false,true,RouteGeometry.distance(user,poi.point)));
                    if(++count>=SpatialHud.MAX_VISIBLE)break;
                }
            }
        }
        markers=list.toArray(new Marker[0]);
    }
    /** Ground-only arrival ring. All sampled points must still lie in the observed plane. */
    private void arrivalRing(Input in,Pose anchorPose,long now){
        if(!in.arrived){arrivalStarted=-1;arrivalRoute=null;return;}
        if(arrivalRoute!=in.route||arrivalStarted<0){arrivalRoute=in.route;arrivalStarted=now;}
        double elapsed=now-arrivalStarted;
        if(elapsed>2500)return;
        RouteGeometry.Point dest=in.route.points.get(in.route.points.size()-1);
        float[] centre=alignment.point(ArMath.east(reference,dest),ArMath.north(reference,dest),.035f);
        float radius=motion?(float)(.55+.19*ArExperience.ease(elapsed/900)):.65f;
        float alpha=motion?(float)(.85*ArExperience.ease((2500-elapsed)/700)):.85f;
        for(int i=0;i<12;i++){
            double a=i*Math.PI/6;
            float x=centre[0]+radius*(float)Math.cos(a),z=centre[2]+radius*(float)Math.sin(a);
            if(!ArCoreAlignment.withinAnchor(new float[]{x,0,z})||!plane.isPoseInPolygon(anchorPose.compose(Pose.makeTranslation(x,0,z))))return;
        }
        // A flat band in the destination colour, as one low-profile world-space ring.
        vertices.clear();
        for(int i=0;i<=RING;i++){double a=i*2*Math.PI/RING;for(float edge:new float[]{radius-.035f,radius+.035f})vertices.put(centre[0]+edge*(float)Math.cos(a)).put(.035f).put(centre[2]+edge*(float)Math.sin(a));}
        vertices.flip();int pos=GLES20.glGetAttribLocation(meshProgram,"aPosition");
        GLES20.glUniform4f(GLES20.glGetUniformLocation(meshProgram,"uColor"),1f,.31f,.55f,alpha);
        GLES20.glEnableVertexAttribArray(pos);GLES20.glVertexAttribPointer(pos,3,GLES20.GL_FLOAT,false,0,vertices);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,2*(RING+1));GLES20.glDisableVertexAttribArray(pos);
    }
    @Override public void onDrawFrame(GL10 gl){
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT|GLES20.GL_DEPTH_BUFFER_BIT);
        if(!started||closed||failed||width<=0||height<=0)return;
        try{
            int rotation=host.getWindowManager().getDefaultDisplay().getRotation();
            if(rotation!=displayRotation){session.setDisplayGeometry(rotation,width,height);displayRotation=rotation;}
            if(!textureBound){session.setCameraTextureName(texture);textureBound=true;}
            Frame frame=session.update();background(frame);if(frame.getTimestamp()!=0)cameraFrameAt=SystemClock.uptimeMillis();sampleContrast(frame);Camera camera=frame.getCamera();
            locked=false;tracking=false;edgeAngle=Double.NaN;markers=EMPTY;
            if(camera.getTrackingState()!=TrackingState.TRACKING){
                groundVisible=false;status="ARCore · gerakkan perlahan";return;
            }
            boolean hasDepth=depth.update(frame);
            GeospatialPose geo=bestGeo();
            Input in=input;
            if(in==null||!in.valid()){groundVisible=false;status="ARCore · GPS/kompas belum stabil";return;}
            if(anchor!=null){
                Plane merged=plane.getSubsumedBy();if(merged!=null)plane=merged;
                Pose relative=anchor.getPose().inverse().compose(camera.getPose());
                if(anchor.getTrackingState()==TrackingState.STOPPED||plane.getTrackingState()==TrackingState.STOPPED||
                    alignedRoute!=in.route||geoAligned&&geo==null||!geoAligned&&geo!=null||Math.hypot(relative.tx()-alignment.originX,relative.tz()-alignment.originZ)>5||
                    Math.abs(in.progress-anchorProgress)>8)clearAnchor();
            }
            if(anchor==null)acquire(frame,camera,in,geo);
            if(anchor==null){groundVisible=false;status="ARCore · arahkan kamera ke tanah";return;}
            if(anchor.getTrackingState()!=TrackingState.TRACKING||plane.getTrackingState()!=TrackingState.TRACKING){groundVisible=false;status="ARCore · melacak kembali bidang";return;}
            Pose anchorPose=anchor.getPose(),relative=anchorPose.inverse().compose(camera.getPose());
            camera.getViewMatrix(view,0);camera.getProjectionMatrix(projection,0,(float)Ar3dPlan.NEAR_PLANE,(float)Ar3dPlan.FAR_PLANE);accepted.clear();
            Matrix.multiplyMM(vp,0,projection,0,view,0);
            anchorPose.toMatrix(model,0);Matrix.multiplyMM(mvp,0,vp,0,model,0);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE_MINUS_SRC_ALPHA);GLES20.glUseProgram(meshProgram);
            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(meshProgram,"uMvp"),1,false,mvp,0);depth.bind(meshProgram,width,height);
            int count=0;double total=in.route.lengths[in.route.lengths.length-1];long now=SystemClock.uptimeMillis();
            double first=ArExperience.first(in.progress,1.6,ArExperience.WORLD_INTERVAL);
            Iterator<Map.Entry<Long,Anchor>> iter=surfaceAnchors.entrySet().iterator();
            while(iter.hasNext()){Map.Entry<Long,Anchor> entry=iter.next();if(entry.getKey()/100.0<first-1){entry.getValue().detach();iter.remove();}}
            for(double at=Math.floor(Math.min(total-.8,in.progress+14)/ArExperience.WORLD_INTERVAL)*ArExperience.WORLD_INTERVAL;at>=first&&!in.arrived;at-=ArExperience.WORLD_INTERVAL){
                float opacity=ArExperience.opacity(at-in.progress,1.6,14.5);
                double manoeuvre=in.route.lengths[in.route.steps.get(in.route.nextStep(in.progress)).index];
                if(SpatialHud.checkpoint(at,manoeuvre,in.progress))opacity=Math.min(1,opacity*1.18f);
                if(opacity>.03f&&arrow(frame,camera,in,at,anchorPose,opacity,ArExperience.pulse(at,ArExperience.WORLD_INTERVAL,now,motion,in.fix.hasSpeed()?in.fix.getSpeed():0),hasDepth))count++;
            }
            if(!external)arrivalRing(in,anchorPose,now);publish(camera,anchorPose);
            cardinals(relative,in);locked=count>0;tracking=true;groundFrameAt=SystemClock.uptimeMillis();groundVisible=count>0;
            edgeAngle=in.arrived?Double.NaN:ArExperience.targetAngle(in.route.points,in.route.lengths,new RouteGeometry.Point(in.fix.getLatitude(),in.fix.getLongitude()),in.progress,in.heading,in.fix.getAccuracy());
            status=(geoAligned?"Geo AR ±"+Math.round(geoAccuracy)+" m":"ARCore · GPS ±"+Math.round(in.fix.getAccuracy())+" m")+(hasDepth?" · Depth":"")+(count==0&&!in.arrived?" · pindai jalan":"");
            GLES20.glDisable(GLES20.GL_BLEND);
        }catch(Exception|LinkageError e){fail();}
    }
}
