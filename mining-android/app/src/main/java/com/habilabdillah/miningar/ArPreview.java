package com.habilabdillah.miningar;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.hardware.*;
import android.hardware.Camera;
import android.location.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Camera/sensor prototype. Never claims plane tracking or survey accuracy. */
@SuppressWarnings("deprecation")
final class ArPreview extends FrameLayout implements SensorEventListener,LocationListener,TextureView.SurfaceTextureListener {
    final Activity host;final Design design;final Set<String> layers;final Utm.Crs crs;final double rl;
    final TextureView cameraView;final TextView status;final View overlay;
    final LocationManager lm;final SensorManager sm;final Sensor sensor;final Handler ui=new Handler(Looper.getMainLooper());
    Camera camera;Location fix,reference;long rotationAt;boolean running,ready,orientationGood,invalidated;String cameraError="";
    float[] rotation=new float[9];double hfov=55,vfov=70;int frameW,frameH;
    ArPreview(Activity h,Design d,Set<String> visible,Utm.Crs c,double cameraRl,Runnable close){
        super(h);host=h;design=d;layers=new HashSet<>(visible);crs=c;rl=cameraRl;
        setBackgroundColor(0xff10151d);
        cameraView=new TextureView(h);cameraView.setSurfaceTextureListener(this);addView(cameraView,new LayoutParams(-1,-1));
        overlay=new View(h){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas){
                if(!valid())return;
                try{
                    Utm.Point origin=crs.forward(fix.getLatitude(),fix.getLongitude());double[] local=crs.localFrame(fix.getLatitude(),fix.getLongitude());
                    double declination=new GeomagneticField((float)fix.getLatitude(),(float)fix.getLongitude(),0,System.currentTimeMillis()).getDeclination();
                    double fx=getWidth()/2d/Math.tan(Math.toRadians(hfov)/2),fy=getHeight()/2d/Math.tan(Math.toRadians(vfov)/2);
                    canvas.save();canvas.clipRect(0,0,getWidth(),getHeight());
                    for(Design.StringLine l:design.lines){
                        if(!layers.contains(l.layer))continue;
                        p.setColor(PlanView.color(l.layer));p.setStrokeWidth(dp(2.4f));p.setStyle(Paint.Style.STROKE);
                        double[] a=Projection.camera(l.points.get(0),origin,rl,local,rotation,declination);
                        for(int i=0;i<l.segments();i++){
                            double[] b=Projection.camera(l.points.get((i+1)%l.points.size()),origin,rl,local,rotation,declination);
                            double[] s=Projection.segment(a,b,fx,fy,getWidth()/2d,getHeight()/2d);
                            if(s!=null)canvas.drawLine((float)s[0],(float)s[1],(float)s[2],(float)s[3],p);
                            a=b;
                        }
                    }
                    canvas.restore();
                }catch(IllegalArgumentException ignored){}
            }
        };overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);addView(overlay,new LayoutParams(-1,-1));
        LinearLayout top=new LinearLayout(h);top.setOrientation(LinearLayout.VERTICAL);top.setPadding(dp(16),dp(12),dp(16),dp(16));top.setBackgroundColor(0xc010151d);
        TextView title=new TextView(h);title.setText("MINING.AR   /   PRATINJAU SENSOR");title.setTextSize(15);title.setTextColor(PlanView.MINT);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);top.addView(title);
        status=new TextView(h);status.setTextColor(PlanView.WHITE);status.setTextSize(14);status.setText("Menunggu kamera dan GNSS…");top.addView(status);addView(top,new LayoutParams(-1,-2,Gravity.TOP));
        LinearLayout footer=new LinearLayout(h);footer.setOrientation(LinearLayout.VERTICAL);footer.setPadding(dp(16),dp(10),dp(16),dp(12));footer.setBackgroundColor(0xd010151d);
        TextView caution=new TextView(h);caution.setText("Perkiraan, bukan survei/alat keselamatan. Berhenti di lokasi aman. RL kamera manual; tanpa ARCore anchor atau occlusion.");caution.setTextColor(0xffffce74);caution.setTextSize(12);footer.addView(caution);
        Button back=new Button(h);back.setText("Kembali ke denah");back.setAllCaps(false);back.setOnClickListener(v->close.run());footer.addView(back,new LinearLayout.LayoutParams(-1,dp(48)));addView(footer,new LayoutParams(-1,-2,Gravity.BOTTOM));
        lm=(LocationManager)h.getSystemService(Context.LOCATION_SERVICE);sm=(SensorManager)h.getSystemService(Context.SENSOR_SERVICE);sensor=sm==null?null:sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
    }
    int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    @SuppressLint("MissingPermission") void start(){
        if(running)return;running=true;reference=null;fix=null;invalidated=false;orientationGood=false;rotationAt=0;
        try{lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,500,0,this);}catch(RuntimeException ignored){}
        if(sensor!=null)sm.registerListener(this,sensor,SensorManager.SENSOR_DELAY_GAME);
        if(cameraView.isAvailable())open();ui.post(tick);
    }
    void stop(){running=false;ui.removeCallbacks(tick);try{lm.removeUpdates(this);}catch(RuntimeException ignored){}if(sm!=null)sm.unregisterListener(this);release();}
    boolean fresh(){return fix!=null&&fix.hasAccuracy()&&fix.getAccuracy()>0&&fix.getAccuracy()<=15&&SystemClock.elapsedRealtimeNanos()-fix.getElapsedRealtimeNanos()>=0&&SystemClock.elapsedRealtimeNanos()-fix.getElapsedRealtimeNanos()<8_000_000_000L&&!fix.isFromMockProvider();}
    boolean hasHeading(){return orientationGood&&rotationAt>0&&SystemClock.elapsedRealtime()-rotationAt<1500;}
    boolean valid(){if(!ready||!fresh()||!hasHeading()||reference==null||invalidated)return false;
        try{Utm.Point p=crs.forward(fix.getLatitude(),fix.getLongitude());return p.e>=design.minE-120&&p.e<=design.maxE+120&&p.n>=design.minN-120&&p.n<=design.maxN+120;}catch(IllegalArgumentException e){return false;}}
    final Runnable tick=new Runnable(){public void run(){if(!running)return;
        String text;
        if(!cameraError.isEmpty())text=cameraError;
        else if(!ready)text="Menunggu frame kamera…";
        else if(!fresh())text="Menunggu GNSS aktual ≤15 m";
        else if(invalidated)text="Posisi berpindah; kembali dan masukkan ulang RL";
        else if(!hasHeading())text="Orientasi belum stabil · gerakkan perlahan";
        else if(!valid())text="Di luar area desain / zona UTM";
        else text=String.format(Locale.US,"GNSS ±%.1f m  •  RL kamera %.2f m\n%s · radius pratinjau 120 m",fix.getAccuracy(),rl,crs.title());
        if(!text.contentEquals(status.getText()))status.setText(text);overlay.invalidate();ui.postDelayed(this,150);
    }};
    @Override public void onLocationChanged(Location l){
        if(!running)return;fix=new Location(l);if(fresh()){
            if(reference==null)reference=new Location(l);
            else if(reference.distanceTo(l)>8)invalidated=true;
        }
    }
    @Override public void onProviderDisabled(String s){fix=null;}
    @Override public void onProviderEnabled(String s){}
    @Override public void onStatusChanged(String p,int s,Bundle b){}
    @Override public void onSensorChanged(SensorEvent e){
        float[] raw=new float[9];SensorManager.getRotationMatrixFromVector(raw,e.values);
        int r=host.getWindowManager().getDefaultDisplay().getRotation();int x=SensorManager.AXIS_X,y=SensorManager.AXIS_Y;
        if(r==Surface.ROTATION_90){x=SensorManager.AXIS_Y;y=SensorManager.AXIS_MINUS_X;}
        else if(r==Surface.ROTATION_180){x=SensorManager.AXIS_MINUS_X;y=SensorManager.AXIS_MINUS_Y;}
        else if(r==Surface.ROTATION_270){x=SensorManager.AXIS_MINUS_Y;y=SensorManager.AXIS_X;}
        if(SensorManager.remapCoordinateSystem(raw,x,y,rotation)){rotationAt=SystemClock.elapsedRealtime();orientationGood=e.accuracy>=SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM;}
    }
    @Override public void onAccuracyChanged(Sensor s,int a){orientationGood=a>=SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM;}
    @SuppressLint("MissingPermission") void open(){
        if(!running||camera!=null)return;cameraError="";
        try{
            Camera.CameraInfo info=new Camera.CameraInfo();int id=-1;
            for(int i=0;i<Camera.getNumberOfCameras();i++){Camera.getCameraInfo(i,info);if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK){id=i;break;}}
            if(id<0)throw new IllegalStateException("Kamera belakang tidak tersedia");
            camera=Camera.open(id);Camera.getCameraInfo(id,info);
            int r=host.getWindowManager().getDefaultDisplay().getRotation();int deg=r==Surface.ROTATION_90?90:r==Surface.ROTATION_180?180:r==Surface.ROTATION_270?270:0;
            int angle=(info.orientation-deg+360)%360;camera.setDisplayOrientation(angle);
            Camera.Parameters p=camera.getParameters();boolean flip=angle%180!=0;
            double want=flip?cameraView.getHeight()/(double)Math.max(1,cameraView.getWidth()):cameraView.getWidth()/(double)Math.max(1,cameraView.getHeight());
            Camera.Size best=p.getPreviewSize();double score=Double.POSITIVE_INFINITY;
            for(Camera.Size s:p.getSupportedPreviewSizes()){
                double v=Math.abs(Math.log((s.width/(double)s.height)/want))+.00000003*Math.abs(s.width*s.height-1280*720);
                if(v<score){best=s;score=v;}
            }
            p.setPreviewSize(best.width,best.height);camera.setParameters(p);p=camera.getParameters();
            hfov=flip?p.getVerticalViewAngle():p.getHorizontalViewAngle();vfov=flip?p.getHorizontalViewAngle():p.getVerticalViewAngle();
            if(!(hfov>10&&hfov<150&&vfov>10&&vfov<150))throw new IllegalStateException("FOV kamera tidak tersedia");
            camera.setPreviewTexture(cameraView.getSurfaceTexture());camera.startPreview();
        }catch(Exception e){release();cameraError="Kamera tidak dapat dibuka: "+e.getClass().getSimpleName();}
    }
    void release(){ready=false;if(camera!=null){try{camera.stopPreview();}catch(RuntimeException ignored){}try{camera.release();}catch(RuntimeException ignored){}camera=null;}}
    @Override public void onSurfaceTextureAvailable(SurfaceTexture s,int w,int h){open();}
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int h){if(running){release();open();}}
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s){release();return true;}
    @Override public void onSurfaceTextureUpdated(SurfaceTexture s){if(camera!=null)ready=true;}
}
