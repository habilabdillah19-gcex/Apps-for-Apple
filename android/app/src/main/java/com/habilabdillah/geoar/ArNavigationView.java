package com.habilabdillah.geoar;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.*;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.location.Location;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/**
 * Live rear-camera overlay projected from GPS and absolute orientation.
 * This is approximate guidance, not ARCore ground tracking or obstacle detection.
 * Frames are displayed locally. No image data is saved or transmitted.
 */
final class ArNavigationView extends FrameLayout implements SensorEventListener {
    private static final int MINT=0xff45E1BB, DARK=0xe6193432, WHITE=0xffFFFFFF;
    private final Activity activity;
    private final TextureView camera;
    private final Overlay overlay;
    private final TextView instruction,remaining,status;
    private final SensorManager sensors;
    private final Sensor rotationSensor;
    private final Handler main=new Handler(Looper.getMainLooper());
    private CameraDevice device;
    private CameraCaptureSession session;
    private Surface surface;
    private volatile boolean running=false,previewReady=false;
    private volatile int cameraGeneration=0;
    private boolean orientationReady=false,orientationReliable=false,warning=true;
    private String cameraProblem="";
    private final float[] rotation=new float[9];
    private Location position;
    private Network.Route route;
    private double progress,offRoute=Double.POSITIVE_INFINITY,declination;
    private double hfov=48,vfov=65;
    private boolean portrait=true;

