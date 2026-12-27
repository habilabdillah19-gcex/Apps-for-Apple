package com.habilabdillah.miningar;

import android.app.Activity;
import android.graphics.Color;
import android.opengl.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import com.google.ar.core.*;
import java.nio.*;
import java.util.*;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** Optional ARCore local control-point preview. No Geospatial API, survey guarantee, or real-world occlusion. */
final class CorePreview extends FrameLayout implements GLSurfaceView.Renderer {
    final Activity host;final Session session;final ControlAlignment controls;final GLSurfaceView gl;
    final TextView status;final View labelView;final boolean showLabels;volatile List<RlLabels.Label> annotationList=Collections.emptyList();long labelUpdate;final List<Batch> batches=new ArrayList<>();
    final FloatBuffer quad=buffer(new float[]{-1,-1,1,-1,-1,1,1,1}),uv=buffer(new float[8]);
    final float[] view=new float[16],projection=new float[16],model=new float[16],pv=new float[16],mvp=new float[16];
    
    volatile boolean running,closed,reset;volatile float[] tap;volatile String state="Arahkan kamera perlahan ke permukaan titik A";
    long lastStatus,lastFrameAt,lastTimestamp,noticeUntil;String notice="";int width,height,texture,bgProgram,lineProgram,lastRotation=-1;boolean textureBound;
    Anchor a,b;int total;
    static final class Batch {final FloatBuffer data;final int count,color;final boolean generated;Batch(float[] p,int size,int color,boolean generated){this.generated=generated;data=buffer(Arrays.copyOf(p,size));count=size/3;this.color=color;}}
    CorePreview(Activity h,Session s,ControlAlignment c,Design design,Set<String> layers,Geometry.Window window,Map<String,Integer> colors,boolean labels,SurfaceMesh mesh,Runnable back){
        super(h);host=h;session=s;controls=c;showLabels=labels;setBackgroundColor(PlanView.NAVY);
        Geometry geometry=SurfaceMesh.append(Geometry.build(design,window),mesh,window);
        float[] segment=new float[6];
        for(Geometry.Batch group:geometry.batches)if(layers.contains(group.layer)||SurfaceMesh.PREVIEW_LAYER.equals(group.layer)){
            float[] clipped=new float[group.xyz.length];int k=0;
            for(int i=0;i<group.xyz.length;i+=6)if(controls.clip(group.xyz,i,segment)){System.arraycopy(segment,0,clipped,k,6);k+=6;}
            if(k>0){boolean generated=SurfaceMesh.PREVIEW_LAYER.equals(group.layer);batches.add(new Batch(clipped,k,generated?0xffdfaa65:LayerStyle.color(group.layer,colors),generated));total+=k/6;}
        }
        gl=new GLSurfaceView(h);gl.setEGLContextClientVersion(2);gl.setEGLConfigChooser(8,8,8,8,16,0);gl.setRenderer(this);gl.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        gl.setContentDescription("Kamera ARCore · tekan titik kontrol fisik");gl.setOnTouchListener((v,e)->{
            if(e.getAction()==MotionEvent.ACTION_UP){tap=new float[]{e.getX(),e.getY()};v.performClick();}return true;
        });
        addView(gl,new LayoutParams(-1,-1));
        labelView=new View(h){
            final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas canvas){RlLabelPaint.draw(canvas,paint,annotationList,getResources().getDisplayMetrics().density);}
        };
        labelView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);addView(labelView,new LayoutParams(-1,-1));
        LinearLayout top=new LinearLayout(h);top.setOrientation(LinearLayout.VERTICAL);top.setPadding(dp(14),dp(10),dp(14),dp(10));top.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xf010151d,0x0010151d}));
        TextView title=new TextView(h);title.setText(mesh==null?"MINING.AR  /  KONTROL LOKAL ARCORE":"MINING.AR  /  ARCORE · MESH PERKIRAAN");title.setTextColor(PlanView.MINT);title.setTextSize(14);top.addView(title);
        status=new TextView(h);status.setTextColor(PlanView.WHITE);status.setTextSize(13);status.setText(state);top.addView(status);addView(top,new LayoutParams(-1,-2,Gravity.TOP));
        LinearLayout foot=new LinearLayout(h);foot.setOrientation(LinearLayout.VERTICAL);foot.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,new int[]{0xf010151d,0x0010151d}));foot.setPadding(dp(12),dp(8),dp(12),dp(8));
        TextView warning=new TextView(h);warning.setText("Eksperimental • radius 8 m dari A • tanpa occlusion. Bukan pengukuran survei atau panduan penggalian. Kalibrasi ulang bila tracking hilang.");warning.setTextColor(0xffffce74);warning.setTextSize(12);foot.addView(warning);
        LinearLayout row=new LinearLayout(h);Button again=new Button(h);again.setText("Ulang A/B");MiningUi.hudButton(again,false);again.setOnClickListener(v->{reset=true;});row.setGravity(Gravity.END);row.addView(again,new LinearLayout.LayoutParams(dp(116),dp(48)));
        Button close=new Button(h);close.setText("Peta");MiningUi.hudButton(close,true);close.setOnClickListener(v->back.run());LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(dp(96),dp(48));cp.setMargins(dp(8),0,0,0);row.addView(close,cp);foot.addView(row);addView(foot,new LayoutParams(-1,-2,Gravity.BOTTOM));
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    boolean start(){if(closed)return false;try{session.resume();running=true;gl.onResume();return true;}catch(Exception|LinkageError e){update("ARCore tidak bisa memulai kamera");return false;}}
    void stop(){hideLabels();
        if(closed)return;running=false;gl.onPause();closed=true;
        try{clear();}catch(RuntimeException ignored){}
        try{session.pause();}catch(RuntimeException ignored){}
        try{session.close();}catch(RuntimeException ignored){}
    }
    void clear(){hideLabels();if(a!=null)a.detach();if(b!=null)b.detach();a=b=null;tap=null;noticeUntil=0;}
    void notice(String s){notice=s;noticeUntil=SystemClock.uptimeMillis()+2200;update(s);}
    void update(String s){
        long now=SystemClock.uptimeMillis();state=s;if(now-lastStatus<250)return;lastStatus=now;post(()->{if(!closed)status.setText(state);});
    }
    static FloatBuffer buffer(float[] a){FloatBuffer b=ByteBuffer.allocateDirect(a.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();b.put(a).position(0);return b;}
    static int shader(int type,String src){
        int s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,src);GLES20.glCompileShader(s);int[] ok=new int[1];GLES20.glGetShaderiv(s,GLES20.GL_COMPILE_STATUS,ok,0);
        if(ok[0]==0)throw new IllegalStateException("Shader tidak didukung");return s;
    }
    static int program(String v,String f){
        int vs=shader(GLES20.GL_VERTEX_SHADER,v),fs=shader(GLES20.GL_FRAGMENT_SHADER,f),p=GLES20.glCreateProgram();
        GLES20.glAttachShader(p,vs);GLES20.glAttachShader(p,fs);GLES20.glLinkProgram(p);GLES20.glDeleteShader(vs);GLES20.glDeleteShader(fs);
        int[] ok=new int[1];GLES20.glGetProgramiv(p,GLES20.GL_LINK_STATUS,ok,0);if(ok[0]==0)throw new IllegalStateException("Program GL tidak didukung");return p;
    }
    @Override public void onSurfaceCreated(GL10 unused,EGLConfig config){
        try{
            GLES20.glClearColor(.04f,.06f,.08f,1);int[] id=new int[1];GLES20.glGenTextures(1,id,0);texture=id[0];GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
            bgProgram=program("attribute vec2 p;attribute vec2 uv;varying vec2 t;void main(){t=uv;gl_Position=vec4(p,0.,1.);}",
              "#extension GL_OES_EGL_image_external : require\nprecision mediump float;uniform samplerExternalOES cameraTex;varying vec2 t;void main(){gl_FragColor=texture2D(cameraTex,t);}");
            lineProgram=program("attribute vec3 p;uniform mat4 transform;void main(){gl_Position=transform*vec4(p,1.);}",
              "precision mediump float;uniform vec4 tint;void main(){gl_FragColor=tint;}");
            textureBound=false;lastRotation=-1;
        }catch(RuntimeException|LinkageError ex){running=false;update("GPU tidak mendukung ARCore renderer. Kembali ke viewer.");}
    }
    @Override public void onSurfaceChanged(GL10 ignored,int w,int h){width=w;height=h;lastRotation=-1;GLES20.glViewport(0,0,w,h);}
    void background(Frame frame){
        if(frame.getTimestamp()==0)return;
        quad.position(0);uv.position(0);frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,quad,Coordinates2d.TEXTURE_NORMALIZED,uv);
        quad.position(0);uv.position(0);GLES20.glDisable(GLES20.GL_DEPTH_TEST);GLES20.glUseProgram(bgProgram);GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture);GLES20.glUniform1i(GLES20.glGetUniformLocation(bgProgram,"cameraTex"),0);
        int p=GLES20.glGetAttribLocation(bgProgram,"p"),t=GLES20.glGetAttribLocation(bgProgram,"uv");GLES20.glEnableVertexAttribArray(p);GLES20.glEnableVertexAttribArray(t);
        GLES20.glVertexAttribPointer(p,2,GLES20.GL_FLOAT,false,0,quad);GLES20.glVertexAttribPointer(t,2,GLES20.GL_FLOAT,false,0,uv);GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);GLES20.glDisableVertexAttribArray(p);GLES20.glDisableVertexAttribArray(t);
    }
    void capture(Frame f,float[] touch){
        if(touch==null||b!=null)return;
        for(HitResult hit:f.hitTest(touch[0],touch[1])){
            if(!(hit.getTrackable() instanceof Plane))continue;
            Plane plane=(Plane)hit.getTrackable();
            if(plane.getTrackingState()!=TrackingState.TRACKING||plane.getType()!=Plane.Type.HORIZONTAL_UPWARD_FACING||!plane.isPoseInPolygon(hit.getHitPose())||hit.getDistance()>8)continue;
            if(a==null){a=hit.createAnchor();update("A terkunci · tekan titik kontrol B yang diketahui");}
            else{
                Pose pa=a.getPose(),pb=hit.getHitPose();
                if(a.getTrackingState()!=TrackingState.TRACKING||controls.fit(pb.tx()-pa.tx(),pb.ty()-pa.ty(),pb.tz()-pa.tz())==null){notice("B ditolak: jarak/beda RL tidak sesuai. Tekan B yang benar.");return;}
                b=hit.createAnchor();update("A/B tersimpan · memeriksa tracking");
            }
            return;
        }
        notice("Permukaan belum terdeteksi; arahkan perlahan dan tekan lagi.");
    }
    @Override public void onDrawFrame(GL10 ignored){
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT|GLES20.GL_DEPTH_BUFFER_BIT);
        if(!running||closed||width<1||height<1||bgProgram==0){hideLabels();return;}
        try{
            if(reset){reset=false;clear();}
            int rot=host.getWindowManager().getDefaultDisplay().getRotation();
            if(rot!=lastRotation){session.setDisplayGeometry(rot,width,height);lastRotation=rot;}
            if(!textureBound){session.setCameraTextureName(texture);textureBound=true;}
            Frame frame=session.update();background(frame);com.google.ar.core.Camera camera=frame.getCamera();
            long now=SystemClock.uptimeMillis();if(frame.getTimestamp()!=0&&lastTimestamp!=frame.getTimestamp()){lastTimestamp=frame.getTimestamp();lastFrameAt=now;}
            if(lastFrameAt==0||now-lastFrameAt>=1500){tap=null;update("Frame kamera belum aktual • overlay disembunyikan");hideLabels();return;}
            if(camera.getTrackingState()!=TrackingState.TRACKING){tap=null;update("Tracking belum aktif • "+camera.getTrackingFailureReason());hideLabels();return;}
            float[] touch=tap;tap=null;if(touch!=null)capture(frame,touch);
            if(a==null){if(touch==null)update(now<noticeUntil?notice:"Tekan titik kontrol A pada permukaan yang terdeteksi");return;}
            if(a.getTrackingState()!=TrackingState.TRACKING){update("Tracking A hilang · overlay disembunyikan");hideLabels();return;}
            if(b==null){if(touch==null)update(now<noticeUntil?notice:"A terkunci · tekan titik B (2–8 m dari A)");return;}
            if(b.getTrackingState()!=TrackingState.TRACKING){update("Tracking B hilang · overlay disembunyikan");hideLabels();return;}
            Pose pa=a.getPose(),pb=b.getPose(),pc=camera.getPose();
            ControlAlignment.Fit f=controls.fit(pb.tx()-pa.tx(),pb.ty()-pa.ty(),pb.tz()-pa.tz());
            if(f==null){update("Kontrol A/B tidak konsisten · ulangi kalibrasi");hideLabels();return;}
            if(Math.sqrt(Math.pow(pc.tx()-pa.tx(),2)+Math.pow(pc.ty()-pa.ty(),2)+Math.pow(pc.tz()-pa.tz(),2))>ControlAlignment.RADIUS){update("Di luar radius 8 m dari A · overlay disembunyikan");hideLabels();return;}
            camera.getViewMatrix(view,0);camera.getProjectionMatrix(projection,0,.1f,40);
            Arrays.fill(model,0);model[0]=(float)f.ex;model[2]=(float)f.ez;model[5]=1;model[8]=(float)f.ez;model[10]=-(float)f.ex;model[12]=pa.tx();model[13]=pa.ty();model[14]=pa.tz();model[15]=1;
            android.opengl.Matrix.multiplyMM(pv,0,projection,0,view,0);android.opengl.Matrix.multiplyMM(mvp,0,pv,0,model,0);
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);GLES20.glUseProgram(lineProgram);GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(lineProgram,"transform"),1,false,mvp,0);
            int pos=GLES20.glGetAttribLocation(lineProgram,"p"),tint=GLES20.glGetUniformLocation(lineProgram,"tint");GLES20.glEnableVertexAttribArray(pos);GLES20.glLineWidth(2);
            for(Batch batch:batches){batch.data.position(0);GLES20.glUniform4f(tint,Color.red(batch.color)/255f,Color.green(batch.color)/255f,Color.blue(batch.color)/255f,1);GLES20.glVertexAttribPointer(pos,3,GLES20.GL_FLOAT,false,0,batch.data);GLES20.glDrawArrays(GLES20.GL_LINES,0,batch.count);}
            GLES20.glDisableVertexAttribArray(pos);
            annotate(now);
            update(String.format(Locale.US,"Tracking lokal • %d segmen dalam radius\nSelisih baseline %.2f m | RL %.2f m (bukan akurasi survei)",total,f.baselineError,f.verticalError));
        }catch(Exception|LinkageError e){running=false;hideLabels();update("Sesi ARCore terhenti · kembali ke viewer");}
    }
    void hideLabels(){if(!annotationList.isEmpty()){annotationList=Collections.emptyList();labelView.postInvalidate();}}
    // Labels are projected from the same tracked local model matrix as lines.
    void annotate(long now){
        if(!showLabels||now-labelUpdate<100){return;}labelUpdate=now;
        float density=getResources().getDisplayMetrics().density;RlLabels output=new RlLabels(width,height,density,115*density,135*density);
        float[] a=new float[4],b=new float[4],mid=new float[4],v=new float[4];
        for(Batch batch:batches){if(batch.generated)continue;
            FloatBuffer p=batch.data;
            for(int i=0;i<batch.count*3&&!output.full();i+=6){
                float ax=p.get(i),ay=p.get(i+1),az=p.get(i+2),bx=p.get(i+3),by=p.get(i+4),bz=p.get(i+5);
                if(!RlLabels.horizontal(ay,by))continue;
                project(ax,ay,az,v,a);project(bx,by,bz,v,b);project((ax+bx)/2,(ay+by)/2,(az+bz)/2,v,mid);
                if(a[3]<=0||b[3]<=0||mid[3]<=0||Math.abs(mid[2]/mid[3])>1)continue;
                float x=(mid[0]/mid[3]+1)*width/2,y=(1-mid[1]/mid[3])*height/2;
                double len=Math.hypot((a[0]/a[3]-b[0]/b[3])*width/2,(a[1]/a[3]-b[1]/b[3])*height/2);
                output.add(x,y,controls.a.z+(ay+by)/2,batch.color,len);
            }
            if(output.full())break;
        }
        annotationList=Collections.unmodifiableList(output.list);labelView.postInvalidate();
    }
    void project(float x,float y,float z,float[] v,float[] out){
        v[0]=x;v[1]=y;v[2]=z;v[3]=1;android.opengl.Matrix.multiplyMV(out,0,mvp,0,v,0);
    }

}
