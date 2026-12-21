package com.habilabdillah.geoar;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.content.res.ColorStateList;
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
 * Live rear-camera overlay projected from GPS and absolute orientation.
 * This is approximate guidance, not ARCore ground tracking or obstacle detection.
 * Frames are displayed locally. No image data is saved or transmitted.
 */
final class ArNavigationView extends FrameLayout implements SensorEventListener {
    private static final int MINT=0xff55F6CF, DARK=0xdc102C2A, WHITE=0xffFFFFFF;
    private final Activity activity;
    private final TextureView camera;
    private final Overlay overlay;
    private final TextView instruction,distance,remaining,status;
    private final LinearLayout topHud,bottomHud;
    private final ProgressBar tripProgress;
    private final Compass compass;
    private double lastWaypoint=-1;
    private long checkpointFlashUntil;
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
        // Compact glanceable HUD: the camera is the main content, never a full-width CTA.
        topHud=new LinearLayout(host);topHud.setOrientation(LinearLayout.HORIZONTAL);topHud.setGravity(Gravity.TOP);
        LinearLayout card=column();card.setPadding(dp(12),dp(9),dp(12),dp(9));card.setBackground(rounded(DARK,15));
        TextView title=label("AR  ·  JALAN KAKI",10,MINT,true);card.addView(title);
        distance=label("—",24,WHITE,true);card.addView(distance);
        instruction=label("Memeriksa posisi…",14,WHITE,true);instruction.setMaxLines(2);instruction.setEllipsize(TextUtils.TruncateAt.END);card.addView(instruction);
        topHud.addView(card,new LinearLayout.LayoutParams(0,-2,1));
        compass=new Compass(host);
        LinearLayout.LayoutParams compassLp=new LinearLayout.LayoutParams(dp(62),dp(62));compassLp.leftMargin=dp(8);
        topHud.addView(compass,compassLp);
        LayoutParams top=new LayoutParams(-1,-2,Gravity.TOP);top.setMargins(dp(12),dp(10),dp(12),0);addView(topHud,top);