    ArNavigationView(Activity host,Runnable onMap){
        super(host);activity=host;setBackgroundColor(0xff132725);
        camera=new TextureView(host);camera.setContentDescription("Kamera belakang langsung");
        addView(camera,new LayoutParams(-1,-1));
        overlay=new Overlay(host);overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(overlay,new LayoutParams(-1,-1));
        LinearLayout card=column();card.setPadding(dp(16),dp(12),dp(16),dp(14));card.setBackground(rounded(DARK,20));
        TextView title=label("AR  ·  JALAN KAKI",11,MINT,true);card.addView(title);
        instruction=label("Memeriksa posisi…",21,WHITE,true);instruction.setMaxLines(4);card.addView(instruction);
        LayoutParams top=new LayoutParams(-1,-2,Gravity.TOP);top.setMargins(dp(16),dp(16),dp(16),0);addView(card,top);
        LinearLayout bottom=column();bottom.setBackground(rounded(DARK,20));bottom.setPadding(dp(16),dp(12),dp(16),dp(12));
        status=label("Menyiapkan kamera dan kompas…",13,MINT,true);bottom.addView(status);
        remaining=label("",19,WHITE,true);bottom.addView(remaining);
        TextView caution=label("Arah perkiraan. Perhatikan kondisi jalan.",12,0xffD7E9E5,false);bottom.addView(caution);
        Button map=new Button(host);map.setText("Kembali ke peta");map.setAllCaps(false);map.setTextSize(15);map.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        map.setTextColor(0xff123D39);map.setBackground(rounded(MINT,12));map.setMinHeight(dp(48));map.setMinimumHeight(dp(48));map.setOnClickListener(v->onMap.run());
        LinearLayout.LayoutParams m=new LinearLayout.LayoutParams(-1,dp(48));m.topMargin=dp(8);bottom.addView(map,m);
        LayoutParams bottomParams=new LayoutParams(-1,-2,Gravity.BOTTOM);bottomParams.setMargins(dp(16),0,dp(16),dp(16));addView(bottom,bottomParams);
        sensors=(SensorManager)host.getSystemService(Context.SENSOR_SERVICE);
        rotationSensor=sensors==null?null:sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        camera.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            public void onSurfaceTextureAvailable(SurfaceTexture texture,int w,int h){if(running)startCamera(w,h);}
            public void onSurfaceTextureSizeChanged(SurfaceTexture texture,int w,int h){if(running){closeCamera();startCamera(w,h);}}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture texture){closeCamera();return true;}
            public void onSurfaceTextureUpdated(SurfaceTexture texture){if(running&&session!=null)previewReady=true;}
        });
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout v=new LinearLayout(activity);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private GradientDrawable rounded(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    void start(){
        if(running)return;running=true;
        if(rotationSensor!=null)sensors.registerListener(this,rotationSensor,SensorManager.SENSOR_DELAY_GAME);
        else setStatus("Kompas tidak tersedia · gunakan peta",true);
        if(camera.isAvailable())startCamera(camera.getWidth(),camera.getHeight());
        refresh.run();
    }
    void stop(){
        if(!running)return;running=false;main.removeCallbacks(refresh);
        if(sensors!=null)sensors.unregisterListener(this);
        closeCamera();
    }
    void update(Network.Route path,Location fix,double matched,double away,String next,String left,boolean unsafe){
        route=path;position=fix==null?null:new Location(fix);progress=matched;offRoute=away;warning=unsafe;
        if(fix!=null){double alt=fix.hasAltitude()?fix.getAltitude():0;
            declination=new GeomagneticField((float)fix.getLatitude(),(float)fix.getLongitude(),(float)alt,System.currentTimeMillis()).getDeclination();}
        instruction.setText(next);remaining.setText(left);overlay.invalidate();
    }
    @Override public void onSensorChanged(SensorEvent event){
        if(!running||event.sensor.getType()!=Sensor.TYPE_ROTATION_VECTOR)return;
        SensorManager.getRotationMatrixFromVector(rotation,event.values);
        orientationReady=true;orientationReliable=event.accuracy>=SensorManager.SENSOR_STATUS_ACCURACY_LOW;overlay.invalidate();
    }
    @Override public void onAccuracyChanged(Sensor sensor,int accuracy){
        orientationReliable=accuracy>=SensorManager.SENSOR_STATUS_ACCURACY_LOW;overlay.invalidate();
    }
    private void setStatus(String text,boolean caution){
        if(!text.contentEquals(status.getText()))status.setText(text);
        status.setTextColor(caution?0xffffD28C:MINT);
    }
    private String blocker(){
        if(!cameraProblem.isEmpty())return cameraProblem;
        if(!previewReady)return "Menunggu kamera…";
        if(!portrait)return "Pegang ponsel dalam posisi potret";
        if(rotationSensor==null)return "Kompas tidak tersedia · gunakan peta";
        if(position==null||!position.hasAccuracy()||position.getAccuracy()>30||position.getAccuracy()<0
            ||SystemClock.elapsedRealtimeNanos()-position.getElapsedRealtimeNanos()>15_000_000_000L)return "GPS belum akurat · gunakan peta";
        if(!orientationReady||!orientationReliable)return "Kompas belum stabil · gunakan peta";
        if(route==null||warning||offRoute>Math.max(25,position.getAccuracy()*1.3))return "Posisi pada rute belum pasti · gunakan peta";
        if(!Double.isFinite(ArMath.heading(rotation,declination)))return "Angkat ponsel menghadap ke depan";
        return "";
    }
    private final Runnable refresh=new Runnable(){public void run(){
        if(!running)return;
        String why=blocker();setStatus(why.isEmpty()?"GPS ±"+Math.round(position.getAccuracy())+" m · AR perkiraan":why,!why.isEmpty());
        overlay.invalidate();main.postDelayed(this,250);
    }};
    private void cameraFailure(int token,String msg){
        main.post(()->{if(!running||token!=cameraGeneration)return;cameraProblem=msg;previewReady=false;closeCamera();setStatus(msg,true);});
    }
    @SuppressLint("MissingPermission")
    private void startCamera(int w,int h){
        if(!running||w<1||h<1||activity.checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)return;
        final int token=++cameraGeneration;cameraProblem="";previewReady=false;
        portrait=h>=w;
        final Handler handler=main;
        final CameraManager manager=(CameraManager)activity.getSystemService(Context.CAMERA_SERVICE);
        final SurfaceTexture texture=camera.getSurfaceTexture();
        if(texture==null||manager==null){cameraFailure(token,"Kamera tidak tersedia · gunakan peta");return;}
        try{
            String rear=null;CameraCharacteristics chars=null;
            for(String id:manager.getCameraIdList()){
                CameraCharacteristics c=manager.getCameraCharacteristics(id);
                Integer facing=c.get(CameraCharacteristics.LENS_FACING);
                if(facing!=null&&facing==CameraCharacteristics.LENS_FACING_BACK){rear=id;chars=c;break;}
            }
            if(rear==null||chars==null){cameraFailure(token,"Kamera belakang tidak tersedia · gunakan peta");return;}
            StreamConfigurationMap config=chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            android.util.Size[] sizes=config==null?null:config.getOutputSizes(SurfaceTexture.class);
            if(sizes==null||sizes.length==0){cameraFailure(token,"Preview kamera tidak didukung");return;}
            double target=Math.max(w,h)/(double)Math.min(w,h);
            android.util.Size best=sizes[0];double bestScore=Double.POSITIVE_INFINITY;
            for(android.util.Size s:sizes){
                double ratio=Math.max(s.getWidth(),s.getHeight())/(double)Math.min(s.getWidth(),s.getHeight());
                double score=Math.abs(ratio-target)*5+Math.abs(Math.log((s.getWidth()*(double)s.getHeight())/921600d));
                if(score<bestScore){bestScore=score;best=s;}
            }
            texture.setDefaultBufferSize(best.getWidth(),best.getHeight());
            // Fit the rotated preview with a center crop rather than stretching.
            double imageRatio=Math.min(best.getWidth(),best.getHeight())/(double)Math.max(best.getWidth(),best.getHeight());
            double viewRatio=w/(double)h;
            float sx=(float)Math.max(1,imageRatio/viewRatio),sy=(float)Math.max(1,viewRatio/imageRatio);
            Matrix transform=new Matrix();transform.setScale(sx,sy,w/2f,h/2f);camera.setTransform(transform);
            android.util.SizeF sensorSize=chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
            float[] focal=chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            if(sensorSize!=null&&focal!=null&&focal.length>0&&focal[0]>0){
                double shortSide=Math.min(sensorSize.getWidth(),sensorSize.getHeight()),longSide=Math.max(sensorSize.getWidth(),sensorSize.getHeight());
                hfov=Math.toDegrees(2*Math.atan(shortSide/(2*focal[0]*sx)));
                vfov=Math.toDegrees(2*Math.atan(longSide/(2*focal[0]*sy)));
                // FOV remains approximate because the preview can be cropped by the HAL.
            }
            Surface output=new Surface(texture);surface=output;
            manager.openCamera(rear,new CameraDevice.StateCallback(){
                @Override public void onOpened(CameraDevice opened){
                    if(!running||token!=cameraGeneration){opened.close();return;}
                    device=opened;
                    try{
                        CaptureRequest.Builder request=opened.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);request.addTarget(output);
                        opened.createCaptureSession(Collections.singletonList(output),new CameraCaptureSession.StateCallback(){
                            @Override public void onConfigured(CameraCaptureSession configured){
                                if(!running||token!=cameraGeneration){configured.close();return;}
                                session=configured;
                                try{configured.setRepeatingRequest(request.build(),null,handler);}
                                catch(CameraAccessException|IllegalStateException e){cameraFailure(token,"Preview kamera gagal · gunakan peta");}
                            }
                            @Override public void onConfigureFailed(CameraCaptureSession failed){failed.close();cameraFailure(token,"Preview kamera gagal · gunakan peta");}
                        },handler);
                    }catch(CameraAccessException|IllegalStateException|IllegalArgumentException e){cameraFailure(token,"Kamera gagal · gunakan peta");}
                }
                @Override public void onDisconnected(CameraDevice disconnected){disconnected.close();cameraFailure(token,"Kamera terputus · gunakan peta");}
                @Override public void onError(CameraDevice failed,int error){failed.close();cameraFailure(token,"Kamera tidak dapat dibuka · gunakan peta");}
            },handler);
        }catch(CameraAccessException|SecurityException|IllegalArgumentException e){cameraFailure(token,"Kamera tidak tersedia · gunakan peta");}
    }
    // Generation invalidates stale callbacks on back, rotation or background.
    private void closeCamera(){
        cameraGeneration++;previewReady=false;
        CameraCaptureSession s=session;session=null;if(s!=null)s.close();
        CameraDevice d=device;device=null;if(d!=null)d.close();
        Surface o=surface;surface=null;if(o!=null)o.release();
    }
    private final class Overlay extends View{
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path=new Path();
        Overlay(Context context){super(context);}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            if(!running||!blocker().isEmpty())return;
            RouteGeometry.Point from=new RouteGeometry.Point(position.getLatitude(),position.getLongitude());
            double total=route.lengths[route.lengths.length-1],look=Math.max(12,position.getAccuracy()+5);
            RouteGeometry.Point next=ArMath.at(route.points,route.lengths,Math.min(total,progress+look));
            // Draw far to near, sequential chevrons of the actual polyline.
            boolean visible=false;
            boolean animate=Build.VERSION.SDK_INT<26||android.animation.ValueAnimator.areAnimatorsEnabled();
            double phase=animate?(SystemClock.uptimeMillis()%1600)/1600.0:0;
            for(int i=5;i>=0;i--){
                double at=progress+look+(i+phase)*9;
                if(at>total+1)continue;
                RouteGeometry.Point target=ArMath.at(route.points,route.lengths,Math.min(total,at));
                RouteGeometry.Point forward=ArMath.at(route.points,route.lengths,Math.min(total,at+6));
                ArMath.Projection a=ArMath.project(ArMath.east(from,target),ArMath.north(from,target),-1.5,declination,rotation,hfov,vfov);
                ArMath.Projection b=ArMath.project(ArMath.east(from,forward),ArMath.north(from,forward),-1.5,declination,rotation,hfov,vfov);
                if(!a.inFrame())continue;
                float x=(float)((a.x+1)*getWidth()/2),y=(float)((a.y+1)*getHeight()/2);
                float bx=(float)((b.x+1)*getWidth()/2),by=(float)((b.y+1)*getHeight()/2);
                float size=dp((float)Math.max(12,Math.min(42,540/a.depth)));
                float angle=b.depth>1&&Math.hypot(bx-x,by-y)>1?(float)Math.toDegrees(Math.atan2(by-y,bx-x))+90:0;
                chevron(canvas,x,y,size,angle,i==0?255:205);visible=true;
            }
            if(!visible){
                double angle=ArMath.wrap(ArMath.bearing(from,next)-ArMath.heading(rotation,declination));
                cue(canvas,angle);
            }
            if(animate)postInvalidateDelayed(33);
        }
        private void chevron(Canvas c,float x,float y,float size,float angle,int alpha){
            c.save();c.translate(x,y);c.rotate(angle);path.reset();
            path.moveTo(-size*.72f,size*.34f);path.lineTo(0,-size*.46f);path.lineTo(size*.72f,size*.34f);
            path.lineTo(size*.72f+size*.08f,size*.75f);path.lineTo(0,-size*.04f);path.lineTo(-size*.8f,size*.75f);path.close();
            p.setStyle(Paint.Style.STROKE);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(dp(3));p.setColor(0xAA10302E);c.drawPath(path,p);
            p.setStyle(Paint.Style.FILL);p.setColor(MINT);p.setAlpha(alpha);c.drawPath(path,p);
            p.setStyle(Paint.Style.STROKE);p.setColor(0xE0E8FFF8);p.setStrokeWidth(dp(1));c.drawPath(path,p);p.setStyle(Paint.Style.FILL);c.restore();
        }
        private void cue(Canvas c,double angle){
            boolean left=angle<0;
            float x=left?dp(48):getWidth()-dp(48),y=getHeight()*.52f;
            if(Math.abs(angle)<18){x=getWidth()/2f;y=getHeight()*.43f;}
            p.setColor(0xDD103431);c.drawCircle(x,y,dp(35),p);
            chevron(c,x,y,dp(18),(float)Math.max(-150,Math.min(150,angle)),255);
            p.setColor(WHITE);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(dp(12));
            c.drawText(Math.abs(angle)<18?"Lihat depan":left?"Putar kiri":"Putar kanan",x,y+dp(51),p);
        }
    }
}
