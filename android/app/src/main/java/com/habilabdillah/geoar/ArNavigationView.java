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
    private static final int MINT=CyberHud.MINT, WHITE=CyberHud.WHITE, WARNING=CyberHud.AMBER;
    private final Activity activity;
    private final TextureView camera;
    private ArCoreScene scene;
    private final Overlay overlay;
    private final TextView instruction,distance,remaining,status,tracking,title,caution;
    private SceneContrast sensorContrast;
    private boolean trackingCaution=true;
    private final LinearLayout topHud,bottomHud;
    private final Typeface displayBold,displaySemi,bodyRegular,bodyBold;
    private final View upperFade,lowerFade;
    private final CompassTape compassTape;
    private int upperAlpha=-1,lowerAlpha=-1;
    private double lastWaypoint=-1;
    private long lastFeedbackFix=-1,lastCueAt=-10000,lastSensorFrame=0;
    private int edgeDirection=0;
    private double lastTurnCue=-1;
    private boolean arrivalAnnounced=false,arrived=false;
    private final boolean audioEnabled,hapticEnabled,landmarkEnabled,motion,azimuthEnabled;
    private final ArFeedback feedback=new ArFeedback();
    private String landmark="";
    private Network.Place landmarkPlace;

    private final SensorManager sensors;
    private final Sensor rotationSensor;
    private final Handler main=new Handler(Looper.getMainLooper());
    private CameraDevice device;
    private CameraCaptureSession session;
    private Surface surface;
    private volatile boolean running=false,previewReady=false;
    private volatile int cameraGeneration=0;
    private boolean orientationReady=false,orientationReliable=false,warning=true,routeWarning=true;
    private boolean sensorArrowsVisible=false;
    private double lastManeuverAngle=Double.NaN;
    private String lastManeuverText="";
    private long orientationAt=-1;
    private String cameraProblem="";
    private final float[] rotation=new float[9];
    private Location position;
    private Network.Route route;
    private double progress,offRoute=Double.POSITIVE_INFINITY,declination;
    private double hfov=48,vfov=65;
    private boolean portrait=true;
    private final boolean practice;
    private final TextView quest,questProgress;
    private final View progressTrack;
    private int completion=0;
    private boolean discovery=false;
    private List<SpatialHud.Poi> spatialPois=Collections.emptyList();
    private boolean miniRoute=false;
    private List<List<RouteGeometry.Point>> miniRoads=Collections.emptyList();
    void setMiniRoads(List<List<RouteGeometry.Point>> roads){miniRoads=roads==null?Collections.emptyList():roads;overlay.invalidate();}
    void setMiniRoute(boolean enabled){miniRoute=enabled;overlay.invalidate();}
    private boolean practiceDone;
    private Button practicePlay,filterButton;
    private String poiCategory="Semua";private List<SpatialHud.Poi> allPois=Collections.emptyList();
    private boolean spatialRefreshing;private java.util.function.Consumer<SpatialHud.Poi> exploreTarget;

    ArNavigationView(Activity host,Runnable onMap,com.google.ar.core.Session worldSession,boolean audio,boolean haptic,boolean landmark,boolean azimuth){
        this(host,onMap,worldSession,audio,haptic,landmark,azimuth,false);
    }
    ArNavigationView(Activity host,Runnable onMap,com.google.ar.core.Session worldSession,boolean audio,boolean haptic,boolean landmark,boolean azimuth,boolean practice){
        super(host);this.practice=practice;activity=host;audioEnabled=audio;hapticEnabled=haptic;landmarkEnabled=landmark;azimuthEnabled=azimuth;
        motion=Build.VERSION.SDK_INT>=26?android.animation.ValueAnimator.areAnimatorsEnabled():
            android.provider.Settings.Global.getFloat(host.getContentResolver(),android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,1f)>0f;
        displayBold=font("Rajdhani-Bold.ttf",Typeface.create("sans-serif-condensed",Typeface.BOLD));
        displaySemi=font("Rajdhani-SemiBold.ttf",displayBold);
        bodyRegular=font("Inter-Regular.ttf",Typeface.DEFAULT);
        bodyBold=font("Inter-Bold.ttf",Typeface.DEFAULT_BOLD);
        setBackgroundColor(CyberHud.NAVY);
        camera=new TextureView(host);camera.setContentDescription("Kamera belakang langsung");
        if(worldSession!=null){
            try{scene=new ArCoreScene(host,worldSession,this::fallbackToCamera,motion);}
            catch(RuntimeException|LinkageError e){worldSession.close();scene=null;}
        }
        addView(scene==null?camera:scene,new LayoutParams(-1,-1));
        // Full-width edge fades preserve legibility. No rounded explanatory panels or compass widget.
        upperFade=new View(host);
        upperFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xb710151d,0x0010151d}));
        addView(upperFade,new LayoutParams(-1,dp(225),Gravity.TOP));
        lowerFade=new View(host);
        lowerFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,new int[]{0xc510151d,0x0010151d}));
        addView(lowerFade,new LayoutParams(-1,dp(145),Gravity.BOTTOM));
        overlay=new Overlay(host);overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(overlay,new LayoutParams(-1,-1));

        topHud=column();topHud.setGravity(Gravity.START);
        compassTape=new CompassTape(host);
        LinearLayout.LayoutParams compassParams=new LinearLayout.LayoutParams(-1,dp(36));compassParams.bottomMargin=dp(8);
        topHud.addView(compassTape,compassParams);
        compassTape.setVisibility(View.GONE);
        LinearLayout titleRow=new LinearLayout(host);titleRow.setOrientation(LinearLayout.HORIZONTAL);titleRow.setGravity(Gravity.CENTER_VERTICAL);
        title=label(practice?"SIMULASI · BUKAN NAVIGASI":"JALAN KAKI",13,WHITE,true);title.setTypeface(displaySemi);title.setLetterSpacing(.14f);
        titleRow.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        tracking=label("Menyiapkan AR",11,WHITE,true);tracking.setGravity(Gravity.END);tracking.setMaxLines(2);titleRow.addView(tracking);
        topHud.addView(titleRow);
        titleRow.setPadding(0,0,0,dp(4));
        quest=label("",15,MINT,true);quest.setTypeface(displaySemi);quest.setMaxLines(1);quest.setEllipsize(TextUtils.TruncateAt.END);
        quest.setVisibility(View.GONE);topHud.addView(quest);
        distance=label("—",CyberHud.distanceSize(getResources().getConfiguration().screenWidthDp),MINT,true);distance.setTypeface(displayBold);distance.setMaxLines(1);distance.setEllipsize(TextUtils.TruncateAt.END);topHud.addView(distance);
        instruction=label("Memeriksa posisi…",18,WHITE,true);
        instruction.setMaxLines(2);instruction.setEllipsize(TextUtils.TruncateAt.END);topHud.addView(instruction);
        LayoutParams top=new LayoutParams(-1,-2,Gravity.TOP);int margin=dp(CyberHud.margin(getResources().getConfiguration().screenWidthDp));top.setMargins(margin,dp(12),margin,0);addView(topHud,top);

        bottomHud=column();
        LinearLayout bottomRow=new LinearLayout(host);bottomRow.setOrientation(LinearLayout.HORIZONTAL);bottomRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout summary=column();
        remaining=label("Memeriksa rute…",16,WHITE,true);remaining.setMaxLines(2);summary.addView(remaining);
        status=label("Menyiapkan kamera…",11,MINT,true);status.setMaxLines(2);summary.addView(status);
        bottomRow.addView(summary,new LinearLayout.LayoutParams(0,-2,1));
        Button map=new Button(host);map.setText(practice?"Tutup":"Peta");map.setContentDescription(practice?"Kembali ke latihan":"Kembali ke peta");map.setAllCaps(false);map.setTextSize(13);
        map.setTypeface(bodyBold);map.setTextColor(MINT);map.setStateListAnimator(null);
        map.setBackground(new InsetDrawable(outlined(),dp(2),dp(5),dp(2),dp(5)));
        map.setMinHeight(dp(48));map.setMinimumHeight(dp(48));map.setMinWidth(dp(64));map.setMinimumWidth(dp(64));
        map.setPadding(dp(6),0,dp(6),0);map.setSingleLine(true);map.setOnClickListener(v->onMap.run());
        LinearLayout.LayoutParams m=new LinearLayout.LayoutParams(dp(68),dp(48));m.leftMargin=dp(10);bottomRow.addView(map,m);
        if(practice){
            practicePlay=new Button(host);practicePlay.setText("Putar");practicePlay.setAllCaps(false);practicePlay.setTextSize(13);
            practicePlay.setTypeface(bodyBold);practicePlay.setTextColor(MINT);practicePlay.setSingleLine(true);practicePlay.setPadding(dp(4),0,dp(4),0);
            practicePlay.setBackground(new InsetDrawable(outlined(),0,dp(5),0,dp(5)));
            LinearLayout.LayoutParams playParams=new LinearLayout.LayoutParams(dp(64),dp(48));playParams.leftMargin=dp(6);bottomRow.addView(practicePlay,playParams);
        }
        filterButton=new Button(host);filterButton.setText("Filter");filterButton.setTextSize(12);filterButton.setAllCaps(false);
        filterButton.setTypeface(bodyBold);filterButton.setTextColor(MINT);filterButton.setBackground(new InsetDrawable(outlined(),0,dp(5),0,dp(5)));
        filterButton.setPadding(dp(4),0,dp(4),0);filterButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(dp(62),dp(48));fp.leftMargin=dp(6);bottomRow.addView(filterButton,fp);
        filterButton.setOnClickListener(v->new android.app.AlertDialog.Builder(activity).setTitle("Filter POI").setSingleChoiceItems(SpatialHud.CATEGORIES,java.util.Arrays.asList(SpatialHud.CATEGORIES).indexOf(poiCategory),(dialog,index)->{
            poiCategory=SpatialHud.CATEGORIES[index];setSpatialPois(allPois);dialog.dismiss();
        }).setNegativeButton("Tutup",null).show());
        bottomHud.addView(bottomRow);
        caution=label(practice?"Panah ilustrasi · tidak terikat permukaan nyata.":"AR perkiraan · Perhatikan sekitar.",11,WHITE,false);bottomHud.addView(caution);
        questProgress=label("",10,MINT,true);questProgress.setVisibility(View.GONE);bottomHud.addView(questProgress);
        progressTrack=new View(host){
            final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c){
                paint.setColor(0x99798591);c.drawRoundRect(0,0,getWidth(),getHeight(),dp(2),dp(2),paint);
                paint.setColor(MINT);c.drawRoundRect(0,0,getWidth()*completion/100f,getHeight(),dp(2),dp(2),paint);
            }
        };
        progressTrack.setContentDescription("Progres perjalanan");progressTrack.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams=new LinearLayout.LayoutParams(-1,dp(3));progressParams.topMargin=dp(4);bottomHud.addView(progressTrack,progressParams);
        LayoutParams bottomParams=new LayoutParams(-1,-2,Gravity.BOTTOM);bottomParams.setMargins(margin,0,margin,dp(12));addView(bottomHud,bottomParams);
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
    private Typeface font(String name,Typeface fallback){
        try{return Typeface.createFromAsset(getContext().getAssets(),"fonts/"+name);}
        catch(RuntimeException e){return fallback;}
    }
    private TextView label(String s,int size,int color,boolean bold){
        TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(bold?bodyBold:bodyRegular);t.setIncludeFontPadding(false);
        t.setShadowLayer(dp(2f),0,dp(1f),0xa010151d);
        return t;
    }
    private GradientDrawable outlined(){
        GradientDrawable d=new GradientDrawable();d.setColor(CyberHud.NAVY);d.setCornerRadius(dp(8));
        d.setStroke(dp(1),MINT);return d;
    }
    /** Compass is driven only by a recent reliable sensor reading; never synthetic in navigation. */
    private final class CompassTape extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        CompassTape(Context c){super(c);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            if(!compassReady())return;
            double heading=ArMath.heading(rotation,declination);
            if(!Double.isFinite(heading))return;
            float half=Math.min(getWidth()*.5f,dp(208)),center=getWidth()*.5f,unit=(half-dp(12))/58f;
            if(unit<=0)return;
            c.save();c.clipRect(center-half,0,center+half,getHeight());
            paint.setTypeface(displaySemi);paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(dp(15));
            for(int bearing=0;bearing<360;bearing+=5){
                double delta=CyberHud.tickOffset(bearing,heading);if(Math.abs(delta)>58)continue;
                float x=center+(float)delta*unit;boolean cardinal=bearing%45==0;
                paint.setColor(cardinal?WHITE:0xffa6b3bd);paint.setStrokeWidth(dp(cardinal?1.2f:.7f));
                c.drawLine(x,dp(21),x,dp(cardinal?31:bearing%15==0?29:25),paint);
                if(cardinal)c.drawText(CyberHud.cardinal(bearing),x,dp(16),paint);
            }
            paint.setColor(MINT);paint.setStrokeWidth(dp(2));c.drawLine(center,dp(20),center,dp(34),paint);
            c.restore();
        }
    }
    void start(){
        if(running)return;running=true;
        if(!practice&&rotationSensor!=null)sensors.registerListener(this,rotationSensor,SensorManager.SENSOR_DELAY_GAME);
        else if(!practice)setStatus("Kompas tidak tersedia · gunakan peta",true);
        if(scene!=null){if(!scene.start())fallbackToCamera();}
        else if(camera.isAvailable())startCamera(camera.getWidth(),camera.getHeight());
        refresh.run();
    }
    void stop(){
        if(!running)return;running=false;main.removeCallbacks(refresh);feedback.stop();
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
            headingReady()&&getHeight()>=getWidth(),landmarkEnabled?landmarkPlace:null,arrived,spatialPois);
    }
    void update(Network.Route path,Location fix,double matched,double away,String next,String left,boolean unsafe,Network.Place destination,boolean reached){
        if(route!=path){lastManeuverAngle=Double.NaN;lastManeuverText="";sensorArrowsVisible=false;lastWaypoint=-1;lastFeedbackFix=-1;arrivalAnnounced=false;edgeDirection=0;lastTurnCue=-1;}
        landmarkPlace=destination;landmark=ArExperience.shortName(destination==null?"":destination.name);arrived=reached&&!unsafe&&DeviceCapabilities.realFix(fix,10,15_000_000_000L);
        route=path;position=fix==null?null:new Location(fix);progress=matched;offRoute=away;routeWarning=unsafe;warning=unsafe||!DeviceCapabilities.realFix(fix,30,15_000_000_000L);
        if(fix!=null){double alt=fix.hasAltitude()?fix.getAltitude():0;
            declination=new GeomagneticField((float)fix.getLatitude(),(float)fix.getLongitude(),(float)alt,System.currentTimeMillis()).getDeclination();}
        String[] lines=next.split("\n",2);
        Waypoint waypoint=nextWaypoint();
        boolean finalLeg=waypoint!=null&&waypoint.destination;
        distance.setVisibility(lines.length>1&&!arrived?View.VISIBLE:View.GONE);
        setTextWhenChanged(distance,lines.length>1?lines[0]:"");
        setTextWhenChanged(instruction,arrived?"Di sekitar tujuan":finalLeg&&!unsafe?"Menuju tujuan":lines.length>1?lines[1]:next);
        setTextWhenChanged(remaining,left.isEmpty()?"Memeriksa rute…":left);
        quest.setVisibility(landmark.isEmpty()?View.GONE:View.VISIBLE);
        setTextWhenChanged(quest,landmark);
        if(path!=null)updateQuest(SpatialHud.percent(matched,path.lengths[path.lengths.length-1],arrived),unsafe);
        if(!unsafe&&DeviceCapabilities.actualFix(fix,80,30_000_000_000L)&&path!=null&&waypoint!=null){
            Network.Step step=path.steps.get(path.nextStep(progress));
            lastManeuverAngle=waypoint.destination?Double.NaN:ArExperience.maneuverAngle(step.instruction);
            lastManeuverText=Double.isFinite(lastManeuverAngle)?step.instruction:"";
        }
        if(!Double.isFinite(lastManeuverAngle)&&unsafe&&lines.length>1&&path!=null&&!finalLeg){
            double previous=ArExperience.maneuverAngle(lines[1]);
            if(Double.isFinite(previous)){lastManeuverAngle=previous;lastManeuverText=lines[1];}
        }
        boolean fresh=!warning&&DeviceCapabilities.realFix(fix,15,15_000_000_000L)&&fix.hasAccuracy()&&fix.getAccuracy()>=0&&fix.getAccuracy()<=15
            &&away<=Math.max(12,fix.getAccuracy())&&SystemClock.elapsedRealtimeNanos()-fix.getElapsedRealtimeNanos()>=0
            &&SystemClock.elapsedRealtimeNanos()-fix.getElapsedRealtimeNanos()<15_000_000_000L;
        if(fresh&&fix.getElapsedRealtimeNanos()!=lastFeedbackFix){
            lastFeedbackFix=fix.getElapsedRealtimeNanos();
            double checkpoint=Math.floor(matched/10)*10;
            if(lastWaypoint>=0&&checkpoint>lastWaypoint&&checkpoint-lastWaypoint<=20&&hapticEnabled&&!arrived)
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            lastWaypoint=Math.max(checkpoint,lastWaypoint);
            if(waypoint!=null&&!waypoint.destination&&waypoint.at-matched<=25&&waypoint.at-matched>12
                &&waypoint.at!=lastTurnCue&&SystemClock.uptimeMillis()-lastCueAt>2200){
                int turn=ArExperience.turn(path.points,path.lengths,waypoint.at);
                if(turn!=0){lastTurnCue=waypoint.at;lastCueAt=SystemClock.uptimeMillis();
                    if(audioEnabled)feedback.play(turn,false);
                    if(hapticEnabled)performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
            }
        }else if(!fresh)lastWaypoint=-1;
        if(arrived&&!arrivalAnnounced){arrivalAnnounced=true;
            if(hapticEnabled)performHapticFeedback(Build.VERSION.SDK_INT>=30?HapticFeedbackConstants.CONFIRM:HapticFeedbackConstants.LONG_PRESS);
            if(audioEnabled)feedback.play(0,true);
        }
        feedScene();overlay.invalidate();
    }
    @Override public void onSensorChanged(SensorEvent event){
        if(!running||event.sensor.getType()!=Sensor.TYPE_ROTATION_VECTOR)return;
        SensorManager.getRotationMatrixFromVector(rotation,event.values);
        orientationReady=true;orientationAt=SystemClock.uptimeMillis();orientationReliable=event.accuracy>=SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM;long now=SystemClock.uptimeMillis();if(now-lastSensorFrame>=33){lastSensorFrame=now;feedScene();overlay.invalidate();compassTape.invalidate();}
    }
    @Override public void onAccuracyChanged(Sensor sensor,int accuracy){
        orientationReliable=accuracy>=SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM;feedScene();overlay.invalidate();
    }
    private void setStatus(String text,boolean caution){
        setStatus(text,caution,practice?"Latihan kamera":discovery?"AR sensor":caution?"Tracking terbatas":scene!=null?"Tracking ARCore":"AR sensor");
    }
    private void setStatus(String text,boolean caution,String quality){
        setTextWhenChanged(status,text);trackingCaution=caution;
        setTextWhenChanged(tracking,quality);
    }
    private SceneContrast sceneContrast(){return scene!=null?scene.contrast():sensorContrast;}
    private boolean darkInk(float left,float top,float right,float bottom){
        SceneContrast sample=sceneContrast();
        return sample!=null&&getWidth()>0&&getHeight()>0&&sample.darkInk(left/getWidth(),top/getHeight(),right/getWidth(),bottom/getHeight(),SystemClock.uptimeMillis());
    }
    private void updateSceneContrast(){
        if(scene==null&&previewReady&&camera.isAvailable()){
            Bitmap bitmap=null;
            try{
                bitmap=camera.getBitmap(SceneContrast.COLS,SceneContrast.ROWS);
                if(bitmap!=null){int[] pixels=new int[SceneContrast.COUNT];bitmap.getPixels(pixels,0,SceneContrast.COLS,0,0,SceneContrast.COLS,SceneContrast.ROWS);
                    float[] samples=new float[pixels.length];for(int i=0;i<samples.length;i++)samples[i]=SceneContrast.rgb(pixels[i]);
                    sensorContrast=new SceneContrast(samples,sensorContrast,SystemClock.uptimeMillis());}
            }catch(RuntimeException ignored){}finally{if(bitmap!=null)bitmap.recycle();}
        }
        SceneContrast sample=sceneContrast();
        if(sample!=null&&SystemClock.uptimeMillis()-sample.time<=1500){
            float upper=0,lower=0;int n=0;
            for(int col=0;col<SceneContrast.COLS;col++)for(int row=0;row<5;row++){
                upper+=sample.luma[row*SceneContrast.COLS+col];
                lower+=sample.luma[(SceneContrast.ROWS-1-row)*SceneContrast.COLS+col];n++;
            }
            applyEdgeFade(true,CyberHud.scrimAlpha(upper/n));applyEdgeFade(false,CyberHud.scrimAlpha(lower/n));
        }else{applyEdgeFade(true,CyberHud.scrimAlpha(.5f));applyEdgeFade(false,CyberHud.scrimAlpha(.6f));}
        int ink=trackingCaution?WARNING:MINT;
        if(tracking.getCurrentTextColor()!=ink)tracking.setTextColor(ink);if(status.getCurrentTextColor()!=ink)status.setTextColor(ink);
    }
    private void applyEdgeFade(boolean top,int alpha){
        if(Math.abs(alpha-(top?upperAlpha:lowerAlpha))<7)return;
        if(top)upperAlpha=alpha;else lowerAlpha=alpha;
        (top?upperFade:lowerFade).setBackground(new GradientDrawable(top?GradientDrawable.Orientation.TOP_BOTTOM:GradientDrawable.Orientation.BOTTOM_TOP,
            new int[]{(CyberHud.NAVY&0xffffff)|(alpha<<24),0x0010151d}));
    }
    private void updateQuest(int percent,boolean unsafe){
        questProgress.setVisibility(practice||unsafe||percent==100?View.VISIBLE:View.GONE);progressTrack.setVisibility(View.VISIBLE);String progressDescription="Progres perjalanan "+percent+" persen"+(unsafe?" · posisi belum pasti":"");
        if(!progressDescription.contentEquals(progressTrack.getContentDescription()))progressTrack.setContentDescription(progressDescription);
        if(completion!=percent){completion=percent;progressTrack.invalidate();}
        setTextWhenChanged(questProgress,practice?percent+"% simulasi":unsafe?"Progres terakhir · posisi belum pasti":percent==100?"Tujuan terkonfirmasi":percent+"% perjalanan");
    }
    void setSpatialPois(List<SpatialHud.Poi> pois){allPois=pois==null?Collections.emptyList():pois;spatialPois=SpatialHud.filter(allPois,poiCategory);feedScene();overlay.invalidate();}
    void setSpatialRefreshing(boolean refreshing){spatialRefreshing=refreshing;}
    void setExploreTarget(java.util.function.Consumer<SpatialHud.Poi> action){exploreTarget=action;}
    void setSpatialContext(List<SpatialHud.Poi> pois,SpatialHud.Area area,boolean refreshing){
        setSpatialPois(pois);spatialRefreshing=refreshing;
        if(discovery){quest.setVisibility(area==null?View.GONE:View.VISIBLE);setTextWhenChanged(quest,area==null?"":"Sekitar "+area.name);}
    }
    void enableDiscovery(){
        discovery=true;filterButton.setVisibility(View.VISIBLE);title.setText("EKSPLORASI AR");distance.setVisibility(View.GONE);
        instruction.setText("Temukan landmark sekitar");quest.setVisibility(View.GONE);
        remaining.setText("POI dari peta · bukan deteksi objek");
        caution.setText("© OpenStreetMap · Berhenti untuk melihat sekitar.");
    }
    void updateDiscovery(Location fix){
        if(!discovery)return;
        position=fix==null?null:new Location(fix);
        if(fix!=null)declination=new GeomagneticField((float)fix.getLatitude(),(float)fix.getLongitude(),fix.hasAltitude()?(float)fix.getAltitude():0,System.currentTimeMillis()).getDeclination();
        overlay.invalidate();
    }
    void updatePractice(String direction,double left,boolean done){
        if(!practice)return;
        practiceDone=done;
        String value=left>=1000?String.format(Locale.US,"%.1f km",left/1000):Math.round(left)+" m";
        setTextWhenChanged(distance,value);setTextWhenChanged(instruction,direction);setTextWhenChanged(remaining,done?"Latihan selesai":"Sisa simulasi "+value);
        overlay.invalidate();
    }
    void updatePracticeProgress(int percent){if(practice)updateQuest(percent,false);}
    void practicePlayback(Runnable action,boolean playing,boolean done){
        if(practicePlay==null)return;
        setTextWhenChanged(practicePlay,playing?"Jeda":"Putar");
        practicePlay.setEnabled(!done);practicePlay.setOnClickListener(v->action.run());
    }
    private static void setTextWhenChanged(TextView v,String text){if(!text.contentEquals(v.getText()))v.setText(text);}
    private String blocker(){
        if(!cameraProblem.isEmpty())return cameraProblem;
        if(!previewReady)return "Menunggu kamera…";
        if(!portrait)return "Pegang ponsel dalam posisi potret";
        if(rotationSensor==null)return "Kompas tidak tersedia · gunakan peta";
        if(position==null||!DeviceCapabilities.realFix(position,30,15_000_000_000L)||!position.hasAccuracy()||position.getAccuracy()>30||position.getAccuracy()<0
            ||SystemClock.elapsedRealtimeNanos()-position.getElapsedRealtimeNanos()<0||SystemClock.elapsedRealtimeNanos()-position.getElapsedRealtimeNanos()>15_000_000_000L)return "Lokasi AR belum akurat · gunakan peta";
        if(!headingReady())return "Kompas belum stabil · gunakan peta";
        if(discovery){if(!DeviceCapabilities.realFix(position,15,15_000_000_000L))return "Lokasi AR belum cukup akurat";return Double.isFinite(ArMath.heading(rotation,declination))?"":"Arahkan kamera ke depan";}
        if(route==null||warning||offRoute>Math.max(25,position.getAccuracy()*1.3))return "Posisi pada rute belum pasti · gunakan peta";
        if(!Double.isFinite(ArMath.heading(rotation,declination)))return "Angkat ponsel menghadap ke depan";
        return "";
    }
    private boolean headingReady(){
        return orientationReady&&orientationReliable&&orientationAt>=0&&SystemClock.uptimeMillis()-orientationAt<=3000;
    }
    private boolean compassReady(){return azimuthEnabled&&headingReady()&&DeviceCapabilities.actualFix(position,5000,120_000_000_000L)&&Double.isFinite(ArMath.heading(rotation,declination));}
    private boolean routeCurrent(){
        return !routeWarning&&route!=null&&!arrived&&DeviceCapabilities.actualFix(position,80,30_000_000_000L)
            &&Double.isFinite(offRoute)&&offRoute<=NavigationPolicy.threshold(true,position.getAccuracy());
    }
    private double approximateAngle(){
        if(!routeCurrent()||!headingReady()||getHeight()<getWidth())return Double.NaN;
        Waypoint next=nextWaypoint();if(next==null)return Double.NaN;
        return ArExperience.fallbackBearing(route.points,route.lengths,positionPoint(),progress,next.at,
            ArMath.heading(rotation,declination),position.getAccuracy(),offRoute);
    }
    private boolean cameraAvailable(){return scene!=null?scene.cameraReady():previewReady;}
    private boolean preciseVisible(){
        return scene!=null?!warning&&headingReady()&&DeviceCapabilities.realFix(position,15,15_000_000_000L)&&scene.groundVisible():blocker().isEmpty()&&sensorArrowsVisible;
    }
    private void refreshNavigationStatus(){
        if(arrived){setStatus("Di sekitar tujuan · periksa akses",false);return;}
        if(!cameraProblem.isEmpty()){setStatus(cameraProblem,true);return;}
        if(!cameraAvailable()){setStatus("Menunggu kamera…",true);return;}
        if(preciseVisible()){
            setStatus(scene!=null?scene.status():DeviceCapabilities.sourceName(position)+" ±"+Math.round(position.getAccuracy())+" m · AR sensor",false);
            setTextWhenChanged(caution,"AR perkiraan · Perhatikan sekitar.");return;
        }
        double angle=approximateAngle();
        if(Double.isFinite(angle)){
            setStatus(DeviceCapabilities.sourceName(position)+" ±"+Math.round(position.getAccuracy())+" m",true,"Arah perkiraan");
            setTextWhenChanged(caution,"Arah titik rute · bukan petunjuk permukaan.");
        }else if(Double.isFinite(lastManeuverAngle)){
            boolean current=routeCurrent();
            setStatus(current?"AR/kompas belum stabil · lihat peta":"Posisi belum pasti · gunakan peta",true,current?"Petunjuk rute":"Instruksi terakhir");
            setTextWhenChanged(caution,"Ikon belokan · bukan arah kamera.");
        }else{
            setStatus(scene!=null?scene.status():blocker().isEmpty()?"Panah tidak terlihat · gunakan peta":blocker(),true);
            setTextWhenChanged(caution,"AR perkiraan · Perhatikan sekitar.");
        }
    }
    private final Runnable refresh=new Runnable(){public void run(){
        if(!running)return;
        if(practice){
            setStatus(!cameraProblem.isEmpty()?cameraProblem:previewReady?"Kamera langsung · posisi simulasi":"Menunggu kamera…",true);
            updateSceneContrast();overlay.invalidate();main.postDelayed(this,300);return;
        }
        if(discovery){
            compassTape.setVisibility(compassReady()?View.VISIBLE:View.GONE);compassTape.invalidate();
            String why=blocker();setStatus(why.isEmpty()?"Eksplorasi · "+DeviceCapabilities.sourceName(position)+" ±"+Math.round(position.getAccuracy())+" m":why,!why.isEmpty());
            setTextWhenChanged(remaining,spatialRefreshing?"Memperbarui POI…":spatialPois.isEmpty()?"Belum ada POI peta":"POI peta · "+poiCategory);
            updateSceneContrast();overlay.invalidate();main.postDelayed(this,300);return;
        }
        feedScene();
        refreshNavigationStatus();
        boolean showCompass=compassReady();
        compassTape.setVisibility(showCompass?View.VISIBLE:View.GONE);compassTape.invalidate();
        boolean good=scene!=null?scene.locked():blocker().isEmpty();
        updateSceneContrast();
        double angle=arrived||!good?Double.NaN:scene!=null?scene.edgeAngle():targetAngle();
        int side=ArExperience.edge(angle,scene!=null?35:Math.max(26,hfov*.55),edgeDirection);
        if(preciseVisible()&&side!=0&&side!=edgeDirection&&SystemClock.uptimeMillis()-lastCueAt>2200){
            lastCueAt=SystemClock.uptimeMillis();
            if(audioEnabled)feedback.play(side,false);
            if(hapticEnabled)performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        edgeDirection=side;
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
        Network.Step step=route.steps.get(route.nextStep(progress));
        double at=route.lengths[step.index];
        return new Waypoint(at,total-at<6);
    }
    private RouteGeometry.Point positionPoint(){return new RouteGeometry.Point(position.getLatitude(),position.getLongitude());}
    private double targetAngle(){
        if(position==null||route==null)return Double.NaN;
        double heading=ArMath.heading(rotation,declination);
        return ArExperience.targetAngle(route.points,route.lengths,positionPoint(),progress,heading,position.getAccuracy());
    }
    private final class Overlay extends View{
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path=new Path();
        private final RectF landmarkHit=new RectF(),landmarkPin=new RectF();
        private final List<RectF> poiBounds=new ArrayList<>();
        private final List<String> poiNames=new ArrayList<>();
        private final List<Double> poiMetres=new ArrayList<>();
        private String touchedPoi;
        Overlay(Context context){super(context);}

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
        private boolean arrow(Canvas c,RouteGeometry.Point from,double at,float opacity,float pulse){
            RouteGeometry.Point centre=ArMath.at(route.points,route.lengths,at);
            double[] t=ArMath.tangent(route.points,route.lengths,at);
            double[][] shape={{0,1.2},{.82,.10},{.82,-.48},{0,.55},{-.82,-.48},{-.82,.10}};
            float[][] top=new float[shape.length][],base=new float[shape.length][];
            for(int i=0;i<shape.length;i++){
                double side=shape[i][0],forward=shape[i][1],e=t[0]*forward+t[1]*side,n=t[1]*forward-t[0]*side;
                base[i]=point(from,centre,e,n,-1.47);top[i]=point(from,centre,e,n,-1.33);
                if(base[i]==null||top[i]==null)return false;
            }
            polygon(c,base,Color.argb((int)(142*opacity),20,125,101),0,0);
            return polygon(c,top,Color.argb((int)(242*opacity),82,(int)(204+51*pulse),192),Color.argb((int)(180*opacity),178,255,220),dp(.9f));
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            landmarkHit.setEmpty();landmarkPin.setEmpty();poiBounds.clear();poiNames.clear();poiMetres.clear();if(!running)return;
            if(practice){
                if(!previewReady||practiceDone)return;
                float top=topHud.getBottom(),bottom=bottomHud.getTop();
                float available=Math.max(0,bottom-top);
                if(available<dp(48))return;
                p.setStyle(Paint.Style.FILL);
                for(int i=0;i<4;i++){
                    float z=i/3f,x=getWidth()*.5f,y=top+available*(.40f+.48f*z*z);
                    float w=dp(16+24*z),h=w*.42f;
                    float wave=motion?(float)(.5+.5*Math.sin(SystemClock.uptimeMillis()/420.0-i*.85)):1;
                    p.setColor(Color.argb((int)(160+75*wave),82,255,192));
                    Path chevron=new Path();chevron.moveTo(x-w,y+h);chevron.lineTo(x,y-h);chevron.lineTo(x+w,y+h);chevron.lineTo(x+w,y+h*.25f);chevron.lineTo(x,y-h*1.8f);chevron.lineTo(x-w,y+h*.25f);chevron.close();
                    canvas.drawPath(chevron,p);
                }
                return;
            }
            if(discovery){
                if(!blocker().isEmpty())return;
                drawSensorPois(canvas);drawMiniRoute(canvas);return;
            }
            if(scene!=null){
                if(!preciseVisible()&&!arrived){drawMiniRoute(canvas);drawFallback(canvas);return;}
                ArCoreScene.Marker[] markers=scene.markers();
                for(ArCoreScene.Marker marker:markers)if(marker.landmark)drawLandmark(canvas,marker.name,marker.x*getWidth(),marker.y*getHeight());
                for(ArCoreScene.Marker marker:markers)if(marker.poi)drawPoi(canvas,marker.name,marker.metres,marker.x*getWidth(),marker.y*getHeight());
                if(edgeDirection!=0&&!arrived)cue(canvas,edgeDirection);
                if(scene.locked())drawMiniRoute(canvas);
                postInvalidateDelayed(33);return;
            }
            sensorArrowsVisible=false;
            if(!blocker().isEmpty()){drawMiniRoute(canvas);drawFallback(canvas);return;}
            RouteGeometry.Point from=positionPoint();
            double total=route.lengths[route.lengths.length-1],look=Math.max(10,position.getAccuracy()+4);
            boolean anim=motion;long time=SystemClock.uptimeMillis();
            canvas.save();
            canvas.clipRect(0,topHud.getBottom()+dp(4),getWidth(),bottomHud.getTop()-dp(4));
            double first=ArExperience.first(progress,look,ArExperience.SENSOR_INTERVAL);
            for(int i=5;i>=0&&!arrived;i--){
                double at=first+i*ArExperience.SENSOR_INTERVAL;
                if(at>=total-1)continue;
                float opacity=ArExperience.opacity(at-progress,look,look+36);
                Waypoint next=nextWaypoint();if(next!=null&&SpatialHud.checkpoint(at,next.at,progress))opacity=Math.min(1,opacity*1.18f);
                if(opacity>.03f&&arrow(canvas,from,at,opacity,ArExperience.pulse(at,ArExperience.SENSOR_INTERVAL,time,anim,position.hasSpeed()?position.getSpeed():0)))sensorArrowsVisible=true;
            }
            if(landmarkEnabled&&landmarkPlace!=null&&!landmark.isEmpty()&&!arrived&&LandmarkMath.near(from,landmarkPlace.point,total-progress,position.getAccuracy())){
                RouteGeometry.Point poi=landmarkPlace.point;
                // Sensor fallback uses estimated camera height; no fabricated landmark elevation.
                ArMath.Projection q=ArMath.project(ArMath.east(from,poi),ArMath.north(from,poi),LandmarkMath.anchorHeight(landmarkPlace.heightMeters)-1.5,declination,rotation,hfov,vfov);
                if(LandmarkMath.inFrame(q.x,q.y,q.depth))drawLandmark(canvas,landmark,(float)((q.x+1)*getWidth()/2),(float)((q.y+1)*getHeight()/2));
            }
            drawSensorPois(canvas);
            if(sensorArrowsVisible&&edgeDirection!=0&&!arrived)cue(canvas,edgeDirection);
            canvas.restore();drawMiniRoute(canvas);
            if(!sensorArrowsVisible)drawFallback(canvas);
            if(anim)postInvalidateDelayed(33);
        }
        private void drawSensorPois(Canvas c){
            if(position==null||arrived||!DeviceCapabilities.realFix(position,15,15_000_000_000L))return;
            RouteGeometry.Point from=positionPoint();int shown=0;
            for(SpatialHud.Poi poi:spatialPois){
                if(!SpatialHud.eligible(from,poi.point,position.getAccuracy()))continue;
                ArMath.Projection q=ArMath.project(ArMath.east(from,poi.point),ArMath.north(from,poi.point),-1.5,declination,rotation,hfov,vfov);
                if(q.inFrame()&&drawPoi(c,poi.name,RouteGeometry.distance(from,poi.point),(float)((q.x+1)*getWidth()/2),(float)((q.y+1)*getHeight()/2))&&++shown>=SpatialHud.MAX_VISIBLE)break;
            }
        }
        private boolean drawPoi(Canvas c,String name,double metres,float x,float y){
            // Pin tip is geographic; hide if label collides instead of relocating the tip.
            if(name.isEmpty()||!Double.isFinite(metres)||x<dp(20)||x>getWidth()-dp(20)||y<topHud.getBottom()+dp(42)||y>bottomHud.getTop()-dp(12))return false;
            p.setTypeface(displaySemi);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(15));
            String label=android.text.TextUtils.ellipsize(name,new android.text.TextPaint(p),dp(120),TextUtils.TruncateAt.END).toString();
            float half=Math.max(dp(28),p.measureText(label)/2+dp(5));
            RectF bounds=new RectF(x-half,y-dp(39),x+half,y+dp(5));
            if(bounds.left<dp(5)||bounds.right>getWidth()-dp(5)||RectF.intersects(bounds,landmarkHit)||RectF.intersects(bounds,landmarkPin))return false;
            for(RectF old:poiBounds)if(RectF.intersects(bounds,old))return false;
            poiBounds.add(bounds);poiNames.add(name);poiMetres.add(metres);
            path.reset();path.moveTo(x-dp(7),y-dp(9));path.lineTo(x+dp(7),y-dp(9));path.lineTo(x,y);path.close();
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(4));p.setColor(0x6552ffc0);c.drawPath(path,p);
            p.setStrokeWidth(dp(1.3f));p.setColor(MINT);c.drawPath(path,p);
            p.setStyle(Paint.Style.FILL);p.setColor(MINT);boolean bright=darkInk(bounds.left,bounds.top,bounds.right,bounds.bottom);p.setShadowLayer(dp(bright?5:3.5f),0,0,bright?0xf010151d:0x9952ffc0);
            c.drawText(label,x,y-dp(23),p);p.setTextSize(dp(10));c.drawText(Math.round(metres)+" m",x,y-dp(12),p);p.clearShadowLayer();
            return true;
        }
        /** Heading-up vector tile roads and active route. No invented background geometry. */
        private void drawMiniRoute(Canvas c){
            if(!miniRoute||arrived||position==null||!headingReady()||!DeviceCapabilities.realFix(position,15,15_000_000_000L)||(!discovery&&routeWarning))return;
            double heading=ArMath.heading(rotation,declination);if(!Double.isFinite(heading))return;
            if(miniRoads.isEmpty()&&(discovery||route==null))return;
            float density=getResources().getDisplayMetrics().density;float r=dp(CyberHud.miniSize(getWidth()/density,(bottomHud.getTop()-topHud.getBottom())/density))/2f;
            if(r<dp(39))return;
            float x=getWidth()-r-dp(CyberHud.margin(getWidth()/density)),y=bottomHud.getTop()-r-dp(22);
            if(y-r<topHud.getBottom()+dp(10))return;
            RectF bounds=new RectF(x-r,y-r,x+r,y+r+dp(14));
            if(RectF.intersects(bounds,landmarkHit)||RectF.intersects(bounds,landmarkPin))return;
            for(RectF old:poiBounds)if(RectF.intersects(bounds,old))return;
            float l=x-r,t=y-r,b=y+r,rr=x+r,cut=dp(9);
            Path frame=new Path();frame.moveTo(l+cut,t);frame.lineTo(rr-cut,t);frame.lineTo(rr,t+cut);frame.lineTo(rr,b-cut);frame.lineTo(rr-cut,b);frame.lineTo(l+cut,b);frame.lineTo(l,b-cut);frame.lineTo(l,t+cut);frame.close();
            p.setStyle(Paint.Style.FILL);p.setColor(0xf210151d);c.drawPath(frame,p);
            c.save();c.clipPath(frame);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(.5f));p.setColor(0x253e5268);
            for(int i=-3;i<=3;i++){c.drawLine(l,y+i*r/3,rr,y+i*r/3,p);c.drawLine(x+i*r/3,t,x+i*r/3,b,p);}
            RouteGeometry.Point from=positionPoint();double rad=Math.toRadians(heading),scale=r/60.0;
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(dp(1.4f));p.setColor(CyberHud.STEEL);
            for(List<RouteGeometry.Point> road:miniRoads){Path line=new Path();boolean first=true;
                for(RouteGeometry.Point q:road){float[] xy=miniProject(from,q,rad,scale,x,y);if(first){line.moveTo(xy[0],xy[1]);first=false;}else line.lineTo(xy[0],xy[1]);}c.drawPath(line,p);}
            if(route!=null&&!discovery){
                double total=route.lengths[route.lengths.length-1];Path line=new Path();boolean first=true;
                for(double at=Math.max(0,progress-30);at<=Math.min(total,progress+75)+.1;at+=2){
                    float[] xy=miniProject(from,ArMath.at(route.points,route.lengths,at),rad,scale,x,y);if(first){line.moveTo(xy[0],xy[1]);first=false;}else line.lineTo(xy[0],xy[1]);}
                p.setColor(MINT);p.setStrokeWidth(dp(3));c.drawPath(line,p);
            }
            p.setStyle(Paint.Style.FILL);p.setColor(0x2452ffc0);
            Path cone=new Path();cone.moveTo(x,y);cone.lineTo(x-dp(22),y-dp(34));cone.lineTo(x+dp(22),y-dp(34));cone.close();c.drawPath(cone,p);
            p.setColor(MINT);
            Path player=new Path();player.moveTo(x,y-dp(7));player.lineTo(x+dp(5),y+dp(5));player.lineTo(x,y+dp(2));player.lineTo(x-dp(5),y+dp(5));player.close();c.drawPath(player,p);c.restore();
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(MINT);c.drawPath(frame,p);
            p.setStrokeWidth(dp(2));p.setColor(MINT);c.drawLine(l+cut,t,l+cut+dp(15),t,p);c.drawLine(rr-cut-dp(15),b,rr-cut,b,p);
            p.setStyle(Paint.Style.FILL);p.setTextSize(dp(9));p.setTextAlign(Paint.Align.CENTER);p.setColor(WHITE);p.setShadowLayer(dp(2),0,0,0xe0091323);
            c.drawText(miniRoads.isEmpty()?"SKEMA 60 m":"OSM · 60 m",x,y+r+dp(11),p);p.clearShadowLayer();
        }
        private float[] miniProject(RouteGeometry.Point from,RouteGeometry.Point q,double rad,double scale,float x,float y){
            double e=ArMath.east(from,q),n=ArMath.north(from,q);
            return new float[]{(float)(x+(e*Math.cos(rad)-n*Math.sin(rad))*scale),(float)(y-(e*Math.sin(rad)+n*Math.cos(rad))*scale)};
        }
        private boolean landmarkCollision(float x,float y){
            RectF rect=new RectF(x-dp(20),y-dp(25),x+dp(20),y+dp(16));
            for(RectF old:poiBounds)if(RectF.intersects(rect,old))return true;
            return RectF.intersects(landmarkHit,new RectF(x-dp(20),y-dp(25),x+dp(20),y+dp(16)))||
                RectF.intersects(landmarkPin,new RectF(x-dp(20),y-dp(25),x+dp(20),y+dp(16)));
        }
        private void drawLandmark(Canvas c,String name,float x,float y){
            if(name==null||name.isEmpty()||arrived||warning||position==null||landmarkPlace==null)return;
            double metres=RouteGeometry.distance(positionPoint(),landmarkPlace.point);
            if(route==null||!position.hasAccuracy()||!LandmarkMath.near(positionPoint(),landmarkPlace.point,
                route.lengths[route.lengths.length-1]-progress,position.getAccuracy()))return;
            float[] size=LandmarkMath.markerSize(metres,SystemClock.uptimeMillis(),motion);
            float half=dp(size[0]),height=dp(size[1]),top=topHud.getBottom()+dp(8),bottom=bottomHud.getTop()-dp(8);
            float fit=LandmarkMath.markerFit(x,y,getWidth(),top,bottom,half,height,dp(5));
            if(fit==0)return;
            half*=fit;height*=fit;
            // The tip is the world projection; never move it to make room for text.
            path.reset();path.moveTo(x-half,y-height);path.lineTo(x+half,y-height);path.lineTo(x,y);path.close();
            p.clearShadowLayer();p.setStrokeJoin(Paint.Join.ROUND);p.setStyle(Paint.Style.STROKE);
            p.setColor(0x1852ffc0);p.setStrokeWidth(dp(9));c.drawPath(path,p);
            p.setColor(0x3552ffc0);p.setStrokeWidth(dp(5));c.drawPath(path,p);
            p.setColor(0x6552ffc0);p.setStrokeWidth(dp(2.8f));c.drawPath(path,p);
            p.setStyle(Paint.Style.FILL);p.setColor(0x3852ffc0);c.drawPath(path,p);
            p.setStyle(Paint.Style.STROKE);p.setColor(MINT);p.setStrokeWidth(dp(1.4f));c.drawPath(path,p);
            p.setStyle(Paint.Style.FILL);p.setColor(MINT);c.drawCircle(x,y,dp(1.5f),p);
            // No card, leader line or duplicate distance. The label is optional if it cannot fit.
            p.setTypeface(displayBold);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(19));
            String label=android.text.TextUtils.ellipsize(name.toUpperCase(Locale.ROOT),new android.text.TextPaint(p),getWidth()-dp(32),android.text.TextUtils.TruncateAt.END).toString();
            float textWidth=p.measureText(label),textHeight=dp(20);
            float[] q=LandmarkMath.label(x,y-height-dp(3),textWidth,getWidth(),top,bottom,dp(10),textHeight);
            if(q!=null&&q[1]>y-height-dp(5))q=null;
            // If the label cannot fit above the triangle, use the space beneath its tip.
            if(q==null&&y+dp(23)<bottom){
                float tx=Math.max(dp(12)+textWidth/2,Math.min(getWidth()-dp(12)-textWidth/2,x));
                q=new float[]{tx,y+dp(21)};
            }
            if(q!=null){
                // Anchor name and triangle always use the same semantic neon. Soft dark halo, never black stroke.
                boolean bright=darkInk(q[0]-textWidth/2,q[1]-textHeight,q[0]+textWidth/2,q[1]+dp(3));
                p.setColor(MINT);
                p.setShadowLayer(dp(bright?6:3.5f),0,0,bright?0xf010151d:0x9952ffc0);
                c.drawText(label,q[0],q[1],p);p.clearShadowLayer();
                landmarkHit.set(q[0]-textWidth/2-dp(8),q[1]-dp(23),q[0]+textWidth/2+dp(8),q[1]+dp(8));
            }
            landmarkPin.set(x-Math.max(dp(24),half+dp(5)),y-height-dp(5),x+Math.max(dp(24),half+dp(5)),y+dp(10));
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent e){
            if(e.getActionMasked()==android.view.MotionEvent.ACTION_DOWN){
                touchedPoi=null;
                for(int i=0;i<poiBounds.size();i++)if(poiBounds.get(i).contains(e.getX(),e.getY())){touchedPoi=poiNames.get(i);return true;}
                return landmarkHit.contains(e.getX(),e.getY())||landmarkPin.contains(e.getX(),e.getY());
            }
            if(e.getActionMasked()==android.view.MotionEvent.ACTION_CANCEL){touchedPoi=null;return true;}
            if(e.getActionMasked()==android.view.MotionEvent.ACTION_UP&&touchedPoi!=null){
                String selected=touchedPoi;touchedPoi=null;
                for(int i=0;i<poiBounds.size();i++)if(selected.equals(poiNames.get(i))&&poiBounds.get(i).contains(e.getX(),e.getY())){
                    if(DeviceCapabilities.realFix(position,15,5_000_000_000L)&&position.hasSpeed()&&position.getSpeed()<=.7f){
                        android.app.AlertDialog.Builder dialog=new android.app.AlertDialog.Builder(activity).setTitle(selected).setMessage(Math.round(poiMetres.get(i))+" m secara garis lurus · titik dari data peta, bukan deteksi objek atau akses berjalan kaki.").setNegativeButton("Tutup",null);
                        if(discovery&&exploreTarget!=null)for(SpatialHud.Poi poi:spatialPois)if(selected.equals(poi.name)){
                            dialog.setPositiveButton("Jadikan tujuan",(d,w)->{if(DeviceCapabilities.realFix(position,15,5_000_000_000L)&&position.hasSpeed()&&position.getSpeed()<=.7f)exploreTarget.accept(poi);else Toast.makeText(activity,"Berhenti sejenak.",Toast.LENGTH_SHORT).show();});break;
                        }
                        dialog.show();
                    }
                    else Toast.makeText(activity,"Berhenti sejenak sebelum membuka detail.",Toast.LENGTH_SHORT).show();
                    break;
                }
                return true;
            }
            if(e.getActionMasked()==android.view.MotionEvent.ACTION_UP&&(landmarkHit.contains(e.getX(),e.getY())||landmarkPin.contains(e.getX(),e.getY()))){
                if(position!=null&&position.hasSpeed()&&position.getSpeed()<=.7f&&SystemClock.elapsedRealtimeNanos()-position.getElapsedRealtimeNanos()<5_000_000_000L&&!warning){
                    new android.app.AlertDialog.Builder(activity).setTitle(landmark).setMessage(remaining.getText()+"\nPosisi POI berdasarkan peta dan GPS. Tinggi bila tersedia merupakan estimasi peta. Periksa akses berjalan kaki.").setPositiveButton("Tutup",null).show();
                }else Toast.makeText(activity,"Berhenti sejenak sebelum membuka detail.",Toast.LENGTH_SHORT).show();
                return true;
            }return true;
        }
        private void drawFallback(Canvas c){
            if(arrived||!cameraAvailable()||!cameraProblem.isEmpty())return;
            double angle=approximateAngle();
            boolean bearing=Double.isFinite(angle);
            if(!bearing)angle=lastManeuverAngle;
            if(!Double.isFinite(angle))return;
            float top=topHud.getBottom()+dp(12),bottom=bottomHud.getTop()-dp(12),area=bottom-top;
            if(area<dp(110))return;
            float x=getWidth()*.5f,y=top+area*.47f,scale=Math.min(1,area/dp(190));
            c.save();c.translate(x,y);c.rotate((float)angle);c.scale(scale,scale);
            // Fixed HUD icon with shaft and outline; visually distinct from ground chevrons.
            path.reset();path.moveTo(0,-dp(38));path.lineTo(dp(22),-dp(10));path.lineTo(dp(9),-dp(10));
            path.lineTo(dp(9),dp(29));path.lineTo(-dp(9),dp(29));path.lineTo(-dp(9),-dp(10));path.lineTo(-dp(22),-dp(10));path.close();
            p.setStrokeJoin(Paint.Join.ROUND);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(WARNING);
            p.setShadowLayer(dp(6),0,0,0xee091422);c.drawPath(path,p);p.clearShadowLayer();
            p.setStyle(Paint.Style.FILL);p.setColor(0xb8ffd28c);c.drawPath(path,p);c.restore();
            p.setTextAlign(Paint.Align.CENTER);p.setTypeface(displayBold);p.setTextSize(dp(16));p.setColor(WARNING);
            p.setShadowLayer(dp(4),0,dp(1),0xee091422);
            String label=bearing?"ARAH PERKIRAAN":routeCurrent()?"BELOKAN BERIKUTNYA":"INSTRUKSI TERAKHIR";
            c.drawText(label.toUpperCase(Locale.ROOT),x,y+dp(58)*scale,p);
            p.setTypeface(bodyRegular);p.setTextSize(dp(11));
            String detail=bearing?"Lihat peta untuk jalur sebenarnya":lastManeuverText;
            detail=TextUtils.ellipsize(detail,new android.text.TextPaint(p),Math.max(dp(40),getWidth()-dp(36)),TextUtils.TruncateAt.END).toString();
            c.drawText(detail,x,y+dp(76)*scale,p);p.clearShadowLayer();
        }
        private void cue(Canvas c,int side){
            if(side==0)return;
            boolean left=side<0;
            float x=left?dp(20):getWidth()-dp(20),y=getHeight()*.53f;
            p.setStyle(Paint.Style.FILL);
            c.save();c.translate(x,y);c.rotate(left?-90:90);
            // Two compact chevrons, matching the AR ground markers, without a redundant text label.
            for(int i=0;i<2;i++){
                float shift=dp(i*11);
                path.reset();path.moveTo(0,-dp(9)+shift);path.lineTo(dp(9),shift);
                path.lineTo(dp(9),dp(5)+shift);path.lineTo(0,-dp(4)+shift);
                path.lineTo(-dp(9),dp(5)+shift);path.lineTo(-dp(9),shift);path.close();
                p.setColor(i==0?MINT:0x9955D4BE);c.drawPath(path,p);
            }
            c.restore();
        }
    }
}
