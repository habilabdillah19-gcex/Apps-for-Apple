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
    private static final String CAUTION="Posisi AR adalah perkiraan. Perhatikan jalan dan sekitar.";
    private static final int MINT=CyberHud.MINT, WHITE=CyberHud.WHITE, WARNING=CyberHud.AMBER;
    private final Activity activity;
    private final TextureView camera;
    /** Camera picture when Godot draws the 3D layer: Godot's surface can only lie above another surface. */
    private final SurfaceView lens;private int lensWidth,lensHeight;private boolean lensReady,sampling;
    private ArCoreScene scene;
    private final Overlay overlay;
    private final TextView instruction,distance,remaining,status,tracking,title,caution;
    private SceneContrast sensorContrast;
    private boolean trackingCaution=true;
    private final LinearLayout topHud,bottomHud,bottomRow,summary,actions,arrivalTop,arrivalBottom;
    private final Orb mapButton,continueButton,endButton;
    private final Radar radar;
    /** Cleared for good when Filament fails on this screen. */
    private boolean three;
    private Layer3D scene3d;
    private boolean godot;
    private final TextView arrivalName,arrivalDistance,arrivalTime;
    private int insetLeft,insetTop,insetRight,insetBottom;
    /** Compact while walking; the traveller can also ask for the compact view when standing still. */
    private boolean walking=false,compactUntilWalk=false;
    private Runnable finish,end;
    private final Typeface displayBold,displaySemi,bodyRegular,bodyBold;
    private final View upperFade,lowerFade;
    private final CompassTape compassTape;
    private final Aim aimView;private final AimGuide aim=new AimGuide();private String aimProblem="";private int aimKind;private RouteGeometry.Point nearestRoute;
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
    private String lastManeuverText="",turnText="",travelTime="";
    private long orientationAt=-1,turnedAt=-1000;private int turned;
    private String cameraProblem="";
    private final float[] rotation=new float[9],deviceRotation=new float[9];
    private Location position;
    private Network.Route route;
    private double progress,offRoute=Double.POSITIVE_INFINITY,declination;
    private double hfov=48,vfov=65,lensLong,lensShort,lensFocal;
    private android.util.Size buffer;private int sensorMounted=90,fittedRotation=-1;
    private final boolean practice;
    private final TextView quest,questProgress;
    private int completion=0;
    private boolean discovery=false;
    private List<SpatialHud.Poi> spatialPois=Collections.emptyList();
    private boolean miniRoute=false;
    private List<List<RouteGeometry.Point>> miniRoads=Collections.emptyList();
    void setMiniRoads(List<List<RouteGeometry.Point>> roads){miniRoads=roads==null?Collections.emptyList():roads;radar.invalidate();}
    void setMiniRoute(boolean enabled){miniRoute=enabled;radar.invalidate();}
    private boolean practiceDone;
    private Orb practicePlay,filterButton;
    private String poiCategory="Semua";private List<SpatialHud.Poi> allPois=Collections.emptyList();
    private boolean spatialRefreshing;private java.util.function.Consumer<SpatialHud.Poi> exploreTarget;

    ArNavigationView(Activity host,Runnable onMap,com.google.ar.core.Session worldSession,boolean audio,boolean haptic,boolean landmark,boolean azimuth){
        this(host,onMap,worldSession,audio,haptic,landmark,azimuth,false);
    }
    ArNavigationView(Activity host,Runnable onMap,com.google.ar.core.Session worldSession,boolean audio,boolean haptic,boolean landmark,boolean azimuth,boolean practice){
        super(host);this.practice=practice;activity=host;audioEnabled=audio;hapticEnabled=haptic;landmarkEnabled=landmark;azimuthEnabled=azimuth;
        motion=Build.VERSION.SDK_INT>=26?android.animation.ValueAnimator.areAnimatorsEnabled():
            android.provider.Settings.Global.getFloat(host.getContentResolver(),android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,1f)>0f;
        displayBold=Fonts.title(host);displaySemi=displayBold;bodyRegular=Fonts.body(host);bodyBold=Fonts.bold(host);
        setBackgroundColor(CyberHud.NAVY);
        camera=new TextureView(host);camera.setContentDescription("Kamera belakang langsung");
        if(worldSession!=null){
            try{scene=new ArCoreScene(host,worldSession,this::fallbackToCamera,motion);}
            catch(RuntimeException|LinkageError e){worldSession.close();scene=null;}
        }
        android.content.SharedPreferences prefs=host.getSharedPreferences("geoar",Context.MODE_PRIVATE);
        godot=!practice&&prefs.getBoolean("ar3d",true)&&GodotLink.available(host);
        three=godot||prefs.getBoolean("ar3d",true)&&Scene3D.supported(host,prefs);
        lens=godot?new SurfaceView(host):null;
        if(lens!=null)lens.setContentDescription("Kamera belakang langsung");
        addView(scene==null?preview():scene,new LayoutParams(-1,-1,Gravity.CENTER));
        if(three)addScene3d();
        // Soft edge fades keep the text readable over a bright street. There are no cards.
        upperFade=new View(host);
        upperFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xb710151d,0x0010151d}));
        addView(upperFade,new LayoutParams(-1,dp(170),Gravity.TOP));
        lowerFade=new View(host);
        lowerFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,new int[]{0xc510151d,0x0010151d}));
        addView(lowerFade,new LayoutParams(-1,dp(190),Gravity.BOTTOM));
        overlay=new Overlay(host);overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(overlay,new LayoutParams(-1,-1));

        topHud=column();topHud.setGravity(Gravity.CENTER_HORIZONTAL);
        title=label(practice?"SIMULASI · BUKAN NAVIGASI":"",13,WHITE,true);title.setGravity(Gravity.CENTER_HORIZONTAL);title.setVisibility(practice?View.VISIBLE:View.GONE);topHud.addView(title);
        compassTape=new CompassTape(host);
        topHud.addView(compassTape,new LinearLayout.LayoutParams(-1,dp(40)));compassTape.setVisibility(View.GONE);
        aimView=new Aim(host);aimView.setVisibility(View.GONE);
        instruction=label("Memeriksa posisi…",22,WHITE,true);instruction.setTypeface(displayBold);instruction.setGravity(Gravity.CENTER_HORIZONTAL);
        instruction.setMaxLines(2);instruction.setEllipsize(TextUtils.TruncateAt.END);instruction.setPadding(0,dp(6),0,0);topHud.addView(instruction);
        distance=label("—",34,MINT,true);distance.setTypeface(displayBold);distance.setGravity(Gravity.CENTER_HORIZONTAL);distance.setMaxLines(1);distance.setEllipsize(TextUtils.TruncateAt.END);distance.setPadding(0,dp(4),0,0);topHud.addView(distance);
        status=label("Menyiapkan kamera…",14,MINT,true);status.setGravity(Gravity.CENTER_HORIZONTAL);status.setMaxLines(2);status.setPadding(0,dp(6),0,0);topHud.addView(status);
        LinearLayout.LayoutParams aimed=new LinearLayout.LayoutParams(-1,dp(34));aimed.topMargin=dp(6);topHud.addView(aimView,aimed);
        addView(topHud,new LayoutParams(-1,-2,Gravity.TOP));
        // The shade always reaches below the last line, so that line stays readable over a bright sky.
        topHud.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int height=Math.max(dp(170),b+dp(56));android.view.ViewGroup.LayoutParams p=upperFade.getLayoutParams();
            if(p.height!=height){p.height=height;upperFade.post(()->upperFade.setLayoutParams(p));}
        });

        bottomHud=column();
        bottomRow=new LinearLayout(host);bottomRow.setOrientation(LinearLayout.HORIZONTAL);bottomRow.setGravity(Gravity.BOTTOM);
        radar=new Radar(host);bottomRow.addView(radar);
        summary=column();summary.setGravity(Gravity.CENTER_VERTICAL);
        remaining=label("Memeriksa rute…",25,WHITE,true);remaining.setTypeface(displayBold);remaining.setMaxLines(2);remaining.setEllipsize(TextUtils.TruncateAt.END);summary.addView(remaining);
        tracking=label("Menyiapkan AR",13,WHITE,true);tracking.setMaxLines(2);tracking.setPadding(0,dp(3),0,0);summary.addView(tracking);
        quest=label("",14,CyberHud.DESTINATION_LIGHT,true);quest.setTypeface(displayBold);quest.setMaxLines(1);quest.setEllipsize(TextUtils.TruncateAt.END);quest.setPadding(0,dp(3),0,0);
        quest.setVisibility(View.GONE);summary.addView(quest);
        questProgress=label("",12,MINT,true);questProgress.setPadding(0,dp(3),0,0);questProgress.setVisibility(View.GONE);summary.addView(questProgress);
        LinearLayout.LayoutParams text=new LinearLayout.LayoutParams(0,-2,1);text.leftMargin=dp(14);text.rightMargin=dp(8);bottomRow.addView(summary,text);
        actions=new LinearLayout(host);actions.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);bottomRow.addView(actions);
        mapButton=new Orb(host,practice?Orb.CLOSE:Orb.MAP,practice?"Tutup":"Peta",practice?"Kembali ke latihan":"Kembali ke peta");mapButton.setOnClickListener(v->onMap.run());
        endButton=new Orb(host,Orb.CLOSE,"Akhiri","Akhiri navigasi");
        endButton.setOnClickListener(v->new android.app.AlertDialog.Builder(activity).setMessage("Akhiri navigasi?").setPositiveButton("Akhiri",(d,w)->{if(end!=null)end.run();}).setNegativeButton("Lanjut",null).show());
        continueButton=new Orb(host,Orb.GO,"Lanjut","Lanjut jalan");continueButton.setOnClickListener(v->{compactUntilWalk=true;updateDetail();});
        filterButton=new Orb(host,Orb.FILTER,"Filter","Filter POI");filterButton.setOnClickListener(v->new android.app.AlertDialog.Builder(activity).setTitle("Filter POI").setSingleChoiceItems(SpatialHud.CATEGORIES,java.util.Arrays.asList(SpatialHud.CATEGORIES).indexOf(poiCategory),(dialog,index)->{
            poiCategory=SpatialHud.CATEGORIES[index];setSpatialPois(allPois);dialog.dismiss();
        }).setNegativeButton("Tutup",null).show());
        if(practice)practicePlay=new Orb(host,Orb.PLAY,"Putar",null);
        bottomHud.addView(bottomRow);
        caution=label(practice?"Panah ilustrasi · tidak terikat permukaan nyata.":CAUTION,12,WHITE,true);caution.setGravity(Gravity.CENTER_HORIZONTAL);caution.setPadding(0,dp(12),0,0);bottomHud.addView(caution);
        addView(bottomHud,new LayoutParams(-1,-2,Gravity.BOTTOM));

        arrivalTop=column();arrivalTop.setGravity(Gravity.CENTER_HORIZONTAL);arrivalTop.setVisibility(View.GONE);
        TextView reached=label("Sudah sampai",42,WHITE,true);reached.setTypeface(displayBold);reached.setGravity(Gravity.CENTER_HORIZONTAL);arrivalTop.addView(reached);
        arrivalName=label("",24,CyberHud.DESTINATION_LIGHT,true);arrivalName.setTypeface(displayBold);arrivalName.setGravity(Gravity.CENTER_HORIZONTAL);arrivalName.setMaxLines(2);arrivalName.setEllipsize(TextUtils.TruncateAt.END);arrivalName.setPadding(0,dp(4),0,0);arrivalTop.addView(arrivalName);
        addView(arrivalTop,new LayoutParams(-1,-2,Gravity.TOP));
        arrivalBottom=column();arrivalBottom.setVisibility(View.GONE);
        LinearLayout totals=new LinearLayout(host);
        arrivalDistance=label("",26,WHITE,true);arrivalTime=label("",26,WHITE,true);
        for(TextView value:new TextView[]{arrivalDistance,arrivalTime}){
            value.setTypeface(displayBold);value.setGravity(Gravity.CENTER_HORIZONTAL);LinearLayout cell=column();cell.setGravity(Gravity.CENTER_HORIZONTAL);cell.addView(value);
            TextView unit=label(value==arrivalDistance?"jarak jalan":"waktu tempuh",13,MINT,true);unit.setGravity(Gravity.CENTER_HORIZONTAL);unit.setPadding(0,dp(2),0,0);cell.addView(unit);
            totals.addView(cell,new LinearLayout.LayoutParams(0,-2,1));
        }
        arrivalBottom.addView(totals);
        LinearLayout leave=new LinearLayout(host);leave.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);leave.setPadding(0,dp(16),0,0);
        Orb seeMap=new Orb(host,Orb.MAP,"Peta","Kembali ke peta");seeMap.setOnClickListener(v->onMap.run());leave.addView(seeMap);
        Orb done=new Orb(host,Orb.DONE,"Selesai",null);done.setMain(true);done.setOnClickListener(v->{if(finish!=null)finish.run();else onMap.run();});
        LinearLayout.LayoutParams apart=new LinearLayout.LayoutParams(-2,-2);apart.leftMargin=dp(28);leave.addView(done,apart);
        arrivalBottom.addView(leave);
        TextView access=label("Titik tujuan dari peta. Periksa pintu masuk dan keadaan sekitar.",12,WHITE,true);access.setGravity(Gravity.CENTER_HORIZONTAL);access.setPadding(0,dp(12),0,0);arrivalBottom.addView(access);
        addView(arrivalBottom,new LayoutParams(-1,-2,Gravity.BOTTOM));
        arrange();
        pathInk=0xff000000|Ar3dPlan.CORE_RGB[Ar3dPlan.tint(host.getSharedPreferences("geoar",Context.MODE_PRIVATE).getString("pathColour","mint"))];
        sensors=(SensorManager)host.getSystemService(Context.SENSOR_SERVICE);
        rotationSensor=sensors==null?null:sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if(lens!=null)lens.getHolder().addCallback(new SurfaceHolder.Callback(){
            public void surfaceCreated(SurfaceHolder holder){}
            public void surfaceChanged(SurfaceHolder holder,int format,int w,int h){lensReady=true;lensWidth=w;lensHeight=h;if(running&&scene==null&&device==null)startCamera(getWidth(),getHeight());}
            public void surfaceDestroyed(SurfaceHolder holder){lensReady=false;closeCamera();}
        });
        else camera.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            public void onSurfaceTextureAvailable(SurfaceTexture texture,int w,int h){if(running&&scene==null)startCamera(w,h);}
            public void onSurfaceTextureSizeChanged(SurfaceTexture texture,int w,int h){if(running&&scene==null){closeCamera();startCamera(w,h);}}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture texture){closeCamera();return true;}
            public void onSurfaceTextureUpdated(SurfaceTexture texture){if(running&&session!=null)previewReady=true;}
        });
    }
    private View preview(){return lens!=null?lens:camera;}
    private boolean previewSurface(){return lens!=null?lensReady:camera.isAvailable();}
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        super.onSizeChanged(w,h,oldW,oldH);
        if(lens!=null&&oldW>0)main.post(()->{if(running&&scene==null){closeCamera();if(lensReady)startCamera(getWidth(),getHeight());}});
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    /** Letters and numbers over the camera have no outline: only a wide, faint shade that shows no edge. */
    private static final int SHADE=0x80080c12,SHADE_BRIGHT=0xb0080c12;
    private void shade(Paint p,boolean bright){p.setShadowLayer(dp(14),0,0,bright?SHADE_BRIGHT:SHADE);}
    private LinearLayout column(){LinearLayout v=new LinearLayout(activity);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private TextView label(String s,int size,int color,boolean bold){
        TextView t=new TextView(activity);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(bold?bodyBold:bodyRegular);t.setIncludeFontPadding(false);
        t.setShadowLayer(dp(14),0,0,SHADE);
        return t;
    }
    private boolean wide(){return ScreenLayout.sidePanel(getResources().getConfiguration().screenWidthDp,getResources().getConfiguration().screenHeightDp);}
    void setInsets(int left,int top,int right,int bottom){insetLeft=left;insetTop=top;insetRight=right;insetBottom=bottom;arrange();}
    void setFinish(Runnable action){finish=action;}
    /** Shows the end button. The confirmation is asked here. */
    void setEnd(Runnable action){end=action;updateDetail();}
    void setArrival(String metres,String time){
        setTextWhenChanged(arrivalDistance,metres);setTextWhenChanged(arrivalTime,time);((View)arrivalTime.getParent()).setVisibility(time.isEmpty()?View.INVISIBLE:View.VISIBLE);
    }
    /** Text and round buttons at the edges; the middle belongs to the street. */
    private void arrange(){
        unclip(this);
        boolean side=wide();float narrow=Math.min(getResources().getConfiguration().screenWidthDp,getResources().getConfiguration().screenHeightDp);
        int gap=dp(narrow>=600?24:16),ring=dp(narrow>=600?140:side?96:112);
        instruction.setTextSize(narrow>=600?26:side?19:22);
        radar.setLayoutParams(new LinearLayout.LayoutParams(ring,ring));
        LinearLayout.LayoutParams text=(LinearLayout.LayoutParams)summary.getLayoutParams();text.height=ring;summary.setLayoutParams(text);
        actions.setOrientation(side?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        topHud.setLayoutParams(edge(-1,-2,Gravity.TOP,gap));bottomHud.setLayoutParams(edge(-1,-2,Gravity.BOTTOM,gap));
        arrivalTop.setLayoutParams(edge(-1,-2,Gravity.TOP,gap));arrivalBottom.setLayoutParams(edge(-1,-2,Gravity.BOTTOM,gap));
        actions.removeAllViews();updateDetail();
    }
    /** The wide shade behind text may leave the text's own box; cut off there it would show a straight edge. */
    private static void unclip(ViewGroup group){
        group.setClipChildren(false);group.setClipToPadding(false);
        for(int i=0;i<group.getChildCount();i++)if(group.getChildAt(i) instanceof ViewGroup)unclip((ViewGroup)group.getChildAt(i));
    }
    private LayoutParams edge(int width,int height,int gravity,int gap){
        LayoutParams lp=new LayoutParams(width,height,gravity);lp.setMargins(gap+insetLeft,gap/2+insetTop,gap+insetRight,gap/2+insetBottom);return lp;
    }
    private static void detach(View v){if(v.getParent()!=null)((ViewGroup)v.getParent()).removeView(v);}
    @Override protected void onConfigurationChanged(android.content.res.Configuration changed){super.onConfigurationChanged(changed);arrange();overlay.invalidate();}
    private boolean compact(){return !practice&&!discovery&&!arrived&&(walking||compactUntilWalk);}
    /** Full controls when standing still. Uncertain position is always explained, also while walking. */
    private void updateDetail(){
        boolean compact=compact(),stopped=!compact&&!practice&&!discovery&&!arrived;
        setVisible(status,trackingCaution||discovery);int ink=trackingCaution&&!practice?CyberHud.AMBER_TEXT:MINT;if(status.getCurrentTextColor()!=ink)status.setTextColor(ink);
        setVisible(bottomHud,!arrived);setVisible(topHud,!arrived);setVisible(arrivalTop,arrived);setVisible(arrivalBottom,arrived);
        // Uncertain position: the map is the main button. Otherwise continuing is.
        boolean unsure=!practice&&!discovery&&trackingCaution;
        List<Orb> wanted=new ArrayList<>();
        if(practice){wanted.add(mapButton);wanted.add(practicePlay);}
        else{if(discovery)wanted.add(filterButton);if(stopped&&end!=null)wanted.add(endButton);wanted.add(mapButton);if(stopped&&!unsure)wanted.add(continueButton);}
        mapButton.setMain(unsure);continueButton.setMain(true);if(practicePlay!=null)practicePlay.setMain(true);
        boolean same=actions.getChildCount()==wanted.size();for(int i=0;same&&i<wanted.size();i++)same=actions.getChildAt(i)==wanted.get(i);
        if(same)return;
        actions.removeAllViews();boolean row=actions.getOrientation()==LinearLayout.HORIZONTAL;
        for(Orb orb:wanted){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);if(actions.getChildCount()>0){if(row)lp.leftMargin=dp(14);else lp.topMargin=dp(12);}actions.addView(orb,lp);}
    }
    private static void setVisible(View v,boolean visible){int state=visible?View.VISIBLE:View.GONE;if(v.getVisibility()!=state)v.setVisibility(state);}
    /** Compass is driven only by a recent reliable sensor reading; never synthetic in navigation. */
    private final class CompassTape extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        CompassTape(Context c){super(c);setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            if(!compassReady())return;
            double heading=ArMath.heading(rotation,declination);
            if(!Double.isFinite(heading))return;
            float half=Math.min(getWidth()*.5f,dp(330)),center=getWidth()*.5f,unit=half/54f;
            paint.setTextAlign(Paint.Align.CENTER);paint.setTypeface(displayBold);paint.setStrokeCap(Paint.Cap.ROUND);shade(paint,false);
            for(int bearing=0;bearing<360;bearing+=5){
                double delta=CyberHud.tickOffset(bearing,heading);if(Math.abs(delta)>52||Math.abs(delta)<8)continue;
                float x=center+(float)delta*unit;int alpha=(int)(255*Math.max(.25,1-Math.pow(Math.abs(delta)/52,2)*.75));
                if(bearing%45==0){paint.setStyle(Paint.Style.FILL);paint.setColor(WHITE);paint.setAlpha(alpha);paint.setTextSize(dp(17));c.drawText(CyberHud.arah(bearing),x,dp(19),paint);continue;}
                boolean strong=bearing%15==0;paint.setColor(WHITE);paint.setAlpha(strong?alpha:alpha*7/10);paint.setStrokeWidth(dp(strong?3:2.5f));
                c.drawLine(x,dp(strong?8:11),x,dp(strong?18:15),paint);
            }
            int ink=trackingCaution?WARNING:MINT;paint.setStyle(Paint.Style.FILL);paint.setColor(ink);paint.setTextSize(dp(21));
            c.drawText(Math.floorMod(Math.round(heading),360)+"°",center,dp(20),paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(3.5f));paint.setStrokeJoin(Paint.Join.ROUND);
            Path tick=new Path();tick.moveTo(center-dp(8),dp(32));tick.lineTo(center,dp(27));tick.lineTo(center+dp(8),dp(32));c.drawPath(tick,paint);paint.setStyle(Paint.Style.FILL);
            if(landmarkPlace!=null&&position!=null&&!discovery&&!trackingCaution){
                double delta=CyberHud.tickOffset(ArMath.bearing(positionPoint(),landmarkPlace.point),heading);
                if(Math.abs(delta)<=52){float x=center+(float)delta*unit;paint.setColor(WHITE);c.drawCircle(x,dp(30),dp(6.5f),paint);paint.setColor(CyberHud.DESTINATION);c.drawCircle(x,dp(30),dp(4.5f),paint);}
            }
            // The dot is the way to go: turn until it stands above the mark in the middle.
            double way=routeBearing();
            if(Double.isFinite(way)){
                double delta=Math.max(-52,Math.min(52,CyberHud.tickOffset(way,heading)));float x=center+(float)delta*unit;
                paint.setColor(WHITE);c.drawCircle(x,dp(30),dp(7),paint);paint.clearShadowLayer();paint.setColor(0xff0b7a5c);c.drawCircle(x,dp(30),dp(4.8f),paint);
            }
            paint.clearShadowLayer();
        }
    }
    /** One line that says whether the camera faces along the route. Chevrons run to the side to turn to. */
    private final class Aim extends View {
        private final android.text.TextPaint paint=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);private final Path mark=new Path();
        Aim(Context c){super(c);}
        @Override protected void onDraw(Canvas c){
            boolean known=aim.state()!=AimGuide.UNKNOWN,right=aim.state()==AimGuide.ALIGNED;String text=known?aim.text(aimKind):aimProblem;if(text.isEmpty())return;
            float icon=known?dp(30):0,gap=known?dp(10):0,middle=getHeight()/2f,room=getWidth()-2*(icon+gap);
            paint.setTypeface(displayBold);paint.setTextAlign(Paint.Align.CENTER);paint.setStyle(Paint.Style.FILL);paint.setTextSize(dp(known?20:16));
            float wide=paint.measureText(text);if(wide>room){paint.setTextSize(paint.getTextSize()*room/wide);wide=room;}
            boolean left=known&&!right&&aim.side()<0;float x=getWidth()/2f+(known?(left?1:-1)*(icon+gap)/2:0);if(right)x=getWidth()/2f+(icon+gap)/2;
            shade(paint,true);paint.setColor(!known?CyberHud.AMBER_TEXT:right?MINT:WHITE);
            c.drawText(text,x,middle-(paint.ascent()+paint.descent())/2,paint);
            if(!known){paint.clearShadowLayer();return;}
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeWidth(dp(3.5f));paint.setColor(MINT);
            if(right){
                float at=x-wide/2-gap-icon/2;mark.reset();mark.moveTo(at-dp(7),middle);mark.lineTo(at-dp(2),middle+dp(5.5f));mark.lineTo(at+dp(8),middle-dp(6));
                c.drawCircle(at,middle,dp(14),paint);c.drawPath(mark,paint);
            }else{
                int way=left?-1:1;float start=x+way*(wide/2+gap);double beat=motion?SystemClock.uptimeMillis()/700.0%1:1;
                for(int i=0;i<3;i++){
                    float at=start+way*dp(4+i*9);mark.reset();mark.moveTo(at,middle-dp(7));mark.lineTo(at+way*dp(6),middle);mark.lineTo(at,middle+dp(7));
                    paint.setAlpha(motion?(int)(90+165*Math.max(0,1-Math.abs(beat*3.6-.5-i))):255);c.drawPath(mark,paint);
                }
                if(motion)postInvalidateDelayed(50);
            }
            paint.setAlpha(255);paint.clearShadowLayer();
        }
    }
    /** Round button with its label below. The whole column is the touch target. */
    private final class Orb extends LinearLayout {
        static final int MAP=0,CLOSE=1,GO=2,DONE=3,PLAY=4,PAUSE=5,FILTER=6;
        private int icon;private boolean main;private final TextView text;private final View disc;
        Orb(Context c,int icon,String name,String description){
            super(c);this.icon=icon;setOrientation(VERTICAL);setGravity(Gravity.CENTER_HORIZONTAL);setClickable(true);setFocusable(true);setMinimumWidth(dp(64));setClipChildren(false);
            disc=new View(c){
                private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final Path path=new Path();
                @Override protected void onDraw(Canvas k){
                    float r=getWidth()/2f,edge=dp(main?0:1.3f);p.setStyle(Paint.Style.FILL);
                    p.setColor(main?MINT:0x7a0c121a);k.drawCircle(r,r,r-dp(3),p);
                    if(!main){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2.4f));p.setColor(0xbfa6ffe0);k.drawCircle(r,r,r-dp(3)-edge,p);}
                    if(Orb.this.isPressed()){p.setStyle(Paint.Style.FILL);p.setColor(0x40ffffff);k.drawCircle(r,r,r-dp(3),p);}
                    k.save();float unit=getWidth()*.44f/24;k.translate(r-12*unit,r-12*unit);k.scale(unit,unit);path.reset();
                    p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.4f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setColor(main?CyberHud.ON_MINT:WHITE);
                    switch(Orb.this.icon){
                        case MAP:path.moveTo(4,6.5f);path.lineTo(9,4.5f);path.lineTo(15,6.5f);path.lineTo(20,4.5f);path.lineTo(20,17.5f);path.lineTo(15,19.5f);path.lineTo(9,17.5f);path.lineTo(4,19.5f);path.close();path.moveTo(9,4.5f);path.lineTo(9,17.5f);path.moveTo(15,6.5f);path.lineTo(15,19.5f);break;
                        case CLOSE:path.moveTo(7,7);path.lineTo(17,17);path.moveTo(17,7);path.lineTo(7,17);break;
                        case GO:path.moveTo(7,12);path.lineTo(12,7);path.lineTo(17,12);path.moveTo(7,17);path.lineTo(12,12);path.lineTo(17,17);break;
                        case DONE:path.moveTo(5.5f,12.5f);path.lineTo(10,17);path.lineTo(18.5f,7.5f);break;
                        case PLAY:path.moveTo(9,6.5f);path.lineTo(17.5f,12);path.lineTo(9,17.5f);path.close();break;
                        case PAUSE:path.moveTo(9,7);path.lineTo(9,17);path.moveTo(15,7);path.lineTo(15,17);break;
                        default:path.moveTo(5,7);path.lineTo(19,7);path.moveTo(8,12);path.lineTo(16,12);path.moveTo(11,17);path.lineTo(13,17);
                    }
                    k.drawPath(path,p);k.restore();
                }
            };
            addView(disc,new LayoutParams(dp(60),dp(60)));
            text=label(name,13,WHITE,true);text.setPadding(0,dp(3),0,0);text.setGravity(Gravity.CENTER_HORIZONTAL);addView(text);
            if(description!=null)setContentDescription(description);
        }
        void setMain(boolean value){if(main==value)return;main=value;int size=dp(value?74:60);disc.setLayoutParams(new LayoutParams(size,size));disc.invalidate();}
        void show(int icon,String name){if(this.icon!=icon){this.icon=icon;disc.invalidate();}setTextWhenChanged(text,name);}
        @Override protected void drawableStateChanged(){super.drawableStateChanged();if(disc!=null)disc.invalidate();}
        @Override public void setEnabled(boolean enabled){super.setEnabled(enabled);setAlpha(enabled?1:.45f);}
        @Override public CharSequence getAccessibilityClassName(){return Button.class.getName();}
    }
    /** Heading-up roads and route around the traveller, inside the journey progress ring. Real map data only. */
    private final class Radar extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final Path clip=new Path(),line=new Path();
        Radar(Context c){super(c);}
        private boolean located(){return miniRoute&&position!=null&&!arrived&&headingReady()&&DeviceCapabilities.realFix(position,15,15_000_000_000L)&&(discovery||!routeWarning)&&Double.isFinite(ArMath.heading(rotation,declination))&&(!miniRoads.isEmpty()||!discovery&&route!=null);}
        @Override protected void onDraw(Canvas c){
            float x=getWidth()/2f,ring=x-dp(5),r=ring-dp(6);int ink=trackingCaution&&!practice?0xffffd98a:MINT;boolean located=located();
            p.setStyle(Paint.Style.FILL);p.setColor(0x8c0c121a);c.drawCircle(x,x,r,p);
            if(located){
                clip.reset();clip.addCircle(x,x,r,Path.Direction.CW);c.save();c.clipPath(clip);
                RouteGeometry.Point from=positionPoint();double rad=Math.toRadians(ArMath.heading(rotation,declination)),scale=r/60.0;
                p.setStyle(Paint.Style.STROKE);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(dp(2.6f));p.setColor(0x8ceaf4f2);
                for(List<RouteGeometry.Point> road:miniRoads){line.reset();boolean first=true;for(RouteGeometry.Point q:road){float[] a=project(from,q,rad,scale,x);if(first)line.moveTo(a[0],a[1]);else line.lineTo(a[0],a[1]);first=false;}c.drawPath(line,p);}
                if(route!=null&&!discovery){
                    double total=route.lengths[route.lengths.length-1];line.reset();boolean first=true;
                    for(double at=Math.max(0,progress);at<=Math.min(total,progress+75)+.1;at+=2){float[] a=project(from,ArMath.at(route.points,route.lengths,at),rad,scale,x);if(first)line.moveTo(a[0],a[1]);else line.lineTo(a[0],a[1]);first=false;}
                    p.setColor(pathInk);p.setStrokeWidth(dp(5));c.drawPath(line,p);
                }
                float around=Math.max(dp(10),(float)(position.getAccuracy()*scale));p.setStyle(Paint.Style.FILL);p.setColor(0x3852ffc0);c.drawCircle(x,x,around,p);
                c.restore();
                if(landmarkPlace!=null&&!discovery){
                    float[] a=project(from,landmarkPlace.point,rad,scale,x);double far=Math.hypot(a[0]-x,a[1]-x),limit=r-dp(7);if(far>limit){a[0]=(float)(x+(a[0]-x)*limit/far);a[1]=(float)(x+(a[1]-x)*limit/far);}
                    p.setColor(WHITE);c.drawCircle(a[0],a[1],dp(6.5f),p);p.setColor(CyberHud.DESTINATION);c.drawCircle(a[0],a[1],dp(4.8f),p);
                }
                line.reset();line.moveTo(x,x-dp(9));line.lineTo(x+dp(7),x+dp(7));line.lineTo(x,x+dp(3.5f));line.lineTo(x-dp(7),x+dp(7));line.close();
                p.setColor(WHITE);p.setStyle(Paint.Style.FILL_AND_STROKE);p.setStrokeWidth(dp(2));c.drawPath(line,p);
            }else if(!discovery){
                p.setTypeface(displayBold);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(24));p.setColor(ink);c.drawText(completion+"%",x,x+dp(9),p);
            }
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(dp(5));p.setColor(0x47eaf4f2);c.drawCircle(x,x,ring,p);
            if(completion>0&&!discovery){p.setColor(ink);c.drawArc(x-ring,x-ring,x+ring,x+ring,-90,3.6f*completion,false,p);}
        }
        private float[] project(RouteGeometry.Point from,RouteGeometry.Point q,double rad,double scale,float x){
            double e=ArMath.east(from,q),n=ArMath.north(from,q);
            return new float[]{(float)(x+(e*Math.cos(rad)-n*Math.sin(rad))*scale),(float)(x-(e*Math.sin(rad)+n*Math.cos(rad))*scale)};
        }
    }
    void start(){
        if(running)return;running=true;
        if(!practice&&rotationSensor!=null)sensors.registerListener(this,rotationSensor,SensorManager.SENSOR_DELAY_GAME);
        else if(!practice)setStatus("Kompas tidak tersedia · gunakan peta",true);
        if(scene!=null){if(!scene.start())fallbackToCamera();}
        else if(previewSurface())startCamera(preview().getWidth(),preview().getHeight());
        if(three&&scene3d==null)addScene3d();
        if(scene3d!=null&&!discovery)scene3d.start();
        refresh.run();
    }
    void stop(){
        if(!running)return;running=false;main.removeCallbacks(refresh);feedback.stop();
        if(scene3d!=null){Layer3D old=scene3d;scene3d=null;old.close();if(old instanceof View)removeView((View)old);}
        if(sensors!=null)sensors.unregisterListener(this);
        if(scene!=null){scene.stop();removeView(scene);scene=null;}
        closeCamera();
    }
    /** Godot could not start: Filament draws the same objects. */
    private void filament(){
        godot=false;scene3d=null;three=Scene3D.supported(activity,activity.getSharedPreferences("geoar",Context.MODE_PRIVATE));
        if(three){addScene3d();if(running)scene3d.start();}else if(scene!=null)scene.setExternal(false);
    }
    /** Filament could not start or stopped: the 2D drawing takes over. */
    private void flat(){three=false;if(scene3d==null)return;if(scene3d instanceof View)removeView((View)scene3d);scene3d=null;if(scene!=null)scene.setExternal(false);overlay.invalidate();}
    /** Directly above the camera picture, below the edge fades and all text. */
    private void addScene3d(){
        if(godot){scene3d=new GodotScene(activity,this::world,new GodotScene.Size(){public int width(){return getWidth();}public int height(){return getHeight();}},this::filament);return;}
        Scene3D made=new Scene3D(activity,activity.getSharedPreferences("geoar",Context.MODE_PRIVATE),this::world,this::flat);scene3d=made;addView(made,1,new LayoutParams(-1,-1));
    }
    private boolean deep(){return scene3d!=null&&scene3d.ready();}
    private void fallbackToCamera(){
        if(!running||scene==null)return;
        ArCoreScene previous=scene;scene=null;previous.stop();removeView(previous);
        addView(preview(),0,new LayoutParams(-1,-1,Gravity.CENTER));
        if(previewSurface()&&device==null)startCamera(preview().getWidth(),preview().getHeight());
        setStatus("ARCore tidak tersedia · AR sensor",true);
    }
    private void feedScene(){
        if(scene!=null)scene.setExternal(deep());
        if(scene!=null)scene.feed(route,position,progress,offRoute,ArMath.heading(rotation,declination),warning,
            headingReady(),landmarkEnabled?landmarkPlace:null,arrived,spatialPois);
    }
    void update(Network.Route path,Location fix,double matched,double away,String next,String left,boolean unsafe,Network.Place destination,boolean reached){
        if(route!=path){lastManeuverAngle=Double.NaN;lastManeuverText="";sensorArrowsVisible=false;lastWaypoint=-1;lastFeedbackFix=-1;arrivalAnnounced=false;edgeDirection=0;lastTurnCue=-1;}
        landmarkPlace=destination;landmark=ArExperience.shortName(destination==null?"":destination.name);arrived=reached&&!unsafe&&DeviceCapabilities.realFix(fix,10,15_000_000_000L);
        route=path;position=fix==null?null:new Location(fix);progress=matched;offRoute=away;routeWarning=unsafe;
        nearestRoute=path!=null&&fix!=null&&(unsafe||!(away<=NavigationPolicy.threshold(true,fix.getAccuracy())))?AimGuide.nearest(path.points,path.lengths,positionPoint(),matched):null;
        warning=unsafe||!DeviceCapabilities.realFix(fix,30,15_000_000_000L);
        if(fix!=null){double alt=fix.hasAltitude()?fix.getAltitude():0;
            declination=new GeomagneticField((float)fix.getLatitude(),(float)fix.getLongitude(),(float)alt,System.currentTimeMillis()).getDeclination();}
        String[] lines=next.split("\n",2);
        Waypoint waypoint=nextWaypoint();
        boolean finalLeg=waypoint!=null&&waypoint.destination;
        turnText=lines.length>1?lines[0]:"";setTextWhenChanged(distance,turnText);showDistance();
        setTextWhenChanged(instruction,arrived?"Di sekitar tujuan":finalLeg&&!unsafe?"Menuju tujuan":lines.length>1?lines[1]:next);
        String[] parts=left.split(" · ",2);
        setTextWhenChanged(remaining,left.isEmpty()?"Memeriksa rute…":parts[0].startsWith("Sisa ")?parts[0].substring(5)+" lagi":parts[0]);travelTime=parts.length>1&&!left.isEmpty()?parts[1]:"";
        quest.setVisibility(landmark.isEmpty()?View.GONE:View.VISIBLE);
        setTextWhenChanged(quest,landmark);setTextWhenChanged(arrivalName,landmark.isEmpty()?"Tujuan":landmark);
        walking=CyberHud.walking(walking,fix!=null&&fix.hasSpeed()&&DeviceCapabilities.actualFix(fix,80,15_000_000_000L),fix==null?0:fix.getSpeed());
        if(walking)compactUntilWalk=false;
        updateDetail();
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
        // Some sensors send far more than was asked for. More than a hundred a second only keeps the camera and the buttons waiting.
        long at=SystemClock.uptimeMillis();if(orientationReady&&at-orientationAt<10)return;
        if(at-turnedAt>200){turnedAt=at;turned=displayRotation();}
        SensorManager.getRotationMatrixFromVector(deviceRotation,event.values);
        ScreenLayout.toScreen(deviceRotation,turned,rotation);
        orientationReady=true;orientationAt=SystemClock.uptimeMillis();orientationReliable=event.accuracy>=SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM;long now=SystemClock.uptimeMillis();if(now-lastSensorFrame>=33){lastSensorFrame=now;feedScene();overlay.invalidate();compassTape.invalidate();radar.invalidate();updateAim();}
    }
    @Override public void onAccuracyChanged(Sensor sensor,int accuracy){
        orientationReliable=accuracy>=SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM;feedScene();overlay.invalidate();
    }
    private void setStatus(String text,boolean caution){
        setStatus(text,caution,practice?"Latihan kamera":discovery?"AR sensor":caution?"Tracking terbatas":scene!=null?"Tracking ARCore":"AR sensor");
    }
    /** Way the camera looks, in degrees from true north, or NaN when the compass is not reliable. */
    double headingNow(){return headingReady()?ArMath.heading(rotation,declination):Double.NaN;}
    /** Steps between two location readings. Only the arrows move; text waits for the reading. */
    void advance(double matched){if(Double.isFinite(matched)&&matched>progress&&!arrived&&!warning)progress=matched;}
    private int pathShade(double alpha,float light){return Color.argb((int)alpha,(int)(Color.red(pathInk)*light),(int)(Color.green(pathInk)*light),(int)(Color.blue(pathInk)*light));}
    private int displayRotation(){return activity.getWindowManager().getDefaultDisplay().getRotation();}
    private void setStatus(String text,boolean caution,String quality){
        setTextWhenChanged(status,text);trackingCaution=caution;
        String accuracy=!practice&&DeviceCapabilities.actualFix(position,80,30_000_000_000L)?"GPS ±"+Math.round(position.getAccuracy())+" m":quality;
        setTextWhenChanged(tracking,(travelTime.isEmpty()?accuracy:travelTime+" · "+accuracy).replace("GPS ±","GPS\u00a0±").replace(" m","\u00a0m"));updateDetail();
    }
    private SceneContrast sceneContrast(){return scene!=null?scene.contrast():sensorContrast;}
    private boolean darkInk(float left,float top,float right,float bottom){
        SceneContrast sample=sceneContrast();
        return sample!=null&&getWidth()>0&&getHeight()>0&&sample.darkInk(left/getWidth(),top/getHeight(),right/getWidth(),bottom/getHeight(),SystemClock.uptimeMillis());
    }
    private void contrast(Bitmap bitmap){
        int[] pixels=new int[SceneContrast.COUNT];bitmap.getPixels(pixels,0,SceneContrast.COLS,0,0,SceneContrast.COLS,SceneContrast.ROWS);
        float[] samples=new float[pixels.length];for(int i=0;i<samples.length;i++)samples[i]=SceneContrast.rgb(pixels[i]);
        sensorContrast=new SceneContrast(samples,sensorContrast,SystemClock.uptimeMillis());
    }
    /** The picture of a SurfaceView is copied by the graphics chip and arrives a moment later. */
    private void sampleLens(){
        if(sampling||!lensReady)return;sampling=true;
        final Bitmap bitmap=Bitmap.createBitmap(SceneContrast.COLS,SceneContrast.ROWS,Bitmap.Config.ARGB_8888);
        try{PixelCopy.request(lens,bitmap,result->{sampling=false;if(running&&result==PixelCopy.SUCCESS)contrast(bitmap);bitmap.recycle();},main);}
        catch(IllegalArgumentException e){sampling=false;bitmap.recycle();}
    }
    private void updateSceneContrast(){
        if(scene==null&&previewReady&&lens!=null)sampleLens();
        else if(scene==null&&previewReady&&camera.isAvailable()){
            Bitmap bitmap=null;
            try{
                bitmap=camera.getBitmap(SceneContrast.COLS,SceneContrast.ROWS);
                if(bitmap!=null)contrast(bitmap);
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
    }
    private void applyEdgeFade(boolean top,int alpha){
        if(Math.abs(alpha-(top?upperAlpha:lowerAlpha))<7)return;
        if(top)upperAlpha=alpha;else lowerAlpha=alpha;
        (top?upperFade:lowerFade).setBackground(new GradientDrawable(top?GradientDrawable.Orientation.TOP_BOTTOM:GradientDrawable.Orientation.BOTTOM_TOP,
            top?new int[]{(CyberHud.NAVY&0xffffff)|(alpha<<24),(CyberHud.NAVY&0xffffff)|(alpha*4/5<<24),0x0010151d}:new int[]{(CyberHud.NAVY&0xffffff)|(alpha<<24),0x0010151d}));
    }
    private void updateQuest(int percent,boolean unsafe){
        questProgress.setVisibility(practice?View.VISIBLE:View.GONE);setTextWhenChanged(questProgress,percent+"% simulasi");
        String description="Radar jalan. Progres perjalanan "+percent+" persen"+(unsafe?" · posisi belum pasti":"");
        if(!description.contentEquals(String.valueOf(radar.getContentDescription())))radar.setContentDescription(description);
        if(completion!=percent){completion=percent;radar.invalidate();}
    }
    void setSpatialPois(List<SpatialHud.Poi> pois){allPois=pois==null?Collections.emptyList():pois;spatialPois=SpatialHud.filter(allPois,poiCategory);feedScene();overlay.invalidate();}
    void setSpatialRefreshing(boolean refreshing){spatialRefreshing=refreshing;}
    void setExploreTarget(java.util.function.Consumer<SpatialHud.Poi> action){exploreTarget=action;}
    void setSpatialContext(List<SpatialHud.Poi> pois,SpatialHud.Area area,boolean refreshing){
        setSpatialPois(pois);spatialRefreshing=refreshing;
        if(discovery){quest.setVisibility(area==null?View.GONE:View.VISIBLE);setTextWhenChanged(quest,area==null?"":"Sekitar "+area.name);}
    }
    void enableDiscovery(){
        discovery=true;title.setText("Eksplorasi AR");title.setVisibility(View.VISIBLE);distance.setVisibility(View.GONE);
        instruction.setText("Temukan landmark sekitar");quest.setVisibility(View.GONE);
        remaining.setText("POI dari peta");
        remaining.setTextSize(17);caution.setText("Titik dari peta © OpenStreetMap, bukan deteksi objek. Berhenti untuk melihat.");updateDetail();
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
        turnText=value;setTextWhenChanged(distance,value);showDistance();setTextWhenChanged(instruction,direction);setTextWhenChanged(remaining,done?"Latihan selesai":value+" lagi");
        overlay.invalidate();
    }
    void updatePracticeProgress(int percent){if(practice)updateQuest(percent,false);}
    void practicePlayback(Runnable action,boolean playing,boolean done){
        if(practicePlay==null)return;
        practicePlay.show(playing?Orb.PAUSE:Orb.PLAY,playing?"Jeda":"Putar");
        practicePlay.setEnabled(!done);practicePlay.setOnClickListener(v->action.run());
    }
    private static void setTextWhenChanged(TextView v,String text){if(!text.contentEquals(v.getText()))v.setText(text);}
    /** The distance stands in the street next to the turn sign. The text line is for when it does not. */
    private void showDistance(){setVisible(distance,!turnText.isEmpty()&&!arrived&&!discovery&&!(deep()&&distanceInWorld));}
    private String blocker(){
        if(!cameraProblem.isEmpty())return cameraProblem;
        if(!previewReady)return "Menunggu kamera…";
        if(rotationSensor==null)return "Kompas tidak tersedia · gunakan peta";
        if(position==null||!DeviceCapabilities.realFix(position,30,15_000_000_000L)||!position.hasAccuracy()||position.getAccuracy()>30||position.getAccuracy()<0
            ||SystemClock.elapsedRealtimeNanos()-position.getElapsedRealtimeNanos()<0||SystemClock.elapsedRealtimeNanos()-position.getElapsedRealtimeNanos()>15_000_000_000L)return "Lokasi AR belum akurat · gunakan peta";
        if(!headingReady())return "Kompas belum stabil · gunakan peta";
        if(discovery){if(!DeviceCapabilities.realFix(position,15,15_000_000_000L))return "Lokasi AR belum cukup akurat";return Double.isFinite(ArMath.heading(rotation,declination))?"":"Arahkan kamera ke depan";}
        if(route==null||warning||offRoute>Math.max(25,position.getAccuracy()*1.3))return "Posisi pada rute belum pasti · gunakan peta";
        if(!Double.isFinite(ArMath.heading(rotation,declination)))return "Angkat perangkat menghadap ke depan";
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
    /** Compass direction to go: along the route, back to it, or straight to the destination. NaN when none can be trusted. */
    private double routeBearing(){
        aimKind=AimGuide.NOWHERE;
        if(practice||discovery||arrived||route==null||!DeviceCapabilities.actualFix(position,5000,120_000_000_000L))return Double.NaN;
        RouteGeometry.Point here=positionPoint(),goal=landmarkPlace==null?null:landmarkPlace.point;
        aimKind=AimGuide.kind(DeviceCapabilities.actualFix(position,80,120_000_000_000L),position.getAccuracy(),
            !routeWarning&&offRoute<=NavigationPolicy.threshold(true,position.getAccuracy()),
            nearestRoute==null?Double.NaN:RouteGeometry.distance(here,nearestRoute),goal==null?Double.NaN:RouteGeometry.distance(here,goal));
        if(aimKind==AimGuide.NOWHERE)return Double.NaN;
        if(aimKind!=AimGuide.ROUTE)return ArMath.bearing(here,aimKind==AimGuide.RETURN?nearestRoute:goal);
        Waypoint next=nextWaypoint();
        return AimGuide.routeBearing(route.points,route.lengths,progress,next==null?Double.NaN:next.at,position.getAccuracy());
    }
    private double aimAngle(){
        double bearing=routeBearing(),heading=headingNow();
        return Double.isFinite(bearing)&&Double.isFinite(heading)?ArMath.wrap(bearing-heading):Double.NaN;
    }
    private void updateAim(){
        boolean right=aim.update(aimAngle());
        if(right&&hapticEnabled)performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        aimProblem="";
        if(aim.state()==AimGuide.UNKNOWN&&Double.isFinite(routeBearing())&&orientationReady&&SystemClock.uptimeMillis()-orientationAt<=3000)
            aimProblem=!orientationReliable?"Kompas belum tepat · gerakkan membentuk angka 8":"Angkat kamera menghadap ke depan";
        String text=aim.state()==AimGuide.UNKNOWN?aimProblem:aim.text(aimKind);
        setVisible(aimView,!text.isEmpty());
        if(!text.contentEquals(String.valueOf(aimView.getContentDescription())))aimView.setContentDescription(text);
        aimView.invalidate();
    }
    /** Facing along the route: the big sign may show the next turn again instead of the way to turn the camera. */
    private boolean turnWhenAimed(){return aimKind==AimGuide.ROUTE&&aim.state()==AimGuide.ALIGNED&&Double.isFinite(lastManeuverAngle)&&!turnText.isEmpty()&&routeCurrent();}
    private double approximateAngle(){
        double aimed=aimAngle();if(Double.isFinite(aimed))return aimed;
        if(!routeCurrent()||!headingReady())return Double.NaN;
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
            setTextWhenChanged(caution,CAUTION);return;
        }
        double angle=approximateAngle();
        if(Double.isFinite(angle)){
            setStatus(DeviceCapabilities.sourceName(position)+" ±"+Math.round(position.getAccuracy())+" m",true,"Arah perkiraan");
            setTextWhenChanged(caution,deep()?CAUTION:"Arah titik rute · bukan petunjuk permukaan.");
        }else if(Double.isFinite(lastManeuverAngle)){
            boolean current=routeCurrent();
            setStatus(current?"AR/kompas belum stabil · lihat peta":"Posisi belum pasti · gunakan peta",true,current?"Petunjuk rute":"Instruksi terakhir");
            setTextWhenChanged(caution,deep()?CAUTION:"Ikon belokan · bukan arah kamera.");
        }else{
            setStatus(scene!=null?scene.status():blocker().isEmpty()?"Panah tidak terlihat · gunakan peta":blocker(),true);
            setTextWhenChanged(caution,CAUTION);
        }
    }
    private final Runnable refresh=new Runnable(){public void run(){
        if(!running)return;
        // A half turn (landscape to reverse landscape) changes neither the window size nor the configuration.
        if(scene==null&&previewReady&&fittedRotation!=displayRotation())fitCamera(getWidth(),getHeight());
        if(practice){
            setStatus(!cameraProblem.isEmpty()?cameraProblem:previewReady?"Kamera langsung · posisi simulasi":"Menunggu kamera…",true);
            updateSceneContrast();showDistance();overlay.invalidate();main.postDelayed(this,300);return;
        }
        if(discovery){
            compassTape.setVisibility(compassReady()?View.VISIBLE:View.GONE);compassTape.invalidate();
            String why=blocker();setStatus(why.isEmpty()?"Eksplorasi · "+DeviceCapabilities.sourceName(position)+" ±"+Math.round(position.getAccuracy())+" m":why,!why.isEmpty());
            setTextWhenChanged(remaining,spatialRefreshing?"Memperbarui POI…":spatialPois.isEmpty()?"Belum ada POI peta":"POI peta · "+poiCategory);
            updateSceneContrast();overlay.invalidate();main.postDelayed(this,300);return;
        }
        feedScene();showDistance();
        refreshNavigationStatus();
        boolean showCompass=compassReady();
        compassTape.setVisibility(showCompass?View.VISIBLE:View.GONE);compassTape.invalidate();radar.invalidate();updateAim();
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
    /** Fits the preview with a centre crop, for any mounting and any screen rotation, rather than stretching. */
    private void fitCamera(int w,int h){
        if(buffer==null||w<1||h<1)return;
        fittedRotation=displayRotation();
        ScreenLayout.CameraFit fit=new ScreenLayout.CameraFit(w,h,buffer.getWidth(),buffer.getHeight(),sensorMounted,fittedRotation);
        if(lens!=null){
            // The system already turns the picture upright. Only its size decides the centre crop.
            LayoutParams p=(LayoutParams)lens.getLayoutParams();int width=(int)Math.round(w*fit.cropX),height=(int)Math.round(h*fit.cropY);
            if(p.width!=width||p.height!=height){p.width=width;p.height=height;p.leftMargin=p.rightMargin=-(width-w);p.topMargin=p.bottomMargin=-(height-h);lens.setLayoutParams(p);}
        }else{Matrix transform=new Matrix();transform.setScale(fit.scaleX,fit.scaleY,w/2f,h/2f);transform.postRotate(fit.degrees,w/2f,h/2f);camera.setTransform(transform);}
        // FOV remains approximate because the preview can be cropped by the HAL.
        if(lensFocal>0){hfov=fit.horizontalFov(lensLong,lensShort,lensFocal);vfov=fit.verticalFov(lensLong,lensShort,lensFocal);}
    }
    @SuppressLint("MissingPermission")
    private void startCamera(int w,int h){
        if(!running||w<1||h<1||activity.checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)return;
        final int token=++cameraGeneration;cameraProblem="";previewReady=false;
        final Handler handler=main;
        final CameraManager manager=(CameraManager)activity.getSystemService(Context.CAMERA_SERVICE);
        final SurfaceTexture texture=lens!=null?null:camera.getSurfaceTexture();
        if(lens==null&&texture==null||manager==null){cameraFailure(token,"Kamera tidak tersedia · gunakan peta");return;}
        try{
            String rear=null;CameraCharacteristics chars=null;
            for(String id:manager.getCameraIdList()){
                CameraCharacteristics c=manager.getCameraCharacteristics(id);
                Integer facing=c.get(CameraCharacteristics.LENS_FACING);
                if(facing!=null&&facing==CameraCharacteristics.LENS_FACING_BACK){rear=id;chars=c;break;}
            }
            if(rear==null||chars==null){cameraFailure(token,"Kamera belakang tidak tersedia · gunakan peta");return;}
            StreamConfigurationMap config=chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            android.util.Size[] sizes=config==null?null:lens!=null?config.getOutputSizes(SurfaceHolder.class):config.getOutputSizes(SurfaceTexture.class);
            if(sizes==null||sizes.length==0){cameraFailure(token,"Preview kamera tidak didukung");return;}
            double target=Math.max(w,h)/(double)Math.min(w,h);
            android.util.Size best=sizes[0];double bestScore=Double.POSITIVE_INFINITY;
            for(android.util.Size s:sizes){
                double ratio=Math.max(s.getWidth(),s.getHeight())/(double)Math.min(s.getWidth(),s.getHeight());
                double score=Math.abs(ratio-target)*5+Math.abs(Math.log((s.getWidth()*(double)s.getHeight())/921600d));
                if(score<bestScore){bestScore=score;best=s;}
            }
            if(texture!=null)texture.setDefaultBufferSize(best.getWidth(),best.getHeight());
            Integer mounted=chars.get(CameraCharacteristics.SENSOR_ORIENTATION);sensorMounted=mounted==null?90:mounted;
            android.util.SizeF sensorSize=chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
            float[] focal=chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            lensLong=lensShort=lensFocal=0;
            if(sensorSize!=null&&focal!=null&&focal.length>0&&focal[0]>0){
                lensShort=Math.min(sensorSize.getWidth(),sensorSize.getHeight());lensLong=Math.max(sensorSize.getWidth(),sensorSize.getHeight());lensFocal=focal[0];
            }
            buffer=best;fitCamera(w,h);
            // The camera only accepts a surface of exactly this size; surfaceChanged comes back here once it has it.
            if(lens!=null&&(lensWidth!=best.getWidth()||lensHeight!=best.getHeight())){lens.getHolder().setFixedSize(best.getWidth(),best.getHeight());return;}
            Surface output=lens!=null?lens.getHolder().getSurface():new Surface(texture);if(lens==null)surface=output;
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
                                try{configured.setRepeatingRequest(request.build(),lens==null?null:new CameraCaptureSession.CaptureCallback(){
                                    @Override public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest q,TotalCaptureResult result){if(running&&token==cameraGeneration)previewReady=true;}
                                },handler);}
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
    // ---- 3D view. Labels below are written by world() and read by the overlay, both on the main thread. ----
    private float[] pinTop,pinTip,signNoteAt;private String signNote;private double pinMetres;
    private boolean distanceInWorld;private final int pathInk;
    private double shownProgress=Double.NaN,lastWorldTime;private Network.Route shownRoute;
    /** Kinds of view for one frame: the street with arrows, a screen symbol for an uncertain position, or the arrival. */
    private boolean world(Ar3dPlan plan,float[] cam,double[] lens,double t,float w,float h){
        pinTop=pinTip=signNoteAt=null;signNote=null;boolean before=distanceInWorld;distanceInWorld=false;
        double dt=Math.max(0,Math.min(.25,t-lastWorldTime));lastWorldTime=t;
        boolean shown=running&&w>0&&h>0&&!discovery&&cameraAvailable()&&(practice?!practiceDone:cameraProblem.isEmpty())&&compose(plan,cam,lens,t,dt,w,h);
        if(before!=distanceInWorld)showDistance();
        overlay.invalidate();return shown;
    }
    /** Smaller signs on a phone held sideways, where the text at the top takes more of the height. */
    private double fit(float h){return h/getResources().getDisplayMetrics().density<480?.6:1;}
    private void level(float[] cam,double[] lens,float w,float h){
        System.arraycopy(Ar3dPlan.levelCamera(),0,cam,0,16);double v=h>w?65:45;
        System.arraycopy(Ar3dPlan.projection(Math.toDegrees(2*Math.atan(Math.tan(Math.toRadians(v/2))*w/h)),v,Ar3dPlan.NEAR_PLANE,Ar3dPlan.FAR_PLANE),0,lens,0,16);
    }
    private boolean compose(Ar3dPlan plan,float[] cam,double[] lens,double t,double dt,float w,float h){
        double fit=fit(h);
        if(practice){
            level(cam,lens,w,h);RouteGeometry.Point a=new RouteGeometry.Point(0,0),b=new RouteGeometry.Point(40/ArMath.METRES_PER_DEGREE,0);
            plan.flow(Arrays.asList(a,b),new double[]{0,40},a,0,3.4,3.4+Ar3dPlan.SPAN,Ar3dPlan.SPACING,t,motion,null);
            double kind=ArExperience.maneuverAngle(instruction.getText().toString());
            if(Double.isFinite(kind)){double y=Ar3dPlan.EYE+1.1*fit;plan.sign(0,y,-8,0,0,kind,.9*fit,Ar3dPlan.MINT,t,motion);distanceInWorld=plan.words(turnText,scene3d.advance(),0,y-1.2*fit,-8,0,0,.75*fit,Ar3dPlan.MINT);}
            return true;
        }
        ArCoreScene.Shot shot=scene==null?null:scene.shot();
        boolean street=scene!=null?shot!=null&&preciseVisible():blocker().isEmpty();
        if(arrived)return arrival(plan,cam,lens,t,w,h);
        if(!street){sensorArrowsVisible=false;return uncertain(plan,cam,lens,t,w,h);}
        double total=route.lengths[route.lengths.length-1],accuracy=position.getAccuracy();RouteGeometry.Point here=positionPoint(),origin;
        // A new fix arrives about once a second; the view moves there smoothly, not in jumps.
        if(shownRoute!=route||!Double.isFinite(shownProgress)||Math.abs(progress-shownProgress)>15){shownRoute=route;shownProgress=progress;}
        else shownProgress+=(progress-shownProgress)*(1-Math.exp(-dt/.6));
        double eyeX=0,eyeZ=0;boolean good=accuracy<=15;Ar3dPlan.Ground ground=null;
        if(shot!=null){
            System.arraycopy(shot.camera,0,cam,0,16);System.arraycopy(shot.projection,0,lens,0,16);origin=shot.reference;eyeX=cam[12];eyeZ=cam[14];ground=shot::height;
        }else{
            // With a good fix the traveller is taken to be on the matched route. Otherwise arrows start beyond the uncertainty.
            origin=good?ArMath.at(route.points,route.lengths,shownProgress):here;
            System.arraycopy(Ar3dPlan.camera(rotation,declination,0,0),0,cam,0,16);System.arraycopy(Ar3dPlan.projection(hfov,vfov,Ar3dPlan.NEAR_PLANE,Ar3dPlan.FAR_PLANE),0,lens,0,16);
        }
        double near=good?Ar3dPlan.NEAR:Math.max(10,accuracy+4),far=good?near+Ar3dPlan.SPAN:near+26;
        plan.flow(route.points,route.lengths,origin,shownProgress,near,far,good?Ar3dPlan.SPACING:3.2,t,motion,ground);
        sensorArrowsVisible=scene==null&&!plan.items.isEmpty();
        if(good&&scene==null){
            if(!walking)plan.path(route.points,route.lengths,origin,shownProgress+Ar3dPlan.NEAR,shownProgress+Ar3dPlan.NEAR+Ar3dPlan.SPAN);
            else if(motion)plan.motes(route.points,route.lengths,origin,shownProgress,t);
        }
        plan.feet(eyeX,eyeZ,ArMath.heading(rotation,declination),good);
        Waypoint next=nextWaypoint();
        if(next!=null&&!next.destination&&!turnText.isEmpty()){
            RouteGeometry.Point corner=ArMath.at(route.points,route.lengths,next.at);
            if(plan.turn(corner,origin,eyeX,eyeZ,next.at-shownProgress,lastManeuverAngle,turnText,scene3d.advance(),fit,t,motion)){
                double x=ArMath.east(origin,corner)-eyeX,z=-ArMath.north(origin,corner)-eyeZ,d=Math.max(.5,Math.hypot(x,z)),k=Math.max(4.5,d)/d;
                float[] at=Ar3dPlan.project(cam,lens,eyeX+x*k,1.6,eyeZ+z*k);distanceInWorld=at!=null&&at[0]>.08&&at[0]<.92&&at[1]>.1&&at[1]<.9;
            }
        }
        if(landmarkEnabled&&landmarkPlace!=null&&!landmark.isEmpty()&&LandmarkMath.near(here,landmarkPlace.point,total-progress,accuracy)){
            // Seen from the measured position, so the direction to the map point stays right.
            RouteGeometry.Point from=shot!=null?origin:here;double x=ArMath.east(from,landmarkPlace.point),z=-ArMath.north(from,landmarkPlace.point);
            pinMetres=RouteGeometry.distance(here,landmarkPlace.point);double top=plan.pin(x,z,eyeX,eyeZ,false,t,motion);
            pinTop=visible(Ar3dPlan.project(cam,lens,x,top,z));pinTip=Ar3dPlan.project(cam,lens,x,0,z);
        }
        return true;
    }
    private static float[] visible(float[] at){return at!=null&&at[0]>.02&&at[0]<.98&&at[1]>.02&&at[1]<.98?at:null;}
    private boolean uncertain(Ar3dPlan plan,float[] cam,double[] lens,double t,float w,float h){
        double angle=approximateAngle();boolean ahead=turnWhenAimed(),bearing=Double.isFinite(angle)&&!ahead,current=routeCurrent();if(!bearing)angle=lastManeuverAngle;
        if(!Double.isFinite(angle))return false;
        level(cam,lens,w,h);
        // A pointer of exactly 0 or 90 degrees would look like a turn instruction, so it is nudged.
        if(bearing&&(angle==0||Math.abs(angle)==90))angle+=.5;
        double fit=fit(h),y=Ar3dPlan.EYE+.27*fit;
        plan.sign(0,y,-4.2,0,0,angle,.6*fit,Ar3dPlan.AMBER,t,motion);
        if(!bearing&&current&&!turnText.isEmpty())distanceInWorld=plan.words("±"+turnText,scene3d.advance(),0,y-.82*fit,-4.2,0,0,.45*fit,Ar3dPlan.AMBER);
        plan.feet(0,0,Double.NaN,false);
        signNote=bearing?aimKind==AimGuide.RETURN?"Arah ke jalur rute":aimKind==AimGuide.GOAL?"Arah tujuan, garis lurus":"Arah perkiraan · lihat peta":ahead?"Belokan berikutnya":current?"Ikon belokan, bukan arah kamera":"Instruksi terakhir · gunakan peta";
        signNoteAt=Ar3dPlan.project(cam,lens,0,y-(distanceInWorld?1.1:.86)*fit,-4.2);return true;
    }
    private boolean arrival(Ar3dPlan plan,float[] cam,double[] lens,double t,float w,float h){
        double x=0,z=-5.2;boolean aimed=scene==null&&headingReady()&&Double.isFinite(ArMath.heading(rotation,declination))&&position!=null&&landmarkPlace!=null;
        if(aimed){
            double e=ArMath.east(positionPoint(),landmarkPlace.point),n=ArMath.north(positionPoint(),landmarkPlace.point),d=Math.hypot(e,n);
            aimed=d>1;if(aimed){double k=Math.max(5,d)/d;x=e*k;z=-n*k;}
        }
        if(aimed){System.arraycopy(Ar3dPlan.camera(rotation,declination,0,0),0,cam,0,16);System.arraycopy(Ar3dPlan.projection(hfov,vfov,Ar3dPlan.NEAR_PLANE,Ar3dPlan.FAR_PLANE),0,lens,0,16);}
        else level(cam,lens,w,h);
        plan.pin(x,z,0,0,true,t,motion);plan.feet(0,0,Double.NaN,true);return true;
    }
    private final class Overlay extends View{
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path=new Path();
        private final RectF landmarkHit=new RectF(),landmarkPin=new RectF();
        private final List<RectF> poiBounds=new ArrayList<>();
        private final List<String> poiNames=new ArrayList<>();
        private final List<Double> poiMetres=new ArrayList<>();
        private String touchedPoi;
        /** Highest ground chevron in this frame; the turn symbol stays above it. */
        private float arrowTop;
        private float freeTop(){return topHud.getBottom();}
        private float freeBottom(){return arrived?arrivalBottom.getTop():bottomHud.getTop()+bottomRow.getTop()+radar.getTop();}
        /** Text and buttons that a label must not cover. */
        private boolean underHud(RectF area){
            for(View v:new View[]{topHud,radar,summary,actions}){
                if(v.getVisibility()!=View.VISIBLE)continue;
                float x=0,y=0;for(View w=v;w!=ArNavigationView.this&&w!=null;w=(View)w.getParent()){x+=w.getLeft();y+=w.getTop();}
                if(area.intersects(x,y,x+v.getWidth(),y+v.getHeight()))return true;
            }
            return false;
        }
        /** Chevron or arrow with round ends and joins, plus a soft glow. */
        private void roundStroke(Canvas c,Path shape,float width,int color){
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor((color&0xffffff)|((color>>>26)<<24));p.setStrokeWidth(width*1.9f);c.drawPath(shape,p);
            // Thin dark edge: keeps the shape visible on a bright pavement or sky.
            p.setColor(((color>>>24)*3/5)<<24|(CyberHud.NAVY&0xffffff));p.setStrokeWidth(width*1.22f);c.drawPath(shape,p);
            p.setColor(color);p.setStrokeWidth(width);c.drawPath(shape,p);p.setStyle(Paint.Style.FILL);
        }
        /** Round turn badge, the flat version of the 3D sign. Exactly -90, 0 and 90 are kinds of turn; other angles point. */
        private void turnBadge(Canvas c,float x,float y,float radius,double angle,int color){
            boolean pointer=angle!=0&&Math.abs(angle)!=90;
            p.setStyle(Paint.Style.FILL);p.setColor(0xe0141c28);c.drawCircle(x,y,radius,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(radius*.1f);p.setColor(color);c.drawCircle(x,y,radius*.88f,p);
            p.setStrokeWidth(radius*.035f);c.drawCircle(x,y,radius*1.1f,p);
            c.save();c.translate(x,y);if(pointer)c.rotate((float)angle);float u=radius/.62f;c.scale(angle==-90?-u:u,u);
            p.setStrokeWidth(.17f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);path.reset();
            boolean bend=!pointer&&angle!=0;
            if(bend){path.moveTo(-.20f,.30f);path.lineTo(-.20f,.08f);path.quadTo(-.20f,-.10f,-.02f,-.10f);path.lineTo(.10f,-.10f);}else{path.moveTo(0,.30f);path.lineTo(0,-.06f);}
            c.drawPath(path,p);path.reset();
            if(bend){path.moveTo(.10f,-.27f);path.lineTo(.10f,.07f);path.lineTo(.33f,-.10f);}else{path.moveTo(-.18f,-.06f);path.lineTo(.18f,-.06f);path.lineTo(0,-.31f);}
            path.close();p.setStyle(Paint.Style.FILL_AND_STROKE);p.setStrokeWidth(.10f);c.drawPath(path,p);c.restore();p.setStyle(Paint.Style.FILL);
        }
        /** Teardrop pin. The tip is the projected map point. */
        private void drawPin(Canvas c,float x,float y,float half,float height,int color){
            float cy=y-height+half;path.reset();path.moveTo(x,y);
            path.cubicTo(x-half*.35f,y-(height-half)*.45f,x-half,cy+half*.75f,x-half,cy);
            path.arcTo(new RectF(x-half,cy-half,x+half,cy+half),180,180);
            path.cubicTo(x+half,cy+half*.75f,x+half*.35f,y-(height-half)*.45f,x,y);path.close();
            p.clearShadowLayer();p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawPath(path,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(Math.max(dp(1),half*.12f));p.setColor(CyberHud.NAVY);c.drawPath(path,p);
            p.setStyle(Paint.Style.FILL);p.setColor(WHITE);c.drawCircle(x,cy,half*.36f,p);
        }
        Overlay(Context context){super(context);}

        private float[] point(RouteGeometry.Point from,RouteGeometry.Point centre,double e,double n,double z){
            ArMath.Projection a=ArMath.project(ArMath.east(from,centre)+e,ArMath.north(from,centre)+n,z,declination,rotation,hfov,vfov);
            if(a.depth<=1||Math.abs(a.x)>1.4||Math.abs(a.y)>1.4)return null;
            return new float[]{(float)((a.x+1)*getWidth()/2),(float)((a.y+1)*getHeight()/2)};
        }
        private boolean arrow(Canvas c,RouteGeometry.Point from,double at,float opacity,float pulse){
            RouteGeometry.Point centre=ArMath.at(route.points,route.lengths,at);
            double[] t=ArMath.tangent(route.points,route.lengths,at);
            // Left end, tip, right end on the ground; the last pair measures the stroke width at that distance.
            double[][] shape={{-.66,-.65},{0,.95},{.66,-.65},{-.17,.1},{.17,.1}};
            float[][] q=new float[shape.length][];
            float minX=Float.MAX_VALUE,maxX=-Float.MAX_VALUE,minY=Float.MAX_VALUE,maxY=-Float.MAX_VALUE;
            for(int i=0;i<shape.length;i++){
                double side=shape[i][0],forward=shape[i][1];
                q[i]=point(from,centre,t[0]*forward+t[1]*side,t[1]*forward-t[0]*side,-1.45);if(q[i]==null)return false;
                minX=Math.min(minX,q[i][0]);maxX=Math.max(maxX,q[i][0]);minY=Math.min(minY,q[i][1]);maxY=Math.max(maxY,q[i][1]);
            }
            if(maxX<0||minX>getWidth()||maxY<freeTop()||minY>freeBottom())return false;
            path.reset();path.moveTo(q[0][0],q[0][1]);path.lineTo(q[1][0],q[1][1]);path.lineTo(q[2][0],q[2][1]);
            float width=Math.max(dp(2.5f),Math.min(dp(22),Math.min((float)Math.hypot(q[4][0]-q[3][0],q[4][1]-q[3][1]),(maxY-minY)*.42f+dp(2))));
            arrowTop=Math.min(arrowTop,minY-width);
            roundStroke(c,path,width,pathShade(245*opacity,.84f+.16f*pulse));
            return true;
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            landmarkHit.setEmpty();landmarkPin.setEmpty();poiBounds.clear();poiNames.clear();poiMetres.clear();if(!running)return;
            if(deep()&&!discovery){drawWorldLabels(canvas);return;}
            if(practice){
                if(!previewReady||practiceDone)return;
                float top=freeTop(),bottom=freeBottom();
                float available=Math.max(0,bottom-top);
                if(available<dp(48))return;
                for(int i=0;i<4;i++){
                    float z=i/3f,x=getWidth()*.5f,y=top+available*(.40f+.48f*z*z);
                    float w=dp(16+24*z),h=w*.42f;
                    float wave=motion?(float)(.5+.5*Math.sin(SystemClock.uptimeMillis()/420.0-i*.85)):1;
                    path.reset();path.moveTo(x-w,y+h*.7f);path.lineTo(x,y-h);path.lineTo(x+w,y+h*.7f);
                    roundStroke(canvas,path,dp(5+7*z),pathShade(160+75*wave,1));
                }
                return;
            }
            if(discovery){
                if(!blocker().isEmpty())return;
                drawSensorPois(canvas);return;
            }
            if(scene!=null){
                if(!preciseVisible()&&!arrived){drawFallback(canvas);return;}
                ArCoreScene.Marker[] markers=scene.markers();
                for(ArCoreScene.Marker marker:markers)if(marker.landmark)drawLandmark(canvas,marker.name,marker.x*getWidth(),marker.y*getHeight());
                for(ArCoreScene.Marker marker:markers)if(marker.poi)drawPoi(canvas,marker.name,marker.metres,marker.x*getWidth(),marker.y*getHeight());
                drawTurn(canvas);if(edgeDirection!=0&&!arrived)cue(canvas,edgeDirection);
                postInvalidateDelayed(33);return;
            }
            sensorArrowsVisible=false;arrowTop=Float.MAX_VALUE;
            if(!blocker().isEmpty()){drawFallback(canvas);return;}
            RouteGeometry.Point from=positionPoint();
            double total=route.lengths[route.lengths.length-1],look=Math.max(10,position.getAccuracy()+4);
            boolean anim=motion;long time=SystemClock.uptimeMillis();
            canvas.save();
            canvas.clipRect(0,freeTop()+dp(4),getWidth(),freeBottom()-dp(4));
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
            canvas.restore();
            if(!sensorArrowsVisible)drawFallback(canvas);else drawTurn(canvas);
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
            if(name.isEmpty()||!Double.isFinite(metres)||x<dp(20)||x>getWidth()-dp(20)||y<freeTop()+dp(42)||y>freeBottom()-dp(12))return false;
            p.setTypeface(displaySemi);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(15));
            String label=android.text.TextUtils.ellipsize(name,new android.text.TextPaint(p),dp(120),TextUtils.TruncateAt.END).toString();
            float half=Math.max(dp(28),p.measureText(label)/2+dp(5));
            RectF bounds=new RectF(x-half,y-dp(39),x+half,y+dp(5));
            if(underHud(bounds)||bounds.left<dp(5)||bounds.right>getWidth()-dp(5)||RectF.intersects(bounds,landmarkHit)||RectF.intersects(bounds,landmarkPin))return false;
            for(RectF old:poiBounds)if(RectF.intersects(bounds,old))return false;
            poiBounds.add(bounds);poiNames.add(name);poiMetres.add(metres);
            p.clearShadowLayer();p.setStyle(Paint.Style.FILL);p.setColor(0x5552ffc0);c.drawCircle(x,y-dp(5),dp(8),p);
            p.setColor(MINT);c.drawCircle(x,y-dp(5),dp(4.5f),p);
            p.setColor(WHITE);boolean bright=darkInk(bounds.left,bounds.top,bounds.right,bounds.bottom);shade(p,bright);
            c.drawText(label,x,y-dp(27),p);p.setTypeface(bodyBold);p.setTextSize(dp(11));c.drawText(Math.round(metres)+" m",x,y-dp(15),p);p.clearShadowLayer();
            return true;
        }
        private void drawLandmark(Canvas c,String name,float x,float y){
            if(name==null||name.isEmpty()||arrived||warning||position==null||landmarkPlace==null)return;
            double metres=RouteGeometry.distance(positionPoint(),landmarkPlace.point);
            if(route==null||!position.hasAccuracy()||!LandmarkMath.near(positionPoint(),landmarkPlace.point,
                route.lengths[route.lengths.length-1]-progress,position.getAccuracy()))return;
            float[] size=LandmarkMath.markerSize(metres,SystemClock.uptimeMillis(),motion);
            float half=dp(size[0]),height=dp(size[1]),top=freeTop()+dp(8),bottom=freeBottom()-dp(8);
            float fit=LandmarkMath.markerFit(x,y,getWidth(),top,bottom,half,height,dp(5));
            if(fit==0)return;
            half*=fit;height*=fit;
            // The tip is the world projection; never move it to make room for text.
            half=Math.min(half,height*.42f);
            if(underHud(new RectF(x-half,y-height,x+half,y)))return;
            int magenta=CyberHud.DESTINATION;
            p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,top,0,y,(magenta&0xffffff),(magenta&0xffffff)|((magenta>>>25)<<24),Shader.TileMode.CLAMP));
            c.drawRect(x-half*.5f,top,x+half*.5f,y,p);p.setShader(null);
            p.setStyle(Paint.Style.STROKE);p.setColor(0x99ffa3c2);p.setStrokeWidth(dp(1.6f));c.drawOval(x-half*1.1f,y-half*.28f,x+half*1.1f,y+half*.28f,p);
            drawPin(c,x,y,half,height,magenta);
            namePlate(c,name,metres,x,y-height-dp(8));
            landmarkPin.set(x-Math.max(dp(24),half+dp(5)),y-height-dp(5),x+Math.max(dp(24),half+dp(5)),y+dp(10));
        }
        /** Name and distance above the pin, without a card. Left out when it would cover the controls. */
        private void namePlate(Canvas c,String name,double metres,float x,float bottom){
            p.setTypeface(displayBold);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(19));
            String text=TextUtils.ellipsize(name,new android.text.TextPaint(p),Math.min(dp(220),getWidth()-dp(80)),TextUtils.TruncateAt.END).toString();
            float half=p.measureText(text)/2+dp(6);x=Math.max(half+dp(8),Math.min(getWidth()-half-dp(8),x));
            RectF area=new RectF(x-half,bottom-dp(42),x+half,bottom);if(area.top<freeTop()||underHud(area))return;
            p.setStyle(Paint.Style.FILL);shade(p,false);
            p.setColor(CyberHud.DESTINATION_LIGHT);c.drawText(text,x,bottom-dp(20),p);
            p.setTypeface(bodyBold);p.setTextSize(dp(14));p.setColor(WHITE);c.drawText(Math.round(metres)+" m",x,bottom-dp(3),p);p.clearShadowLayer();
            landmarkHit.set(area);
        }
        /** Flat text on top of the 3D scene, placed with the same camera. */
        private void drawWorldLabels(Canvas c){
            if(pinTop!=null&&pinTip!=null&&!arrived){
                float x=pinTop[0]*getWidth(),y=pinTop[1]*getHeight(),tip=pinTip[1]*getHeight();
                namePlate(c,landmark,pinMetres,x,y-dp(6));landmarkPin.set(x-dp(28),y,x+dp(28),Math.max(tip,y+dp(48)));
            }
            if(signNote!=null&&signNoteAt!=null){
                p.setTypeface(bodyBold);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(14));p.setStyle(Paint.Style.FILL);p.setColor(WHITE);shade(p,false);
                c.drawText(signNote,signNoteAt[0]*getWidth(),Math.min(signNoteAt[1]*getHeight(),freeBottom()-dp(12)),p);p.clearShadowLayer();
            }
            if(arrived||practice)return;
            if(scene!=null){if(preciseVisible())for(ArCoreScene.Marker marker:scene.markers())if(marker.poi)drawPoi(c,marker.name,marker.metres,marker.x*getWidth(),marker.y*getHeight());}
            else if(blocker().isEmpty())drawSensorPois(c);
            if(preciseVisible()&&edgeDirection!=0)cue(c,edgeDirection);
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
            boolean bearing=Double.isFinite(angle)&&!turnWhenAimed();
            if(!bearing)angle=lastManeuverAngle;
            if(!Double.isFinite(angle))return;
            float top=freeTop()+dp(12),bottom=freeBottom()-dp(12),area=bottom-top;
            if(area<dp(110))return;
            float x=getWidth()*.5f,y=top+area*.47f,scale=Math.min(1,area/dp(190));
            // Amber always means an uncertain position; it never looks like the mint ground arrows.
            turnBadge(c,x,y,dp(44)*scale,angle,WARNING);
            String label=bearing?"Arah perkiraan":routeCurrent()?"Belokan berikutnya":"Instruksi terakhir";
            p.setTypeface(bodyRegular);p.setTextSize(dp(12));
            String detail=TextUtils.ellipsize(bearing?aimKind==AimGuide.GOAL?"Garis lurus ke tujuan · lihat peta untuk jalurnya":"Lihat peta untuk jalur sebenarnya":lastManeuverText,new android.text.TextPaint(p),Math.max(dp(40),Math.min(dp(300),getWidth()-dp(64))),TextUtils.TruncateAt.END).toString();
            p.setTypeface(displayBold);p.setTextSize(dp(16));
            float upper=y+dp(54)*scale;p.setStyle(Paint.Style.FILL);shade(p,false);
            p.setTextAlign(Paint.Align.CENTER);p.setColor(WARNING);c.drawText(label,x,upper+dp(22),p);
            p.setTypeface(bodyRegular);p.setTextSize(dp(12));p.setColor(WHITE);c.drawText(detail,x,upper+dp(40),p);p.clearShadowLayer();
        }
        /** Turn symbol shortly before a turn, only while the position on the route is good. */
        private void drawTurn(Canvas c){
            if(arrived||warning||!Double.isFinite(lastManeuverAngle)||lastManeuverAngle==0)return;
            Waypoint next=nextWaypoint();if(next==null||next.destination||next.at-progress>45)return;
            float top=freeTop(),area=freeBottom()-top;if(area<dp(200))return;
            float x=getWidth()*.5f,y=scene!=null?top+area*.24f:Math.min(top+area*.24f,arrowTop-dp(48));if(y<top+dp(46))return;RectF box=new RectF(x-dp(44),y-dp(44),x+dp(44),y+dp(44));
            if(RectF.intersects(box,landmarkPin)||RectF.intersects(box,landmarkHit)||underHud(box))return;
            turnBadge(c,x,y,dp(36),lastManeuverAngle,pathInk);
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
                path.reset();path.moveTo(-dp(8),dp(4)+shift);path.lineTo(0,-dp(5)+shift);path.lineTo(dp(8),dp(4)+shift);
                roundStroke(c,path,dp(4),i==0?pathInk:pathShade(0x99,1));
            }
            c.restore();
        }
    }
}
