package com.habilabdillah.geoar;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.text.TextUtils;
import android.hardware.*;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.location.Location;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/**
 * ARCore world anchors where available; GPS and sensor projection otherwise.
 * Geographic guidance is approximate, not obstacle detection.
 * Frames are displayed locally. No image data is saved or transmitted.
 */
final class ArNavigationView extends FrameLayout implements SensorEventListener {
    private static final int MINT=0xff47D8C2, WHITE=0xffFFFFFF;
    private final Activity activity;
    private final TextureView camera;
    private ArCoreScene scene;
    private final Overlay overlay;
    private final TextView instruction,distance,remaining,status;
    private final LinearLayout topHud,bottomHud;
    private double lastWaypoint=-1;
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

    ArNavigationView(Activity host,Runnable onMap,com.google.ar.core.Session worldSession){
        super(host);activity=host;setBackgroundColor(0xff132725);
        camera=new TextureView(host);camera.setContentDescription("Kamera belakang langsung");
        if(worldSession!=null){
            try{scene=new ArCoreScene(host,worldSession,this::fallbackToCamera);}
            catch(RuntimeException|LinkageError e){worldSession.close();scene=null;}
        }
        addView(scene==null?camera:scene,new LayoutParams(-1,-1));
        // Full-width edge fades preserve legibility. No rounded explanatory panels or compass widget.
        View upperFade=new View(host);
        upperFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xD0071715,0x00071715}));
        addView(upperFade,new LayoutParams(-1,dp(134),Gravity.TOP));
        View lowerFade=new View(host);
        lowerFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,new int[]{0xDB081817,0x00081817}));
        addView(lowerFade,new LayoutParams(-1,dp(112),Gravity.BOTTOM));
        overlay=new Overlay(host);overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(overlay,new LayoutParams(-1,-1));

        topHud=column();topHud.setGravity(Gravity.START);
        TextView title=label("JALAN KAKI",11,MINT,true);topHud.addView(title);
        distance=label("—",30,WHITE,true);topHud.addView(distance);
        instruction=label("Memeriksa posisi…",15,WHITE,true);
        instruction.setMaxLines(2);instruction.setEllipsize(TextUtils.TruncateAt.END);topHud.addView(instruction);
        LayoutParams top=new LayoutParams(-1,-2,Gravity.TOP);top.setMargins(dp(16),dp(14),dp(16),0);addView(topHud,top);

        bottomHud=column();
        LinearLayout bottomRow=new LinearLayout(host);bottomRow.setOrientation(LinearLayout.HORIZONTAL);bottomRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout summary=column();
        remaining=label("Memeriksa rute…",16,WHITE,true);remaining.setMaxLines(2);summary.addView(remaining);
        status=label("Menyiapkan kamera…",11,MINT,true);status.setMaxLines(2);summary.addView(status);
        bottomRow.addView(summary,new LinearLayout.LayoutParams(0,-2,1));
        Button map=new Button(host);map.setText("Peta");map.setContentDescription("Kembali ke peta");map.setAllCaps(false);map.setTextSize(13);
        map.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));map.setTextColor(0xff103A33);map.setStateListAnimator(null);
        map.setBackground(new InsetDrawable(rounded(MINT,10),0,dp(5),0,dp(5)));
        map.setMinHeight(dp(48));map.setMinimumHeight(dp(48));map.setMinWidth(dp(64));map.setMinimumWidth(dp(64));
        map.setPadding(dp(10),0,dp(10),0);map.setOnClickListener(v->onMap.run());
        LinearLayout.LayoutParams m=new LinearLayout.LayoutParams(dp(68),dp(48));m.leftMargin=dp(10);bottomRow.addView(map,m);
        bottomHud.addView(bottomRow);
        TextView caution=label("AR perkiraan · Perhatikan sekitar.",11,WHITE,false);bottomHud.addView(caution);
        LayoutParams bottomParams=new LayoutParams(-1,-2,Gravity.BOTTOM);bottomParams.setMargins(dp(16),0,dp(16),dp(12));addView(bottomHud,bottomParams);
        sensors=(SensorManager)host.getSystemService(Context.SENSOR_SERVICE);
        rotationSensor=sensors==null?null:sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        camera.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            public void onSurfaceTextureAvailable(SurfaceTexture texture,int w,int h){if(running&&scene==null)startCamera(w,h);}
            public void onSurfaceTextureSizeChanged(SurfaceTexture texture,int w,int h){if(running&&scene==null){closeCamera();startCamera(w,h);}}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture texture){closeCamera();return true;}
            public void onSurfaceTextureUpdated(SurfaceTexture texture){if(running&&session!=null)previewReady=true;}
        });
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout v=new LinearLayout(activity);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);t.setIncludeFontPadding(false);t.setShadowLayer(dp(1.2f),0,dp(1.5f),0x55000000);return t;}
    private GradientDrawable rounded(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    void start(){
        if(running)return;running=true;
        if(rotationSensor!=null)sensors.registerListener(this,rotationSensor,SensorManager.SENSOR_DELAY_GAME);
        else setStatus("Kompas tidak tersedia · gunakan peta",true);
        if(scene!=null){if(!scene.start())fallbackToCamera();}
        else if(camera.isAvailable())startCamera(camera.getWidth(),camera.getHeight());
        refresh.run();
    }
    void stop(){
        if(!running)return;running=false;main.removeCallbacks(refresh);
        if(sensors!=null)sensors.unregisterListener(this);
        if(scene!=null){scene.stop();removeView(scene);scene=null;}
        closeCamera();
    }
    private void fallbackToCamera(){
        if(!running||scene==null)return;
        ArCoreScene previous=scene;scene=null;previous.stop();removeView(previous);
        addView(camera,0,new LayoutParams(-1,-1));
        if(camera.isAvailable()&&device==null)startCamera(camera.getWidth(),camera.getHeight());
        setStatus("ARCore tidak tersedia · AR sensor",true);
    }
    private void feedScene(){
        if(scene!=null)scene.feed(route,position,progress,offRoute,ArMath.heading(rotation,declination),warning,
            orientationReady&&orientationReliable&&getHeight()>=getWidth());
    }
    void update(Network.Route path,Location fix,double matched,double away,String next,String left,boolean unsafe){
        route=path;position=fix==null?null:new Location(fix);progress=matched;offRoute=away;warning=unsafe;
        if(fix!=null){double alt=fix.hasAltitude()?fix.getAltitude():0;
            declination=new GeomagneticField((float)fix.getLatitude(),(float)fix.getLongitude(),(float)alt,System.currentTimeMillis()).getDeclination();}
        String[] lines=next.split("\n",2);
        distance.setText(lines.length>1?lines[0]:"—");
        instruction.setText(lines.length>1?lines[1]:next);
        remaining.setText(left.isEmpty()?"Memeriksa rute…":left);
        if(path!=null&&path.lengths.length>0){
            Waypoint nextPoint=nextWaypoint();
            // Signal a route checkpoint once, only if matched progress really crossed it.
            if(!unsafe&&fix!=null&&fix.hasAccuracy()&&fix.getAccuracy()<=30&&away<=Math.max(25,fix.getAccuracy()*1.3)
                    &&lastWaypoint>0&&nextPoint!=null&&nextPoint.at>lastWaypoint+2&&matched>=lastWaypoint-5&&matched<=lastWaypoint+22){
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            lastWaypoint=nextPoint==null?-1:nextPoint.at;
        }
        feedScene();overlay.invalidate();
    }
    @Override public void onSensorChanged(SensorEvent event){
        if(!running||event.sensor.getType()!=Sensor.TYPE_ROTATION_VECTOR)return;
        SensorManager.getRotationMatrixFromVector(rotation,event.values);
        orientationReady=true;orientationReliable=event.accuracy>=SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM;feedScene();overlay.invalidate();
    }
    @Override public void onAccuracyChanged(Sensor sensor,int accuracy){
        orientationReliable=accuracy>=SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM;feedScene();overlay.invalidate();
    }
    private void setStatus(String text,boolean caution){
        if(!text.contentEquals(status.getText()))status.setText(text);
        int color=caution?0xffffD28C:MINT;if(status.getCurrentTextColor()!=color)status.setTextColor(color);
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
        feedScene();
        if(scene!=null)setStatus(scene.status(),!scene.locked());
        else{String why=blocker();setStatus(why.isEmpty()?"GPS ±"+Math.round(position.getAccuracy())+" m · AR sensor":why,!why.isEmpty());}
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
    private static final class Waypoint {
        final double at;final boolean destination;
        Waypoint(double at,boolean destination){this.at=at;this.destination=destination;}
    }
    private Waypoint nextWaypoint(){
        if(route==null||route.lengths.length==0)return null;
        double total=route.lengths[route.lengths.length-1];
        for(Network.Step step:route.steps){
            if(step.index<0||step.index>=route.lengths.length)continue;
            double at=route.lengths[step.index];
            if(at>progress+4)return new Waypoint(at,total-at<6);
        }
        return new Waypoint(total,true);
    }
    private RouteGeometry.Point positionPoint(){return new RouteGeometry.Point(position.getLatitude(),position.getLongitude());}
    private double targetAngle(){
        if(position==null||route==null)return Double.NaN;
        double heading=ArMath.heading(rotation,declination);
        double target=Math.min(route.lengths[route.lengths.length-1],progress+Math.max(12,position.getAccuracy()+5));
        RouteGeometry.Point p=ArMath.at(route.points,route.lengths,target);
        return ArMath.wrap(ArMath.bearing(positionPoint(),p)-heading);
    }
    private final class Overlay extends View{
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path=new Path();
        Overlay(Context context){super(context);}
        private boolean motionEnabled(){return Build.VERSION.SDK_INT>=26?android.animation.ValueAnimator.areAnimatorsEnabled():
            android.provider.Settings.Global.getFloat(activity.getContentResolver(),android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,1f)>0f;}
        private float[] point(RouteGeometry.Point from,RouteGeometry.Point centre,double e,double n,double z){
            ArMath.Projection a=ArMath.project(ArMath.east(from,centre)+e,ArMath.north(from,centre)+n,z,declination,rotation,hfov,vfov);
            if(a.depth<=1||Math.abs(a.x)>1.4||Math.abs(a.y)>1.4)return null;
            return new float[]{(float)((a.x+1)*getWidth()/2),(float)((a.y+1)*getHeight()/2)};
        }
        private boolean polygon(Canvas c,float[][] pts,int fill,int stroke,float width){
            float minX=Float.MAX_VALUE,maxX=-Float.MAX_VALUE,minY=Float.MAX_VALUE,maxY=-Float.MAX_VALUE;
            for(float[] q:pts){
                if(q==null)return false;
                minX=Math.min(minX,q[0]);maxX=Math.max(maxX,q[0]);minY=Math.min(minY,q[1]);maxY=Math.max(maxY,q[1]);
            }
            if(maxX<0||minX>getWidth()||maxY<topHud.getBottom()||minY>bottomHud.getTop())return false;
            path.reset();path.moveTo(pts[0][0],pts[0][1]);for(int i=1;i<pts.length;i++)path.lineTo(pts[i][0],pts[i][1]);path.close();
            p.setStyle(Paint.Style.FILL);p.setColor(fill);c.drawPath(path,p);
            if(stroke!=0){p.setStyle(Paint.Style.STROKE);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(width);p.setColor(stroke);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);}
            return true;
        }
        private boolean arrow(Canvas c,RouteGeometry.Point from,double at,boolean bright){
            RouteGeometry.Point centre=ArMath.at(route.points,route.lengths,at);
            double[] t=ArMath.tangent(route.points,route.lengths,at);
            double[][] shape={{0,1.2},{.82,.10},{.82,-.48},{0,.55},{-.82,-.48},{-.82,.10}};
            float[][] top=new float[shape.length][],base=new float[shape.length][];
            for(int i=0;i<shape.length;i++){
                double side=shape[i][0],forward=shape[i][1],e=t[0]*forward+t[1]*side,n=t[1]*forward-t[0]*side;
                base[i]=point(from,centre,e,n,-1.47);top[i]=point(from,centre,e,n,-1.33);
                if(base[i]==null||top[i]==null)return false;
            }
            polygon(c,base,0xA81B766A,0,0);
            return polygon(c,top,bright?0xF044CDBC:0xE040BDAF,0xD7D6FFF6,dp(.9f));
        }
        /** World bearing labels move across the live camera as absolute device orientation changes. */
        private void cardinalLabels(Canvas c){
            String[] names={"N","NE","E","SE","S","SW","W","NW"};
            for(int i=0;i<names.length;i++){
                ArMath.Projection a=ArMath.projectBearing(i*45.0,36,5.0,declination,rotation,hfov,vfov);
                if(!a.inFrame())continue;
                float x=(float)((a.x+1)*getWidth()/2),y=(float)((a.y+1)*getHeight()/2);
                if(x<dp(24)||x>getWidth()-dp(24)||y<topHud.getBottom()+dp(20)||y>bottomHud.getTop()-dp(20))continue;
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(3));p.setColor(0xBE0C241F);
                c.drawLine(x,y+dp(5),x,y+dp(12),p);
                p.setStrokeWidth(dp(1));p.setColor(0xD9CCFBEF);c.drawLine(x,y+dp(5),x,y+dp(12),p);
                p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(dp(i%2==0?17:13));p.setColor(WHITE);p.setShadowLayer(dp(1.2f),0,dp(1.5f),0x55000000);
                c.drawText(names[i],x,y,p);p.clearShadowLayer();
            }
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            if(!running)return;
            if(scene!=null){
                for(ArCoreScene.Marker marker:scene.markers()){
                    float x=marker.x*getWidth(),y=marker.y*getHeight();
                    if(x<dp(24)||x>getWidth()-dp(24)||y<topHud.getBottom()+dp(20)||y>bottomHud.getTop()-dp(20))continue;
                    p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(dp(marker.name.length()==1?17:13));p.setColor(WHITE);p.setShadowLayer(dp(1.2f),0,dp(1.5f),0x55000000);
                    canvas.drawText(marker.name,x,y,p);p.clearShadowLayer();
                }
                postInvalidateDelayed(33);return;
            }
            if(!blocker().isEmpty())return;
            RouteGeometry.Point from=positionPoint();
            double total=route.lengths[route.lengths.length-1],look=Math.max(10,position.getAccuracy()+4);
            boolean anim=motionEnabled();double phase=anim?(SystemClock.uptimeMillis()%1900)/1900.0:0;
            canvas.save();
            canvas.clipRect(0,topHud.getBottom()+dp(4),getWidth(),bottomHud.getTop()-dp(4));
            cardinalLabels(canvas);
            boolean visible=false;
            for(int i=5;i>=0;i--){
                double at=progress+look+(i+phase)*8;
                if(at>total)continue;
                visible|=arrow(canvas,from,at,i==0);
            }
            if(!visible)cue(canvas,targetAngle());
            canvas.restore();
            if(anim)postInvalidateDelayed(33);
        }
        private void cue(Canvas c,double angle){
            if(!Double.isFinite(angle))return;
            boolean left=angle<0;
            float x=left?dp(36):getWidth()-dp(36),y=getHeight()*.53f;
            if(Math.abs(angle)<18){x=getWidth()/2f;y=getHeight()*.48f;}
            p.setStyle(Paint.Style.FILL);
            c.save();c.translate(x,y);c.rotate((float)Math.max(-150,Math.min(150,angle)));
            path.reset();path.moveTo(0,-dp(13));path.lineTo(dp(10),dp(7));path.lineTo(0,dp(2));path.lineTo(-dp(10),dp(7));path.close();
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(4));p.setColor(0xBB0A2823);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);p.setColor(MINT);c.drawPath(path,p);c.restore();
            p.setColor(WHITE);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(dp(11));
            p.setShadowLayer(dp(1.2f),0,dp(1.5f),0x55000000);c.drawText(Math.abs(angle)<18?"Lihat depan":left?"Putar kiri":"Putar kanan",x,y+dp(30),p);p.clearShadowLayer();
        }
    }
}
