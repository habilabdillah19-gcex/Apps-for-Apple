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
        final String name;final float x,y;
        Marker(String name,float x,float y){this.name=name;this.x=x;this.y=y;}
    }
    private static final Marker[] EMPTY=new Marker[0];
    private static final class Input {
        final Network.Route route;final Location fix;
        final double progress,away,heading;final boolean unsafe,reliable;
        Input(Network.Route r,Location f,double p,double a,double h,boolean u,boolean reliable){
            route=r;fix=f==null?null:new Location(f);progress=p;away=a;heading=h;unsafe=u;this.reliable=reliable;
        }
        boolean valid(){
            return route!=null&&route.lengths.length>1&&fix!=null&&fix.hasAccuracy()&&fix.getAccuracy()>=0&&fix.getAccuracy()<=15
                &&SystemClock.elapsedRealtimeNanos()-fix.getElapsedRealtimeNanos()<15_000_000_000L
                &&Double.isFinite(heading)&&Double.isFinite(progress)&&Double.isFinite(away)&&reliable&&!unsafe
                &&away<=Math.max(15,fix.getAccuracy()*1.3);
        }
    }
    private final Activity host;
    private final Session session;
    private final Runnable failure;
    private volatile boolean started=false,closed=false,failed=false,locked=false;
    private volatile String status="Menyiapkan ARCore…";
    private volatile Marker[] markers=EMPTY;
    private volatile Input input;
    private int width,height,texture,bgProgram,meshProgram,displayRotation=-1;
    private Anchor anchor;
    private Plane plane;
    private Network.Route alignedRoute;
    private RouteGeometry.Point reference;
    private ArCoreAlignment alignment;
    private double anchorProgress;
    private long lastAnchorAttempt=0;
    private final FloatBuffer quad=buffer(-1,-1,1,-1,-1,1,1,1),uv=buffer(0,0,0,0,0,0,0,0);
    private final FloatBuffer vertices=buffer(new float[36]);
    private final float[] view=new float[16],projection=new float[16],vp=new float[16],model=new float[16],mvp=new float[16];
    private static final double[][] SHAPE={{0,.7},{.56,.02},{.56,-.36},{0,.26},{-.56,-.36},{-.56,.02}};
    private static final int[] TRIANGLES={0,1,2,0,2,3,0,3,4,0,4,5};
    ArCoreScene(Activity host,Session session,Runnable failure){
        super(host);this.host=host;this.session=session;this.failure=failure;
        setContentDescription("Kamera ARCore dan bidang tanah");
        setEGLContextClientVersion(2);
        setEGLConfigChooser(8,8,8,8,16,0);
        setRenderer(this);setRenderMode(RENDERMODE_CONTINUOUSLY);
    }
    void feed(Network.Route r,Location f,double p,double a,double h,boolean u,boolean reliable){
        input=new Input(r,f,p,a,h,u,reliable);
    }
    String status(){return status;}
    boolean locked(){return locked;}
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
        if(failed||closed)return;failed=true;started=false;locked=false;markers=EMPTY;
        post(failure);
    }
    private void clearAnchor(){
        if(anchor!=null)anchor.detach();
        anchor=null;plane=null;alignment=null;reference=null;alignedRoute=null;locked=false;markers=EMPTY;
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
            meshProgram=program("uniform mat4 uMvp;attribute vec3 aPosition;void main(){gl_Position=uMvp*vec4(aPosition,1.);}",
                "precision mediump float;uniform vec4 uColor;void main(){gl_FragColor=uColor;}");
            if(!closed)session.setCameraTextureName(texture);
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
    private void acquire(Frame frame,Camera camera,Input in){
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
                ArCoreAlignment basis=ArCoreAlignment.fromHeading(forward[0],forward[2],in.heading,relative.tx(),relative.tz());
                if(basis==null){candidate.detach();continue;}
                anchor=candidate;plane=p;alignment=basis;alignedRoute=in.route;anchorProgress=in.progress;
                reference=new RouteGeometry.Point(in.fix.getLatitude(),in.fix.getLongitude());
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
    private boolean arrow(Input in,double at,Pose anchorPose,boolean bright){
        RouteGeometry.Point point=ArMath.at(in.route.points,in.route.lengths,at);
        double e=ArMath.east(reference,point),n=ArMath.north(reference,point);
        double[] tangent=ArMath.tangent(in.route.points,in.route.lengths,at);
        float[][] points=new float[SHAPE.length][];
        for(int i=0;i<points.length;i++){
            double side=SHAPE[i][0],forward=SHAPE[i][1];
            points[i]=alignment.point(e+tangent[0]*forward+tangent[1]*side,n+tangent[1]*forward-tangent[0]*side,.025f);
            // Do not draw outside the detected ground polygon or far from the anchor.
            if(!ArCoreAlignment.withinAnchor(points[i])||!plane.isPoseInPolygon(anchorPose.compose(Pose.makeTranslation(points[i][0],0,points[i][2]))))return false;
        }
        mesh(points,false,.07f,.38f,.33f,1,0);
        mesh(points,false,.25f,bright?.88f:.72f,bright?.77f:.66f,1,.025f);
        mesh(points,true,.78f,1f,.95f,1,.027f);
        return true;
    }
    private void cardinals(Pose relative){
        ArrayList<Marker> list=new ArrayList<>();
        String[] names={"N","NE","E","SE","S","SW","W","NW"};
        for(int i=0;i<8;i++){
            double a=i*Math.PI/4;
            float x=(float)(relative.tx()+20*(alignment.ex*Math.sin(a)+alignment.nx*Math.cos(a)));
            float z=(float)(relative.tz()+20*(alignment.ez*Math.sin(a)+alignment.nz*Math.cos(a)));
            float[] clip=new float[4];Matrix.multiplyMV(clip,0,mvp,0,new float[]{x,relative.ty()+2.5f,z,1},0);
            if(clip[3]<1)continue;
            float sx=clip[0]/clip[3],sy=clip[1]/clip[3];
            if(Math.abs(sx)<.92f&&Math.abs(sy)<.92f)list.add(new Marker(names[i],(sx+1)/2,(1-sy)/2));
        }
        markers=list.toArray(new Marker[0]);
    }
    @Override public void onDrawFrame(GL10 gl){
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT|GLES20.GL_DEPTH_BUFFER_BIT);
        if(!started||closed||failed||width<=0||height<=0)return;
        try{
            int rotation=host.getWindowManager().getDefaultDisplay().getRotation();
            if(rotation!=displayRotation){session.setDisplayGeometry(rotation,width,height);displayRotation=rotation;}
            Frame frame=session.update();background(frame);Camera camera=frame.getCamera();
            locked=false;markers=EMPTY;
            if(camera.getTrackingState()!=TrackingState.TRACKING){status="ARCore · gerakkan perlahan";return;}
            Input in=input;
            if(in==null||!in.valid()){status="ARCore · GPS/kompas belum stabil";return;}
            if(anchor!=null){
                Plane merged=plane.getSubsumedBy();if(merged!=null)plane=merged;
                Pose relative=anchor.getPose().inverse().compose(camera.getPose());
                if(anchor.getTrackingState()==TrackingState.STOPPED||plane.getTrackingState()==TrackingState.STOPPED||
                    alignedRoute!=in.route||Math.hypot(relative.tx()-alignment.originX,relative.tz()-alignment.originZ)>5||
                    Math.abs(in.progress-anchorProgress)>8)clearAnchor();
            }
            if(anchor==null)acquire(frame,camera,in);
            if(anchor==null){status="ARCore · arahkan kamera ke tanah";return;}
            if(anchor.getTrackingState()!=TrackingState.TRACKING||plane.getTrackingState()!=TrackingState.TRACKING){status="ARCore · melacak kembali bidang";return;}
            Pose anchorPose=anchor.getPose(),relative=anchorPose.inverse().compose(camera.getPose());
            camera.getViewMatrix(view,0);camera.getProjectionMatrix(projection,0,.1f,80f);
            Matrix.multiplyMM(vp,0,projection,0,view,0);
            anchorPose.toMatrix(model,0);Matrix.multiplyMM(mvp,0,vp,0,model,0);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);GLES20.glUseProgram(meshProgram);
            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(meshProgram,"uMvp"),1,false,mvp,0);
            int count=0;double total=in.route.lengths[in.route.lengths.length-1];
            // Fixed route-distance intervals avoid sliding geometry when GPS updates.
            double first=Math.ceil((in.progress+2)/2.5)*2.5;
            for(double at=first;at<=Math.min(total,in.progress+14);at+=2.5)if(arrow(in,at,anchorPose,count==0))count++;
            cardinals(relative);locked=count>0;
            status=count>0?"ARCore · bidang terlacak · GPS ±"+Math.round(in.fix.getAccuracy())+" m":"ARCore · rute di luar bidang";
        }catch(Exception|LinkageError e){fail();}
    }
}