        bottomHud=column();bottomHud.setPadding(dp(12),dp(8),dp(12),dp(6));bottomHud.setBackground(rounded(DARK,16));
        tripProgress=new ProgressBar(host,null,android.R.attr.progressBarStyleHorizontal);tripProgress.setMax(1000);
        tripProgress.setProgressTintList(ColorStateList.valueOf(MINT));tripProgress.setProgressBackgroundTintList(ColorStateList.valueOf(0x50B0C9C1));
        tripProgress.setContentDescription("Progres perjalanan");bottomHud.addView(tripProgress,new LinearLayout.LayoutParams(-1,dp(3)));
        LinearLayout bottomRow=new LinearLayout(host);bottomRow.setOrientation(LinearLayout.HORIZONTAL);bottomRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout summary=column();
        remaining=label("Memeriksa rute…",16,WHITE,true);remaining.setMaxLines(2);summary.addView(remaining);
        status=label("Menyiapkan kamera…",11,MINT,true);status.setMaxLines(2);summary.addView(status);
        bottomRow.addView(summary,new LinearLayout.LayoutParams(0,-2,1));
        Button map=new Button(host);map.setText("Peta");map.setContentDescription("Kembali ke peta");map.setAllCaps(false);map.setTextSize(13);map.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        map.setTextColor(0xff103A33);map.setStateListAnimator(null);
        map.setBackground(new InsetDrawable(rounded(MINT,11),0,dp(5),0,dp(5)));
        map.setMinHeight(dp(48));map.setMinimumHeight(dp(48));map.setMinWidth(dp(64));map.setMinimumWidth(dp(64));
        map.setPadding(dp(10),0,dp(10),0);map.setOnClickListener(v->onMap.run());
        LinearLayout.LayoutParams m=new LinearLayout.LayoutParams(dp(72),dp(48));m.leftMargin=dp(8);bottomRow.addView(map,m);
        bottomHud.addView(bottomRow);
        TextView caution=label("AR perkiraan · Perhatikan sekitar.",10,0xffD5E4DF,false);bottomHud.addView(caution);
        LayoutParams bottomParams=new LayoutParams(-1,-2,Gravity.BOTTOM);bottomParams.setMargins(dp(12),0,dp(12),dp(10));addView(bottomHud,bottomParams);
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
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);t.setIncludeFontPadding(false);return t;}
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
        String[] lines=next.split("\n",2);
        distance.setText(lines.length>1?lines[0]:"—");
        instruction.setText(lines.length>1?lines[1]:next);
        remaining.setText(left.isEmpty()?"Memeriksa rute…":left);
        if(path!=null&&path.lengths.length>0){
            double total=path.lengths[path.lengths.length-1];
            tripProgress.setProgress((int)Math.round(ArMath.clampProgress(matched,total)*1000));
            Waypoint nextPoint=nextWaypoint();
            // Signal a route checkpoint once, only if matched progress really crossed it.
            if(!unsafe&&fix!=null&&fix.hasAccuracy()&&fix.getAccuracy()<=30&&away<=Math.max(25,fix.getAccuracy()*1.3)
                    &&lastWaypoint>0&&nextPoint!=null&&nextPoint.at>lastWaypoint+2&&matched>=lastWaypoint-5&&matched<=lastWaypoint+22){
                checkpointFlashUntil=SystemClock.uptimeMillis()+1200;
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            lastWaypoint=nextPoint==null?-1:nextPoint.at;
        }
        overlay.invalidate();compass.invalidate();
    }
    @Override public void onSensorChanged(SensorEvent event){
        if(!running||event.sensor.getType()!=Sensor.TYPE_ROTATION_VECTOR)return;
        SensorManager.getRotationMatrixFromVector(rotation,event.values);
        orientationReady=true;orientationReliable=event.accuracy>=SensorManager.SENSOR_STATUS_ACCURACY_LOW;overlay.invalidate();compass.invalidate();
    }
    @Override public void onAccuracyChanged(Sensor sensor,int accuracy){
        orientationReliable=accuracy>=SensorManager.SENSOR_STATUS_ACCURACY_LOW;overlay.invalidate();compass.invalidate();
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
        String why=blocker();setStatus(why.isEmpty()?"GPS ±"+Math.round(position.getAccuracy())+" m · AR aktif":why,!why.isEmpty());
        overlay.invalidate();compass.invalidate();main.postDelayed(this,250);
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
    private final class Compass extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Compass(Context c){super(c);setContentDescription("Kompas arah rute");}
        @Override protected void onDraw(Canvas c){
            float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(x,y)-dp(2);
            p.setStyle(Paint.Style.FILL);p.setColor(DARK);c.drawCircle(x,y,r,p);
            p.setColor(0x8896BAAF);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));c.drawCircle(x,y,r-dp(4),p);
            for(int i=0;i<12;i++){
                double a=i*Math.PI/6;float ri=r-dp(i%3==0?10:7),ro=r-dp(5);
                c.drawLine(x+(float)Math.sin(a)*ri,y-(float)Math.cos(a)*ri,x+(float)Math.sin(a)*ro,y-(float)Math.cos(a)*ro,p);
            }
            p.setStyle(Paint.Style.FILL);p.setColor(WHITE);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(dp(9));p.setTextAlign(Paint.Align.CENTER);
            double heading=orientationReady&&orientationReliable?ArMath.heading(rotation,declination):Double.NaN;
            if(Double.isFinite(heading)){
                double north=Math.toRadians(-heading);float rn=r-dp(15);
                c.drawText("N",x+(float)Math.sin(north)*rn,y-(float)Math.cos(north)*rn+dp(3),p);
            }else c.drawText("—",x,y+dp(3),p);
            if(blocker().isEmpty()){
                double a=targetAngle();if(Double.isFinite(a)){
                    c.save();c.translate(x,y);c.rotate((float)a);
                    p.setColor(MINT);Path arrow=new Path();arrow.moveTo(0,-dp(16));arrow.lineTo(dp(7),dp(9));arrow.lineTo(0,dp(4));arrow.lineTo(-dp(7),dp(9));arrow.close();
                    c.drawPath(arrow,p);c.restore();
                }
            }
        }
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
        private void line(Canvas c,float[] a,float[] b,int color,float width){
            if(a==null||b==null)return;p.setColor(color);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(a[0],a[1],b[0],b[1],p);
        }
        private float[][] section(RouteGeometry.Point from,double at,double half){
            RouteGeometry.Point centre=ArMath.at(route.points,route.lengths,at);
            double[] t=ArMath.tangent(route.points,route.lengths,at);
            return new float[][]{point(from,centre,-t[1]*half,t[0]*half,-1.5),point(from,centre,t[1]*half,-t[0]*half,-1.5)};
        }
        /** A narrow, semi-transparent guide ribbon projected along actual route geometry. */
        private boolean ribbon(Canvas c,RouteGeometry.Point from,double near,double far){
            if(far-near<1)return false;boolean visible=false;
            float[][] prior=section(from,far,.75);
            for(double d=far-4;d>=near-4;d-=4){
                double at=Math.max(near,d);float[][] next=section(from,at,.75);
                boolean drawn=polygon(c,new float[][]{prior[0],prior[1],next[1],next[0]},0x3555F6CF,0,0);
                if(drawn){
                    line(c,prior[0],next[0],0x5055F6CF,dp(5));line(c,prior[1],next[1],0x5055F6CF,dp(5));
                    line(c,prior[0],next[0],0xD255F6CF,dp(1.5f));line(c,prior[1],next[1],0xD255F6CF,dp(1.5f));visible=true;
                }
                prior=next;if(at==near)break;
            }
            return visible;
        }
        private boolean arrow(Canvas c,RouteGeometry.Point from,double at,boolean bright){
            RouteGeometry.Point centre=ArMath.at(route.points,route.lengths,at);
            double[] t=ArMath.tangent(route.points,route.lengths,at);
            // Real metric vertices and slight extrusion. Still a sensor-based projection, not a detected surface.
            double[][] shape={{0,1.25},{.86,.10},{.86,-.64},{0,.44},{-.86,-.64},{-.86,.10}};
            float[][] top=new float[shape.length][],base=new float[shape.length][];
            for(int i=0;i<shape.length;i++){
                double side=shape[i][0],forward=shape[i][1],e=t[0]*forward+t[1]*side,n=t[1]*forward-t[0]*side;
                base[i]=point(from,centre,e,n,-1.47);top[i]=point(from,centre,e,n,-1.19);
                if(base[i]==null||top[i]==null)return false;
            }
            polygon(c,base,0xA5197164,0,0);
            for(int i=0;i<top.length;i++){
                int j=(i+1)%top.length;
                polygon(c,new float[][]{base[i],base[j],top[j],top[i]},0xB61C957E,0x8055F6CF,dp(.6f));
            }
            return polygon(c,top,bright?0xF055F6CF:0xC044D4AF,0xF3CCFFF2,dp(1.1f));
        }
        /** Upright waypoint ring oriented across the local route tangent. */
        private void portal(Canvas c,RouteGeometry.Point from,Waypoint wp,double pulse){
            if(wp==null||wp.at-progress>105||wp.at-progress<6)return;
            RouteGeometry.Point centre=ArMath.at(route.points,route.lengths,wp.at);
            double[] t=ArMath.tangent(route.points,route.lengths,wp.at);
            float[] anchor=point(from,centre,0,0,-.1);if(anchor==null)return;
            if(wp.destination){
                float[] ground=point(from,centre,0,0,-1.45),top=point(from,centre,0,0,3.5);
                line(c,ground,top,0x4855F6CF,dp(18));line(c,ground,top,0xA655F6CF,dp(7));line(c,ground,top,0xEEB5FFEE,dp(2));
            }
            float[] prior=null,first=null;double radius=1.35+.12*pulse;
            for(int i=0;i<=36;i++){
                double a=i*Math.PI/18,side=Math.cos(a)*radius,z=-.05+Math.sin(a)*radius;
                float[] q=point(from,centre,t[1]*side,-t[0]*side,z);
                if(i==0)first=q;
                line(c,prior,q,0x4155F6CF,dp(7));line(c,prior,q,0xEE55F6CF,dp(2.1f));
                prior=q;
            }
            if(first!=null)line(c,prior,first,0xEE55F6CF,dp(2.1f));
            // Floating label only when identifiable on-screen, clamped to the central camera area.
            float[] label=point(from,centre,0,0,1.9);if(label==null)return;
            float x=label[0],y=label[1]-dp(10);
            if(x<dp(44)||x>getWidth()-dp(44)||y<topHud.getBottom()+dp(14)||y>bottomHud.getTop()-dp(34))return;
            String title=wp.destination?"TUJUAN":"WAYPOINT";
            String meters=Math.round(wp.at-progress)+" m";
            p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(dp(10));p.setTextAlign(Paint.Align.CENTER);
            float width=Math.max(dp(72),p.measureText(title)+dp(18));
            p.setStyle(Paint.Style.FILL);p.setColor(DARK);c.drawRoundRect(x-width/2,y-dp(14),x+width/2,y+dp(17),dp(7),dp(7),p);
            p.setColor(MINT);c.drawText(title,x,y-dp(3),p);p.setColor(WHITE);c.drawText(meters,x,y+dp(11),p);
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            if(!running||!blocker().isEmpty())return;
            RouteGeometry.Point from=positionPoint();
            double total=route.lengths[route.lengths.length-1],look=Math.max(10,position.getAccuracy()+4);
            boolean anim=motionEnabled();double phase=anim?(SystemClock.uptimeMillis()%1900)/1900.0:0;
            canvas.save();
            canvas.clipRect(0,topHud.getBottom()+dp(4),getWidth(),bottomHud.getTop()-dp(4));
            boolean visible=ribbon(canvas,from,Math.min(total,progress+look),Math.min(total,progress+look+66));
            for(int i=6;i>=0;i--){
                double at=progress+look+(i+phase)*8;
                if(at>total)continue;
                visible|=arrow(canvas,from,at,i==0);
            }
            portal(canvas,from,nextWaypoint(),anim?Math.sin(phase*2*Math.PI):0);
            if(!visible)cue(canvas,targetAngle());
            if(SystemClock.uptimeMillis()<checkpointFlashUntil){
                float x=getWidth()/2f,y=topHud.getBottom()+dp(34);
                p.setColor(DARK);canvas.drawRoundRect(x-dp(77),y-dp(14),x+dp(77),y+dp(14),dp(12),dp(12),p);
                p.setColor(MINT);p.setTextSize(dp(12));p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextAlign(Paint.Align.CENTER);
                canvas.drawText("Titik rute dilalui",x,y+dp(4),p);
            }
            canvas.restore();
            if(anim)postInvalidateDelayed(33);
        }
        private void cue(Canvas c,double angle){
            if(!Double.isFinite(angle))return;
            boolean left=angle<0;
            float x=left?dp(36):getWidth()-dp(36),y=getHeight()*.53f;
            if(Math.abs(angle)<18){x=getWidth()/2f;y=getHeight()*.48f;}
            p.setColor(DARK);p.setStyle(Paint.Style.FILL);c.drawCircle(x,y,dp(26),p);
            c.save();c.translate(x,y);c.rotate((float)Math.max(-150,Math.min(150,angle)));
            path.reset();path.moveTo(0,-dp(13));path.lineTo(dp(10),dp(7));path.lineTo(0,dp(2));path.lineTo(-dp(10),dp(7));path.close();
            p.setColor(MINT);c.drawPath(path,p);c.restore();
            p.setColor(WHITE);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(dp(11));
            c.drawText(Math.abs(angle)<18?"Lihat depan":left?"Putar kiri":"Putar kanan",x,y+dp(39),p);
        }
    }
}
