package com.habilabdillah.geoar;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.content.res.ColorStateList;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.text.TextUtils;
import android.view.animation.DecelerateInterpolator;
import android.location.*;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.*;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import org.json.*;
import org.maplibre.android.MapLibre;
import org.maplibre.android.maps.*;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.geometry.*;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.layers.FillLayer;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.android.style.layers.LineLayer;
import static org.maplibre.android.style.layers.PropertyFactory.*;
import java.io.*;
import org.maplibre.android.module.http.HttpRequestUtil;
import okhttp3.OkHttpClient;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity implements GodotLink.Screen,LocationListener {
    // Light values here; the dark set is applied in onCreate. GLASS sits over the map, CARD is a raised part inside it.
    private int INK=0xff10201D, TEAL=0xff0B7A5C, BG=0xffEEF3F2,
        MUTED=0xff465A56, PALE=0x1A0B7A5C, LINE=0x2410151D,
        GREEN=0xff0B7A5C, AMBER=0xff7A4F06, RED=0xffB3261E,
        GLASS=0xD9FFFFFF, GLASS_READING=0xF0FFFFFF, CARD=0x0F10151D, DISABLED=0x1410151D, DISABLED_TEXT=0xff5F716D,
        ERROR_SURFACE=0x1FB3261E;
    private boolean dark=false;
    private enum Panel { MAIN, RESULTS, EXPLORE, SAVE, STEPS, SETTINGS, SERVERS, ROUTES, OFFLINE, JOURNEY, JOURNAL, PICK }
    private enum Request { NONE, SEARCH, ROUTE }
    private Panel panel=Panel.MAIN;
    private Panel beforePick=Panel.MAIN;
    private final DestinationPicker picker=new DestinationPicker();
    private Button pickMapButton,pickConfirm;
    private ProgressBar navBar;
    private TextView pickCoordinates;
    private boolean beforePickCollapsed;
    private Request request=Request.NONE;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler clock=new Handler(Looper.getMainLooper());
    private MapView mapView;
    private FrameLayout screen;
    private ArNavigationView arView;
    private boolean discoveryOpen=false,discoveryPermissionPending=false;
    private RouteGeometry.Point spatialSnapshotOrigin,spatialRequestOrigin;
    private long spatialRequestedAt;private int spatialToken;
    private CameraPosition beforeAR;
    private boolean arInstallPending=false,arInstallRequested=false;
    private boolean cameraPermissionPending=false,openCameraAfterPermission=false,guidanceWarning=true;
    private double arOffRoute=Double.POSITIVE_INFINITY;
    private MapLibreMap map;
    private final ImmersiveMap immersiveMap=new ImmersiveMap();
    private int mapMode=MapPresentation.RELIEF;
    private Style style;
    private FrameLayout root;
    private LinearLayout topOverlay, searchOverlay, guideOverlay, mapTools, sheet, sheetHeader, sheetBody, footer;
    private int insetLeft,insetTop,insetRight,insetBottom,systemBottom;
    /** Godot's picture lies below the app, views of its plugins (banners) above it. */
    private FrameLayout godotBelow,godotAbove;private float bannerRoom;private boolean leaving,themeWaits;private android.content.res.Configuration shownWith;
    private BoundedScroll bodyScroll;
    private TextView gps, heading, headingValue, notice, navInstruction, navRemaining;
    private EditText search;
    private Button primaryButton, recalcButton;
    private ImageButton searchButton, mapModeButton, settingsButton, panelControl, locationButton, clearButton;
    private LiveLocation liveLocation;
    private Location fix,lastDrawnFix;
    private Network.Place destination;
    private Network.Route route;
    private List<Network.Route> alternatives=new ArrayList<>();
    private int routeIndex=0;
    private boolean rerouting=false;private long offSince=0,lastReroute=-30000;
    private List<RouteGeometry.Point> track=new ArrayList<>();
    private boolean recording=false;
    private String pendingExport;
    private OfflineMaps offlineMaps;
    private TextView mapCredit;
    private int styleGeneration;
    private final int IMPORT_ROUTE=42,EXPORT_FILE=43;
    private List<Network.Place> results=new ArrayList<>();
    private TextToSpeech tts;
    private boolean walking=false,voiceReady=false,voice=false,navigating=false,centered=false,
        destroyed=false,foreground=false,following=false,collapsed=false;
    private volatile int generation=0;
    private int spoken=-1,offCount=0;
    private JourneyStore journey;
    private int journeyLeg=-1;
    private long journeyEpoch=-1,lastCheckpoint=0;
    private boolean journeyBusy=false;
    private double resumeProgress=0;
    private boolean resumePending=false,backgrounded=false,checkpointEnabled=false;
    private Network.Route lastRouteDrawn;
    private Style lastRouteStyle;
    private long lastRouteWindow=Long.MIN_VALUE;
    private String journeyOverview=null;
    private final int IMPORT_JOURNEY=45;

    private double progress=0;
    private long lastMatchTime=0;
    private final ArExperience.Arrival arArrival=new ArExperience.Arrival();
    private boolean arArrived=false;
    private String message="", guidance="Menentukan posisi pada rute…", remainingLabel="";
    private boolean messageError=false;
    private SharedPreferences prefs;
    private float gripStart;
    private boolean gripMoved;
    private Toast lastToast;
    private final JourneyMath.TripClock trip=new JourneyMath.TripClock();
    private double navStartedAt=0;
    // Journal: written on its own thread, so a slow map request never delays it.
    private final ExecutorService disk=Executors.newSingleThreadExecutor();
    private JournalStore journal;
    private JournalStore.Summary summary;
    private JournalStore.Trip pendingTrip;
    private final JournalMath.WalkMeter walked=new JournalMath.WalkMeter();
    private final JournalMath.Confirm nearGoal=new JournalMath.Confirm();
    private boolean tripOpen=false,editGoals=false;
    private long tripStarted=0;
    private String journalNote="";
    private final PositionEngine engine=new PositionEngine();
    private StepSensor steps;private HeadingSensor facing;
    // Bottom card heights, tabs and the undo bar.
    private boolean tall=false,sheetMoving=false;
    private LinearLayout tabBar,undoBar;
    private TextView undoText;
    private Runnable undoAction;
    private View grip;
    private VelocityTracker gripSpeed;
    private int gripMax;
    private ObjectAnimator pulse;
    private final Runnable hideUndo=()->{undoAction=null;undoBar.setVisibility(View.GONE);placeFloating();};
    private String arrivalDistance=null,arrivalTime="";

    @Override public void onCreate(Bundle state){
        // The engine of a previous activity in this process cannot be used again.
        if(GodotLink.renew(this,state==null?new Bundle():state)){leaving=true;super.onCreate(null);finish();return;}
        if(state==null)state=GodotLink.carried(this);
        shownWith=new android.content.res.Configuration(getResources().getConfiguration());
        prefs=getSharedPreferences("geoar",MODE_PRIVATE);
        mapMode=MapPresentation.normalize(prefs.getInt("mapPresentation",MapPresentation.RELIEF));
        // Retire the legacy road-network routing switch; retain saved files for migration.
        prefs.edit().remove("offlineRouting").apply();
        journey=new JourneyStore(getFilesDir());journal=new JournalStore(getApplicationContext());steps=new StepSensor(this,this::onSteps);facing=new HeadingSensor(this,this::onFacing);
        String theme=prefs.getString("theme","system");
        dark=theme.equals("dark")||theme.equals("system")&&(getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if(dark){
            setTheme(R.style.AppThemeDark);
            INK=CyberHud.WHITE;TEAL=CyberHud.MINT;BG=CyberHud.NAVY;MUTED=0xffB4C2C0;PALE=0x24EAF4F2;LINE=CyberHud.CARD_LINE;
            GREEN=CyberHud.MINT;AMBER=0xffFFD98A;RED=0xffFF9C95;GLASS=0xC710151D;GLASS_READING=0xEB10151D;CARD=0x14EAF4F2;
            DISABLED=0x1AEAF4F2;DISABLED_TEXT=0xff93A3A1;ERROR_SURFACE=0x33FF6B63;
        }
        super.onCreate(state);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().setStatusBarColor(Color.TRANSPARENT);getWindow().setNavigationBarColor(Build.VERSION.SDK_INT>=26||dark?Color.TRANSPARENT:0x99000000);
        if(Build.VERSION.SDK_INT>=29)getWindow().setNavigationBarContrastEnforced(false);
        systemBars(dark);
        walking=prefs.getBoolean("walking",false);
        voice=prefs.getBoolean("voice",false);
        MapLibre.getInstance(this);offlineMaps=new OfflineMaps(this);
        HttpRequestUtil.setOkHttpClient(new OkHttpClient.Builder().addInterceptor(chain -> chain.proceed(
            chain.request().newBuilder().header("User-Agent",Network.AGENT).build())).build());
        liveLocation=new LiveLocation(this,this);
        tts=new TextToSpeech(this,status -> { if(status==TextToSpeech.SUCCESS && tts!=null){
            int lang=tts.setLanguage(new Locale("id","ID"));
            if(lang<TextToSpeech.LANG_AVAILABLE)lang=tts.setLanguage(Locale.US);
            voiceReady=lang>=TextToSpeech.LANG_AVAILABLE;
        }});
        buildUI(state);
        if(state!=null){try{String saved=state.getString("geoar.destination");if(saved!=null){
            destination=Network.Place.from(new JSONObject(saved));search.setText(destination.name);collapsed=state.getBoolean("geoar.collapsed",false);
            if(state.getBoolean("mapar.route")){RouteFiles.Loaded local=RouteFiles.parse(prefs.getString("lastRoute",""),true);if(local.destination.same(destination)){route=local.route;walking=local.walking;alternatives=Collections.singletonList(route);}}
            render(false);
        }}catch(Exception ignored){}}
        if(state!=null&&state.getBoolean("mapar.picking")&&!NavigationService.active){
            beforePick=Panel.MAIN;beforePickCollapsed=collapsed;picker.begin(null);panel=Panel.PICK;centered=true;
            if(state.getBoolean("mapar.pickPoint"))picker.select(state.getDouble("mapar.pickLat"),state.getDouble("mapar.pickLon"));
            render(false);
        }
        if(NavigationService.active&&NavCheckpoint.resumable(this)){
            try{RouteFiles.Loaded l=NavCheckpoint.load(this);
                if(l.route.offline){NavCheckpoint.state(this,"paused");stopService(new Intent(this,NavigationService.class));applyLoaded(l);}
                else {destination=l.destination;route=l.route;walking=l.walking;alternatives=Collections.singletonList(route);
                progress=NavCheckpoint.prefs(this).getFloat("progress",0);journeyLeg=NavCheckpoint.prefs(this).getInt("journey",-1);
                journeyEpoch=journey.epoch;navigating=true;following=true;backgrounded=true;checkpointEnabled=true;navStartedAt=progress;openTrip();GodotLink.walking(true);
                search.setText(destination.name);lastMatchTime=SystemClock.elapsedRealtime();render(false);}
            }catch(Exception ignored){}
        }
        // Warm availability asynchronously, avoiding a spurious sensor fallback when AR is first opened.
        try{com.google.ar.core.ArCoreApk.getInstance().checkAvailability(this);}catch(Exception|LinkageError ignored){}
        if(!hasLocation())requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},4);
        clock.postDelayed(tick,3000);
    }
    /** Draws behind the system bars; window insets keep controls clear of them. */
    private void systemBars(boolean overDark){
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            |(overDark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0)));
    }
    private int dp(float n){return Math.round(getResources().getDisplayMetrics().density*n);}
    private TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setIncludeFontPadding(true);
        t.setTypeface(!bold?Fonts.body(this):size>=16?Fonts.title(this):Fonts.bold(this));
        return t;
    }
    private GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private GradientDrawable outline(int color,int radius,int stroke){
        GradientDrawable d=shape(color,radius);d.setStroke(dp(1),stroke);return d;
    }
    /** Translucent card over the map. No elevation: a shadow would show through it. */
    private GradientDrawable glass(float radius,boolean reading){
        GradientDrawable d=new GradientDrawable();d.setColor(reading?GLASS_READING:GLASS);d.setCornerRadius(dp(radius));d.setStroke(dp(1),LINE);return d;
    }
    private RippleDrawable ripple(int color,int radius,int stroke){
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled},shape(DISABLED,radius));
        states.addState(new int[]{},stroke==0?shape(color,radius):outline(color,radius,stroke));
        return new RippleDrawable(ColorStateList.valueOf(dark?0x3352FFC0:0x220B7A5C),states,shape(Color.WHITE,radius));
    }
    private boolean motionEnabled(){
        if(Build.VERSION.SDK_INT>=26)return ValueAnimator.areAnimatorsEnabled();
        return android.provider.Settings.Global.getFloat(getContentResolver(),android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,1f)>0f;
    }
    private void pressFeedback(View v){
        v.setOnTouchListener((view,event)->{
            if(motionEnabled()&&view.isEnabled()){
                if(event.getActionMasked()==MotionEvent.ACTION_DOWN)view.animate().scaleX(.96f).scaleY(.96f).setDuration(90).start();
                else if(event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL)
                    view.animate().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(new DecelerateInterpolator()).start();
            }
            else if(view.getScaleX()!=1f||view.getScaleY()!=1f){view.animate().cancel();view.setScaleX(1f);view.setScaleY(1f);}
            return false;
        });
    }
    private Button button(String s,boolean primary,Runnable action){
        Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextSize(primary?16:13);b.setTypeface(primary?Fonts.title(this):Fonts.bold(this));
        b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setMinWidth(0);b.setMinimumWidth(0);
        b.setStateListAnimator(null);
        b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},
            new int[]{DISABLED_TEXT,primary?CyberHud.ON_MINT:INK}));
        b.setBackground(new InsetDrawable(ripple(primary?CyberHud.MINT:PALE,26,0),0,dp(3),0,dp(3)));
        b.setPadding(dp(10),dp(6),dp(10),dp(6));b.setOnClickListener(v->action.run());pressFeedback(b);return b;
    }
    /** One option out of a few. The chosen one is outlined, so it does not compete with the main action. */
    private Button choice(String s,boolean chosen,Runnable action){
        Button b=button(s,false,action);if(!chosen)return b;
        b.setTextColor(TEAL);b.setBackground(new InsetDrawable(ripple(dark?CyberHud.SOFT:0x1F0B7A5C,26,TEAL),0,dp(3),0,dp(3)));b.setPadding(dp(10),dp(6),dp(10),dp(6));b.setSelected(true);return b;
    }
    private String title(Network.Place p){return p.name.startsWith("Titik ")?p.name:ArExperience.shortName(p.name);}
    private ImageButton iconButton(int icon,String label,Runnable action){
        ImageButton b=new ImageButton(this);b.setImageResource(icon);b.setContentDescription(label);if(Build.VERSION.SDK_INT>=26)b.setTooltipText(label);
        b.setColorFilter(INK);b.setScaleType(ImageView.ScaleType.CENTER);
        b.setBackground(ripple(Color.TRANSPARENT,24,0));b.setPadding(0,0,0,0);
        b.setMinimumHeight(dp(48));b.setMinimumWidth(dp(48));b.setOnClickListener(v->action.run());pressFeedback(b);return b;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    private void weighted(LinearLayout parent,View child,int weight,boolean first){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,weight);
        if(!first)lp.setMarginStart(dp(8));parent.addView(child,lp);
    }
    private void append(LinearLayout parent,View child,int top){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(Math.min(top,6));parent.addView(child,lp);
    }
    /** Round 48 dp control that floats on the map. */
    private ImageButton floating(int icon,String label,Runnable action){
        ImageButton b=iconButton(icon,label,action);b.setBackground(ripple(GLASS,24,LINE));return b;
    }
    /** Round icon with a caption. The whole column is the touch target. */
    private View shortcut(int icon,String label,String description,Runnable action){
        LinearLayout item=column();item.setGravity(Gravity.CENTER_HORIZONTAL);item.setPadding(0,dp(6),0,dp(6));
        ImageView image=new ImageView(this);image.setImageResource(icon);image.setColorFilter(TEAL);image.setScaleType(ImageView.ScaleType.CENTER);
        image.setBackground(shape(PALE,24));item.addView(image,new LinearLayout.LayoutParams(dp(48),dp(48)));
        TextView caption=text(label,12,INK,false);caption.setGravity(Gravity.CENTER);caption.setPadding(0,dp(6),0,0);item.addView(caption);
        item.setContentDescription(description);item.setBackground(ripple(Color.TRANSPARENT,20,0));
        item.setOnClickListener(v->action.run());pressFeedback(item);return item;
    }
    private View linkRow(int icon,String label,String detail,Runnable action){
        LinearLayout item=row();item.setPadding(dp(8),dp(8),dp(4),dp(8));item.setMinimumHeight(dp(56));
        ImageView image=new ImageView(this);image.setImageResource(icon);image.setColorFilter(TEAL);image.setScaleType(ImageView.ScaleType.CENTER);
        image.setBackground(shape(PALE,20));item.addView(image,new LinearLayout.LayoutParams(dp(40),dp(40)));
        LinearLayout words=column();words.addView(text(label,16,INK,true));words.addView(text(detail,12,MUTED,false));
        LinearLayout.LayoutParams wordParams=new LinearLayout.LayoutParams(0,-2,1);wordParams.setMarginStart(dp(12));item.addView(words,wordParams);
        ImageView next=new ImageView(this);next.setImageResource(R.drawable.ic_geoar_next);next.setColorFilter(MUTED);item.addView(next,new LinearLayout.LayoutParams(dp(24),dp(24)));
        item.setContentDescription(label);item.setBackground(ripple(Color.TRANSPARENT,20,0));
        item.setOnClickListener(v->action.run());pressFeedback(item);return item;
    }
    private View metric(String value,String label){
        LinearLayout item=column();item.addView(text(value,22,TEAL,true));item.addView(text(label,12,MUTED,false));return item;
    }
    private View bar(int percent){
        ProgressBar b=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);b.setMax(100);
        android.graphics.drawable.LayerDrawable track=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{shape(PALE,3),
            new android.graphics.drawable.ScaleDrawable(shape(CyberHud.MINT,3),Gravity.START,1f,-1f)});
        track.setId(0,android.R.id.background);track.setId(1,android.R.id.progress);b.setProgressDrawable(track);b.setProgress(percent);
        b.setMinimumHeight(dp(6));return b;
    }
    private final class BoundedScroll extends ScrollView {
        int max=dp(300);
        BoundedScroll(){super(MainActivity.this);setFillViewport(false);setVerticalScrollBarEnabled(true);}
        @Override protected void onMeasure(int w,int h){
            int limit=MeasureSpec.getMode(h)==MeasureSpec.UNSPECIFIED?max:Math.min(max,MeasureSpec.getSize(h));
            super.onMeasure(w,MeasureSpec.makeMeasureSpec(Math.max(dp(48),limit),MeasureSpec.AT_MOST));
        }
    }
    private void buildUI(Bundle state){
        root=new FrameLayout(this);root.setBackgroundColor(BG);
        mapView=new MapView(this,new MapLibreMapOptions().textureMode(true).logoEnabled(false).attributionEnabled(false));mapView.onCreate(state);
        root.addView(mapView,new FrameLayout.LayoutParams(-1,-1));

        topOverlay=column();root.addView(topOverlay,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        searchOverlay=row();
        LinearLayout searchCard=row();searchCard.setBackground(glass(26,false));searchCard.setPadding(dp(4),0,dp(4),0);
        searchButton=iconButton(R.drawable.ic_geoar_search,"Cari",this::search);searchButton.setColorFilter(TEAL);
        searchCard.addView(searchButton,new LinearLayout.LayoutParams(dp(48),dp(48)));
        search=new EditText(this);search.setSingleLine(true);search.setHint("Mau ke mana?");search.setTextSize(16);search.setTextColor(INK);search.setHintTextColor(INK);
        search.setTypeface(Fonts.title(this));search.setContentDescription("Cari tempat atau alamat");
        search.setPadding(dp(4),dp(8),dp(4),dp(8));search.setBackgroundColor(Color.TRANSPARENT);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v,a,event)->{if(a==EditorInfo.IME_ACTION_SEARCH){search();return true;}return false;});
        searchCard.addView(search,new LinearLayout.LayoutParams(0,dp(52),1));
        clearButton=iconButton(R.drawable.ic_geoar_close,"Bersihkan tujuan",this::clearDestination);
        searchCard.addView(clearButton,new LinearLayout.LayoutParams(dp(48),dp(48)));clearButton.setVisibility(View.GONE);
        searchOverlay.addView(searchCard,new LinearLayout.LayoutParams(0,dp(52),1));
        settingsButton=floating(R.drawable.ic_geoar_settings,"Pengaturan",()->open(Panel.SETTINGS));
        LinearLayout.LayoutParams gear=new LinearLayout.LayoutParams(dp(52),dp(52));gear.setMarginStart(dp(8));
        settingsButton.setBackground(ripple(GLASS,26,LINE));searchOverlay.addView(settingsButton,gear);
        topOverlay.addView(searchOverlay);
        guideOverlay=column();guideOverlay.setBackground(glass(26,false));guideOverlay.setPadding(dp(20),dp(14),dp(20),dp(14));
        navInstruction=text("",17,INK,false);navInstruction.setTypeface(Fonts.bold(this));navInstruction.setMaxLines(4);
        guideOverlay.addView(navInstruction);topOverlay.addView(guideOverlay);guideOverlay.setVisibility(View.GONE);
        gps=text("Menentukan lokasi…",12,AMBER,true);gps.setPadding(dp(14),dp(7),dp(14),dp(7));gps.setBackground(glass(16,false));
        LinearLayout.LayoutParams gpsParams=new LinearLayout.LayoutParams(-2,-2);gpsParams.topMargin=dp(8);topOverlay.addView(gps,gpsParams);

        mapTools=column();
        mapModeButton=floating(R.drawable.ic_geoar_layers,"Tampilan peta",this::cycleMapMode);
        mapTools.addView(mapModeButton,new LinearLayout.LayoutParams(dp(48),dp(48)));updateMapModeButton();
        locationButton=floating(R.drawable.ic_geoar_location,"Lokasi saya",()->recenter(true));
        LinearLayout.LayoutParams loc=new LinearLayout.LayoutParams(dp(48),dp(48));loc.topMargin=dp(10);mapTools.addView(locationButton,loc);
        root.addView(mapTools,new FrameLayout.LayoutParams(-2,-2));
        pickMapButton=button("Pilih di peta",false,()->beginPick(null));
        pickMapButton.setBackground(ripple(GLASS,24,LINE));pickMapButton.setPadding(dp(16),0,dp(16),0);
        root.addView(pickMapButton,new FrameLayout.LayoutParams(-2,dp(48)));
        mapCredit=text("© OpenStreetMap contributors · MapLibre · Valhalla",10,dark?MUTED:INK,false);
        mapCredit.setPadding(dp(8),dp(1),dp(8),dp(1));mapCredit.setSingleLine(true);mapCredit.setEllipsize(TextUtils.TruncateAt.END);mapCredit.setBackground(shape(dark?0x9910151D:0x99FFFFFF,8));
        mapCredit.setOnClickListener(v->{if(MapPresentation.relief(mapMode))startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(ImmersiveMap.ATTRIBUTION)));});
        root.addView(mapCredit,new FrameLayout.LayoutParams(-2,-2));

        sheet=column();sheet.setBackground(glass(28,false));sheet.setClickable(true);
        sheet.setPadding(dp(16),dp(8),dp(16),dp(12));
        FrameLayout handle=new FrameLayout(this);View line=new View(this);line.setBackground(shape(dark?0x4DEAF4F2:0x3310151D,2));
        handle.addView(line,new FrameLayout.LayoutParams(dp(36),dp(4),Gravity.CENTER));grip=handle;
        grip.setOnTouchListener(this::dragSheet);grip.setOnClickListener(v->setLevel(level()==ScreenLayout.HALF&&canGrow()?ScreenLayout.FULL:ScreenLayout.HALF));
        sheet.addView(grip,new LinearLayout.LayoutParams(-1,dp(16)));
        sheetHeader=row();heading=text("",20,INK,true);heading.setMaxLines(2);heading.setEllipsize(TextUtils.TruncateAt.END);
        sheetHeader.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        headingValue=text("",18,TEAL,true);headingValue.setPadding(dp(8),0,0,0);sheetHeader.addView(headingValue);
        panelControl=iconButton(R.drawable.ic_geoar_collapse,"Ringkas panel",this::handlePanel);
        sheetHeader.addView(panelControl,new LinearLayout.LayoutParams(dp(48),dp(48)));
        sheet.addView(sheetHeader);
        sheetHeader.setOnTouchListener(this::dragSheet);
        sheetHeader.setOnClickListener(v->handlePanel());
        bodyScroll=new BoundedScroll();sheetBody=column();bodyScroll.addView(sheetBody,new ScrollView.LayoutParams(-1,-2));
        // The scroll bar sits in the card's own margin, not over the content.
        bodyScroll.setPadding(0,0,dp(10),0);bodyScroll.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);bodyScroll.setScrollBarSize(dp(3));
        LinearLayout.LayoutParams scrollParams=new LinearLayout.LayoutParams(-1,-2);scrollParams.setMarginEnd(-dp(10));sheet.addView(bodyScroll,scrollParams);
        footer=column();sheet.addView(footer);
        buildTabs();buildUndo();
        root.addView(sheet,new FrameLayout.LayoutParams(-1,-2));
        View.OnLayoutChangeListener settle=(v,l,t,r,b,ol,ot,or,ob)->{if(b-t!=ob-ot||r-l!=or-ol)v.post(this::placeFloating);};
        root.addOnLayoutChangeListener(settle);
        // After a rotation the map must be centred on the new free area, so wait until the cards have their final place.
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(b-t!=ob-ot||r-l!=or-ol)followAfterLayout();});
        topOverlay.addOnLayoutChangeListener(settle);sheet.addOnLayoutChangeListener(settle);footer.addOnLayoutChangeListener(settle);
        screen=new FrameLayout(this);
        screen.addView(root,new FrameLayout.LayoutParams(-1,-1));
        screen.setOnApplyWindowInsetsListener((v,w)->{
            insetLeft=w.getSystemWindowInsetLeft();insetTop=w.getSystemWindowInsetTop();insetRight=w.getSystemWindowInsetRight();systemBottom=w.getSystemWindowInsetBottom();insetBottom=bottomInset();
            arrange();if(arView!=null)arView.setInsets(insetLeft,insetTop,insetRight,insetBottom);
            return w.consumeSystemWindowInsets();
        });
        godotBelow=new FrameLayout(this);godotAbove=new FrameLayout(this);FrameLayout all=new FrameLayout(this);
        all.addView(godotBelow,new FrameLayout.LayoutParams(-1,-1));all.addView(screen,new FrameLayout.LayoutParams(-1,-1));all.addView(godotAbove,new FrameLayout.LayoutParams(-1,-1));
        setContentView(all);root.setFocusableInTouchMode(true);root.requestFocus();
        arrange();render(false);
        mapView.getMapAsync(m->{
            map=m;RouteGeometry.Point restored=picker.point();
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(restored==null?new LatLng(-2.5,118):new LatLng(restored.lat,restored.lon),restored==null?4.5:15));
            applyMapMode(false);
            loadMapStyle();
            map.addOnCameraMoveStartedListener(reason->{if(reason==MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE)following=false;});
            map.addOnMapClickListener(p->{
                if(panel!=Panel.PICK)return false;
                selectPick(p);return true;
            });
            map.addOnMapLongClickListener(p->{
                if(navigating||request!=Request.NONE)return false;
                if(panel==Panel.PICK){selectPick(p);return true;}
                if(panel!=Panel.MAIN&&panel!=Panel.RESULTS)return false;
                beginPick(p);return true;
            });
        });
    }
    private float windowWidthDp(){return getResources().getConfiguration().screenWidthDp;}
    private float windowHeightDp(){return getResources().getConfiguration().screenHeightDp;}
    private boolean sidePanel(){return ScreenLayout.sidePanel(windowWidthDp(),windowHeightDp());}
    /** Places the floating cards for the current window. Views are kept, so rotation never restarts navigation. */
    private void arrange(){
        if(sheet==null)return;
        boolean side=sidePanel();int gap=dp(ScreenLayout.GAP_DP),width=dp(ScreenLayout.cardWidth(windowWidthDp(),windowHeightDp()));
        int across=side?Gravity.START:Gravity.CENTER_HORIZONTAL;
        place(topOverlay,width,-2,Gravity.TOP|across,side?gap+insetLeft:0,gap/2+insetTop,0,0);
        place(sheet,width,-2,side?Gravity.TOP|Gravity.START:Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL,side?gap+insetLeft:0,0,0,side?0:insetBottom+dp(22));
        place(mapCredit,-2,-2,Gravity.BOTTOM|(side?Gravity.END:Gravity.CENTER_HORIZONTAL),gap,0,side?gap+insetRight:gap,insetBottom+dp(3));
        place(mapTools,-2,-2,Gravity.BOTTOM|Gravity.END,0,0,gap+insetRight,insetBottom+dp(side?28:34));
        place(pickMapButton,-2,dp(48),Gravity.BOTTOM|(side?Gravity.END:Gravity.START),gap+insetLeft,0,side?gap+insetRight+dp(60):0,insetBottom+dp(side?28:34));
        // Tabs are next to the thumb on a phone. The side panel hangs from the top, so there they stay above it.
        sheet.removeView(tabBar);sheet.addView(tabBar,side?0:sheet.getChildCount());showTabs();
        place(undoBar,width,-2,Gravity.BOTTOM|(side?Gravity.END:Gravity.CENTER_HORIZONTAL),0,0,side?gap+insetRight:0,insetBottom+dp(side?28:30));
        root.post(this::placeFloating);
    }
    private void place(View v,int width,int height,int gravity,int left,int top,int right,int bottom){
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(width,height,gravity);lp.setMargins(left,top,right,bottom);v.setLayoutParams(lp);
    }
    /** Follows card heights: tools stay above the bottom card, the side panel stays below the search field. */
    private void placeFloating(){
        if(destroyed||root.getHeight()<=0)return;
        boolean side=sidePanel();
        int above=topOverlay.getHeight()+dp(ScreenLayout.GAP_DP)/2;
        int fixed=sheet.getPaddingTop()+sheet.getPaddingBottom()+shown(sheetHeader)+shown(grip)+shown(tabBar)+shown(footer)+dp(side?20:40);
        int max=ScreenLayout.bodyMax(side,tall?ScreenLayout.FULL:ScreenLayout.HALF,root.getHeight()-insetTop-insetBottom,above,fixed,dp(48),dp(345));
        if(!sheetMoving&&bodyScroll.max!=max){bodyScroll.max=max;bodyScroll.requestLayout();}
        sheet.setTranslationY(side?insetTop+above+dp(8):0);
        float lift=side?0:-sheet.getHeight();undoBar.setTranslationY(lift);
        if(undoBar.getVisibility()==View.VISIBLE)lift-=undoBar.getHeight()+dp(8);mapTools.setTranslationY(lift);pickMapButton.setTranslationY(lift);
        // A full card leaves no room for the round buttons below the search field.
        mapTools.setVisibility(!side&&mapTools.getTop()+lift<topOverlay.getBottom()?View.INVISIBLE:View.VISIBLE);
    }
    private static int shown(View v){return v.getVisibility()==View.VISIBLE?v.getHeight():0;}
    // ---- Bottom card with three heights ----
    private int level(){return collapsed?ScreenLayout.PEEK:tall?ScreenLayout.FULL:ScreenLayout.HALF;}
    private int bodyMax(int level){
        int above=topOverlay.getHeight()+dp(ScreenLayout.GAP_DP)/2,fixed=sheet.getPaddingTop()+sheet.getPaddingBottom()+shown(sheetHeader)+shown(grip)+shown(tabBar)+shown(footer)+dp(40);
        return ScreenLayout.bodyMax(sidePanel(),level,root.getHeight()-insetTop-insetBottom,above,fixed,dp(48),dp(345));
    }
    private boolean canGrow(){return !sidePanel()&&(tall||collapsed||sheetBody.getHeight()>bodyMax(ScreenLayout.HALF));}
    private boolean draggable(){return !navigating&&request==Request.NONE&&panel!=Panel.PICK&&(arrivalDistance==null||panel!=Panel.MAIN);}
    private boolean dragSheet(View v,MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            gripStart=e.getRawY();gripMoved=false;gripMax=bodyScroll.getVisibility()==View.VISIBLE?bodyScroll.getHeight():0;
            if(gripSpeed!=null)gripSpeed.recycle();gripSpeed=VelocityTracker.obtain();
        }
        // The card moves under the finger, so speed is measured on the screen and not inside the card.
        MotionEvent onScreen=MotionEvent.obtain(e);onScreen.offsetLocation(0,e.getRawY()-e.getY());if(gripSpeed!=null)gripSpeed.addMovement(onScreen);onScreen.recycle();
        float delta=e.getRawY()-gripStart;
        if(action==MotionEvent.ACTION_MOVE){
            gripMoved|=Math.abs(delta)>dp(8);
            if(gripMoved&&draggable()&&!sidePanel()&&gripMax>0){
                sheetMoving=true;int max=Math.max(dp(48),Math.min(bodyMax(ScreenLayout.FULL),Math.round(gripMax-delta)));
                if(max!=bodyScroll.max){bodyScroll.max=max;bodyScroll.requestLayout();}
            }
        }else if(action==MotionEvent.ACTION_UP){
            float density=getResources().getDisplayMetrics().density,speed=0;
            if(gripSpeed!=null){gripSpeed.computeCurrentVelocity(1000);speed=gripSpeed.getYVelocity()/density;}
            if(!gripMoved)v.performClick();
            else if(draggable())setLevel(ScreenLayout.settle(level(),delta/density,speed,true,canGrow()));
            sheetMoving=false;placeFloating();
        }else if(action==MotionEvent.ACTION_CANCEL){sheetMoving=false;placeFloating();}
        return true;
    }
    private void setLevel(int next){
        int before=level();if(next==before)return;
        collapsed=next==ScreenLayout.PEEK;tall=next==ScreenLayout.FULL;
        // Only the destination card has other content when it is small. Everything else keeps its views and text fields.
        if(panel==Panel.MAIN&&(before==ScreenLayout.PEEK||collapsed)){render(true);return;}
        hideKeyboard();showLevel();placeFloating();
    }
    private void showLevel(){
        boolean peek=collapsed&&panel!=Panel.MAIN&&panel!=Panel.PICK;
        if(panel!=Panel.MAIN){bodyScroll.setVisibility(peek||sheetBody.getChildCount()==0?View.GONE:View.VISIBLE);footer.setVisibility(peek?View.GONE:View.VISIBLE);}
        else footer.setVisibility(View.VISIBLE);
        grip.setVisibility(sheetHeader.getVisibility()==View.VISIBLE&&draggable()&&!sidePanel()?View.VISIBLE:View.GONE);
        grip.setContentDescription(level()==ScreenLayout.HALF?"Panel penuh":"Panel setengah");
    }
    // ---- Tabs ----
    private void buildTabs(){
        tabBar=row();tabBar.setPadding(0,dp(4),0,0);
        int[] icons={R.drawable.ic_geoar_map,R.drawable.ic_geoar_explore,R.drawable.ic_geoar_journal,R.drawable.ic_geoar_routes};
        String[] names={"Peta","Jelajah","Jurnal","Perjalanan"};Panel[] panels={Panel.MAIN,Panel.EXPLORE,Panel.JOURNAL,Panel.ROUTES};
        for(int i=0;i<4;i++){
            final Panel target=panels[i];LinearLayout tab=column();tab.setGravity(Gravity.CENTER);tab.setMinimumHeight(dp(56));
            ImageView image=new ImageView(this);image.setImageResource(icons[i]);image.setScaleType(ImageView.ScaleType.CENTER);tab.addView(image,new LinearLayout.LayoutParams(dp(52),dp(30)));
            TextView label=text(names[i],12,MUTED,false);label.setGravity(Gravity.CENTER);label.setSingleLine(true);tab.addView(label);
            tab.setContentDescription(names[i]);tab.setBackground(ripple(Color.TRANSPARENT,20,0));tab.setOnClickListener(v->openTab(target));pressFeedback(tab);
            tabBar.addView(tab,new LinearLayout.LayoutParams(0,-2,1));
        }
    }
    private void openTab(Panel target){
        if(tabOf(panel)==tabOf(target)&&panel==target){if(collapsed)setLevel(ScreenLayout.HALF);return;}
        open(target);
    }
    private static int tabOf(Panel p){return p==Panel.EXPLORE?1:p==Panel.JOURNAL?2:p==Panel.ROUTES||p==Panel.JOURNEY?3:0;}
    private void showTabs(){
        boolean top=tabOf(panel)>0||panel==Panel.MAIN&&stage()==UiState.Stage.HOME,typing=insetBottom>dp(160);
        tabBar.setVisibility(top&&!typing&&!navigating&&request==Request.NONE?View.VISIBLE:View.GONE);
        for(int i=0;i<4;i++){
            LinearLayout tab=(LinearLayout)tabBar.getChildAt(i);boolean on=i==tabOf(panel);ImageView image=(ImageView)tab.getChildAt(0);TextView label=(TextView)tab.getChildAt(1);
            tab.setSelected(on);image.setColorFilter(on?TEAL:MUTED);image.setBackground(on?shape(dark?CyberHud.SOFT:0x1F0B7A5C,15):null);
            label.setTextColor(on?TEAL:MUTED);label.setTypeface(on?Fonts.bold(this):Fonts.body(this));
        }
    }
    // ---- Undo ----
    private void buildUndo(){
        undoBar=row();undoBar.setBackground(outline(dark?0xff1b2430:0xff10201D,24,dark?CyberHud.CARD_LINE:0));undoBar.setPadding(dp(18),dp(4),dp(8),dp(4));undoBar.setClickable(true);
        undoText=text("",14,CyberHud.WHITE,false);undoText.setMaxLines(2);undoText.setEllipsize(TextUtils.TruncateAt.END);undoBar.addView(undoText,new LinearLayout.LayoutParams(0,-2,1));
        Button back=button("Urungkan",false,()->{Runnable action=undoAction;clock.removeCallbacks(hideUndo);hideUndo.run();if(action!=null)action.run();});
        back.setTextColor(CyberHud.MINT);back.setBackground(ripple(Color.TRANSPARENT,24,0));undoBar.addView(back,new LinearLayout.LayoutParams(-2,dp(48)));
        undoBar.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);undoBar.setVisibility(View.GONE);
        undoBar.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(b-t!=ob-ot)v.post(this::placeFloating);});root.addView(undoBar);
    }
    /** Says what was removed and offers to put it back for a few seconds. */
    private void offerUndo(String what,Runnable action){
        undoText.setText(what);undoAction=action;undoBar.setVisibility(View.VISIBLE);placeFloating();
        int wait=8000;
        if(Build.VERSION.SDK_INT>=29)wait=((android.view.accessibility.AccessibilityManager)getSystemService(ACCESSIBILITY_SERVICE)).getRecommendedTimeoutMillis(wait,android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT|android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS);
        clock.removeCallbacks(hideUndo);clock.postDelayed(hideUndo,wait);
    }
    private View swipe(View content,Runnable delete){return new SwipeRow(this,content,dark?0xffB3423C:RED,Color.WHITE,Fonts.bold(this),delete);}
    /** Grey shapes where the content will come, so the card does not jump when it arrives. */
    private void skeleton(String what,int rows){
        LinearLayout box=column();box.setContentDescription(what);
        for(int i=0;i<rows;i++){
            LinearLayout item=row();item.setPadding(dp(12),dp(10),dp(12),dp(10));item.setBackground(shape(CARD,18));
            View dot=new View(this);dot.setBackground(shape(PALE,18));item.addView(dot,new LinearLayout.LayoutParams(dp(36),dp(36)));
            LinearLayout lines=column();View one=new View(this),two=new View(this);one.setBackground(shape(PALE,6));two.setBackground(shape(PALE,5));
            lines.addView(one,new LinearLayout.LayoutParams(dp(i%2==0?170:130),dp(12)));LinearLayout.LayoutParams second=new LinearLayout.LayoutParams(dp(i%2==0?90:110),dp(10));second.topMargin=dp(8);lines.addView(two,second);
            LinearLayout.LayoutParams at=new LinearLayout.LayoutParams(0,-2,1);at.setMarginStart(dp(12));item.addView(lines,at);append(box,item,i==0?0:6);
        }
        append(sheetBody,box,4);
        if(motionEnabled()){pulse=ObjectAnimator.ofFloat(box,View.ALPHA,1f,.5f);pulse.setDuration(800);pulse.setRepeatCount(ValueAnimator.INFINITE);pulse.setRepeatMode(ValueAnimator.REVERSE);pulse.start();}
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration changed){
        super.onConfigurationChanged(changed);if(leaving)return;
        GodotLink.onConfiguration(this,changed);
        int diff=shownWith.diff(changed)&(android.content.pm.ActivityInfo.CONFIG_UI_MODE|android.content.pm.ActivityInfo.CONFIG_DENSITY|android.content.pm.ActivityInfo.CONFIG_FONT_SCALE|android.content.pm.ActivityInfo.CONFIG_LOCALE|android.content.pm.ActivityInfo.CONFIG_LAYOUT_DIRECTION);
        if(diff!=0){themeWaits=true;clock.post(this::renewWhenIdle);}
        arrange();
        if(route!=null&&!navigating)fitRoute();
    }
    /** New theme, text size or language: the screens are built again, but never in the middle of a navigation. */
    private void renewWhenIdle(){if(themeWaits&&foreground&&!navigating&&arView==null&&!destroyed){themeWaits=false;renew();}}
    private void renew(){
        Bundle state=new Bundle();onSaveInstanceState(state);
        if(GodotLink.available(this)&&GodotLink.renew(this,state))leaving=true;else recreate();
    }
    // ---- Godot ----
    @Override public FrameLayout below(){return godotBelow;}
    @Override public FrameLayout above(){return godotAbove;}
    /** The engine sets window flags of its own while it starts. */
    @Override public void engineReady(){
        if(destroyed)return;systemBars(arView!=null||dark);getWindow().clearFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        if(navigating)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    @Override public void room(float dp){
        if(destroyed||bannerRoom==dp)return;bannerRoom=dp;insetBottom=bottomInset();arrange();if(arView!=null)arView.setInsets(insetLeft,insetTop,insetRight,insetBottom);followAfterLayout();
    }
    /** No room for a banner while the keyboard is open. */
    private int bottomInset(){return systemBottom+(systemBottom>dp(160)?0:dp(bannerRoom));}
    /** The app turns freely. Godot must not lock the screen. */
    @Override public void setRequestedOrientation(int orientation){}
    private void followAfterLayout(){root.post(()->{if(!destroyed&&navigating&&following&&arView==null)recenter(false);});}
    /** Camera that shows a point in the uncovered part of the map. */
    private CameraPosition facing(double lat,double lon,double zoom,double tilt){
        boolean side=sidePanel();float density=getResources().getDisplayMetrics().density;
        double right=side?topOverlay.getRight()/2.0:0,down=side?0:(topOverlay.getBottom()-(root.getHeight()-sheet.getTop()))/2.0;
        double bearing=map.getCameraPosition().bearing;
        double[] centre=ScreenLayout.centreFor(lat,lon,zoom,bearing,right/density,down/density);
        return new CameraPosition.Builder(map.getCameraPosition()).target(new LatLng(centre[0],centre[1])).zoom(zoom).tilt(tilt).build();
    }
    private UiState.Stage stage(){
        return UiState.stage(navigating,request==Request.SEARCH,request==Request.ROUTE,destination!=null,route!=null);
    }
    private void open(Panel next){
        if(navigating||request!=Request.NONE)return;
        hideKeyboard();if(next!=Panel.JOURNEY&&journeyOverview!=null){journeyOverview=null;draw();}panel=next;collapsed=false;tall=false;if(next==Panel.JOURNAL){editGoals=false;loadJournal();}render(true);
    }
    private void handlePanel(){
        if(request!=Request.NONE){cancelRequest();return;}
        if(panel==Panel.PICK){cancelPick();return;}
        if(panel==Panel.SERVERS||panel==Panel.OFFLINE){hideKeyboard();panel=Panel.SETTINGS;render(true);return;}
        if(panel!=Panel.MAIN){hideKeyboard();journeyOverview=null;draw();panel=Panel.MAIN;tall=false;collapsed=false;render(true);return;}
        if(!navigating){collapsed=!collapsed;render(true);}
    }
    private void hideKeyboard(){
        View focused=getCurrentFocus();
        if(focused!=null)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(focused.getWindowToken(),0);
        if(focused!=null)focused.clearFocus();root.requestFocus();
    }
    private void render(boolean animate){
        UiState.Stage s=stage();
        heading.setContentDescription(null);
        searchOverlay.setVisibility(navigating||panel==Panel.PICK?View.GONE:View.VISIBLE);
        pickMapButton.setVisibility(!navigating&&arrivalDistance==null&&request==Request.NONE&&(panel==Panel.MAIN||panel==Panel.RESULTS)?View.VISIBLE:View.GONE);
        clearButton.setVisibility(destination!=null?View.VISIBLE:View.GONE);
        guideOverlay.setVisibility(navigating?View.VISIBLE:View.GONE);
        navInstruction.setText(guideText(guidance));
        if(!navigating){guideOverlay.setBackground(glass(26,false));navInstruction.setTextColor(INK);}
        primaryButton=null;recalcButton=null;notice=null;navRemaining=null;navBar=null;pickConfirm=null;pickCoordinates=null;
        if(pulse!=null){pulse.cancel();pulse=null;}
        sheetBody.removeAllViews();footer.removeAllViews();
        boolean isMain=panel==Panel.MAIN;
        headingValue.setText("");sheet.setBackground(glass(28,!isMain));
        sheetHeader.setVisibility(isMain&&(s==UiState.Stage.HOME||s==UiState.Stage.NAVIGATING||arrivalDistance!=null)?View.GONE:View.VISIBLE);
        panelControl.setVisibility(navigating?View.GONE:View.VISIBLE);
        int icon=panel!=Panel.MAIN||request!=Request.NONE?R.drawable.ic_geoar_close:collapsed?R.drawable.ic_geoar_expand:R.drawable.ic_geoar_collapse;
        panelControl.setImageResource(icon);
        panelControl.setContentDescription(request!=Request.NONE?"Batal proses":panel!=Panel.MAIN?"Kembali":collapsed?"Perluas panel":"Ringkas panel");
        bodyScroll.setVisibility(isMain&&collapsed&&s!=UiState.Stage.HOME&&arrivalDistance==null&&!navigating&&request==Request.NONE?View.GONE:View.VISIBLE);
        if(isMain){
            switch(s){
                case HOME:homePanel();break;
                case SEARCHING:heading.setText("Mencari tempat");skeleton("Memuat hasil pencarian…",4);append(footer,button("Batal",false,this::cancelRequest),8);break;
                case ROUTING:loadingPanel("Menghitung rute","Mencari jalur "+(walking?"jalan kaki":"mobil")+"…");break;
                case DESTINATION:destinationPanel(false);break;
                case PREVIEW:if(arrivalDistance!=null)arrivalPanel();else destinationPanel(true);break;
                case NAVIGATING:navigationPanel();break;
            }
        }else switch(panel){
            case RESULTS:resultsPanel();break;
            case EXPLORE:explorePanel();break;
            case JOURNAL:journalPanel();break;
            case SAVE:savePanel();break;
            case STEPS:stepsPanel();break;
            case SETTINGS:settingsPanel();break;
            case SERVERS:serversPanel();break;
            case ROUTES:routesPanel();break;
            case OFFLINE:offlinePanel();break;
            case JOURNEY:journeyPanel();break;
            case PICK:pickPanel();break;
            default:break;
        }
        if(sheetBody.getChildCount()==0)bodyScroll.setVisibility(View.GONE);
        if(message.length()>0&&isMain&&s!=UiState.Stage.NAVIGATING&&s!=UiState.Stage.SEARCHING&&s!=UiState.Stage.ROUTING){
            notice=text(message,13,messageError?RED:MUTED,false);notice.setPadding(dp(12),dp(8),dp(12),dp(8));
            notice.setBackground(shape(messageError?ERROR_SURFACE:CARD,16));
            append(footer,notice,8);
        }
        showLevel();showTabs();
        bodyScroll.scrollTo(0,0);
        if(animate&&motionEnabled()&&bodyScroll.getVisibility()==View.VISIBLE){
            sheetBody.animate().cancel();sheetBody.setAlpha(.75f);sheetBody.setTranslationY(dp(8));
            sheetBody.animate().alpha(1).translationY(0).setDuration(220).setInterpolator(new DecelerateInterpolator()).start();
        }else{sheetBody.animate().cancel();sheetBody.setAlpha(1);sheetBody.setTranslationY(0);}
        updateGPS();updateActions();
    }
    private void homePanel(){
        LinearLayout shortcuts=row();
        weighted(shortcuts,shortcut(R.drawable.ic_geoar_home,"Rumah","Rumah",()->chooseShortcut("home","Rumah")),1,true);
        weighted(shortcuts,shortcut(R.drawable.ic_geoar_work,"Kantor","Kantor",()->chooseShortcut("work","Kantor")),1,false);
        weighted(shortcuts,shortcut(R.drawable.ic_geoar_star,"Favorit","Tujuan tersimpan",()->open(Panel.EXPLORE)),1,false);
        weighted(shortcuts,shortcut(R.drawable.ic_geoar_ar,"Kamera AR","Eksplorasi AR",this::requestDiscovery),1,false);
        append(sheetBody,shortcuts,0);
        if(NavCheckpoint.resumable(this))append(sheetBody,button("Lanjutkan navigasi tersimpan",true,this::resumeSavedNavigation),4);
    }
    /** Shown once after a finished walk or drive. Distance and time come from the matched route, not from a server. */
    private void arrivalPanel(){
        append(sheetBody,text("Anda sudah tiba",13,MUTED,false),6);
        TextView name=text(title(destination),24,INK,true);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);append(sheetBody,name,2);
        LinearLayout metrics=row();weighted(metrics,metric(arrivalDistance,walking?"jalan kaki":"mobil"),1,true);
        if(!arrivalTime.isEmpty())weighted(metrics,metric(arrivalTime,"waktu tempuh"),1,false);
        append(sheetBody,metrics,6);
        if(pendingTrip==null)append(sheetBody,text("Titik tujuan dari peta. Periksa pintu masuk dan keadaan sekitar.",12,MUTED,false),6);
        if(pendingTrip!=null){
            LinearLayout ask=column();ask.setBackground(shape(CARD,20));ask.setPadding(dp(16),dp(12),dp(16),dp(8));
            ask.addView(text("Catat di jurnal perjalanan?",16,INK,true));append(ask,text("Tempat, jarak, dan waktu, hanya di perangkat ini. Bisa dihapus di Pengaturan.",12,MUTED,false),2);
            LinearLayout answers=row();weighted(answers,choice("Catat",true,()->allowJournal(true)),1,true);weighted(answers,button("Jangan",false,()->allowJournal(false)),1,false);append(ask,answers,6);append(sheetBody,ask,6);
        }else if(!journalNote.isEmpty())append(sheetBody,linkRow(R.drawable.ic_geoar_journal,"Buka jurnal",journalNote,()->open(Panel.JOURNAL)),6);
        append(footer,button("Selesai",true,()->{clearDestination();GodotLink.tripClosed();}),6);
        if(pendingTrip==null)append(footer,button("Simpan tempat ini",false,()->open(Panel.SAVE)),0);
    }
    private void beginPick(LatLng initial){
        if(navigating||request!=Request.NONE||(panel!=Panel.MAIN&&panel!=Panel.RESULTS))return;
        if(map==null){toast("Peta belum siap.");return;}
        hideKeyboard();beforePick=panel;beforePickCollapsed=collapsed;
        picker.begin(destination==null?null:destination.point);
        if(initial!=null)picker.select(initial.getLatitude(),initial.getLongitude());
        following=false;centered=true;panel=Panel.PICK;collapsed=false;
        render(true);draw();
    }
    private void selectPick(LatLng point){
        if(panel!=Panel.PICK||!picker.select(point.getLatitude(),point.getLongitude()))return;
        source("destination",pointJSON(picker.point()));
        updatePickUI();
    }
    private void pickPanel(){
        heading.setText("Pilih titik tujuan");
        append(sheetBody,text("Ketuk peta untuk menempatkan atau memindahkan pin. Geser dan perbesar peta untuk memilih dengan teliti.",13,MUTED,false),0);
        pickCoordinates=text("",13,INK,true);append(sheetBody,pickCoordinates,8);
        pickConfirm=button("Gunakan titik ini",true,this::confirmPick);append(footer,pickConfirm,8);
        updatePickUI();
    }
    private void updatePickUI(){
        RouteGeometry.Point p=picker.point();
        if(pickCoordinates!=null)pickCoordinates.setText(p==null?"Belum ada titik yang dipilih":DestinationPicker.label(p));
        if(pickConfirm!=null)pickConfirm.setEnabled(picker.canConfirm());
    }
    private void confirmPick(){
        if(panel!=Panel.PICK||!picker.canConfirm())return;
        RouteGeometry.Point p=picker.finish();if(p==null)return;
        choose(new Network.Place(DestinationPicker.label(p),p.lat,p.lon),true);
    }
    private void cancelPick(){
        picker.cancel();panel=beforePick;collapsed=beforePickCollapsed;
        draw();render(true);
        if(route!=null&&panel==Panel.MAIN)fitRoute();
    }
    private void loadingPanel(String h,String subtitle){
        heading.setText(h);LinearLayout r=row();
        ProgressBar progressBar=new ProgressBar(this);progressBar.setIndeterminateTintList(ColorStateList.valueOf(TEAL));
        r.addView(progressBar,new LinearLayout.LayoutParams(dp(24),dp(24)));
        TextView t=text(subtitle,14,MUTED,false);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMarginStart(dp(12));r.addView(t,lp);
        append(sheetBody,r,8);append(footer,button("Batal",false,this::cancelRequest),8);
    }
    private void destinationPanel(boolean preview){
        heading.setText(title(destination));if(preview)headingValue.setText(km(route));
        heading.setContentDescription(destination.name);
        if(!collapsed){
            if(preview){
                if(alternatives.size()>1){
                    LinearLayout choices=row();
                    for(int i=0;i<alternatives.size();i++){final int selected=i;
                        weighted(choices,choice("Rute "+(i+1)+" · "+eta(alternatives.get(i)),i==routeIndex,()->selectAlternative(selected)),1,i==0);
                    }
                    append(sheetBody,choices,8);
                }
                append(sheetBody,text(eta(route)+(walking?" jalan kaki":" naik mobil"),14,MUTED,false),0);
            }
            LinearLayout modes=row();
            Button car=choice("Mobil",!walking,()->selectMode(false));Button foot=choice("Jalan kaki",walking,()->selectMode(true));
            car.setSelected(!walking);foot.setSelected(walking);car.setContentDescription("Mobil"+(!walking?", dipilih":""));foot.setContentDescription("Jalan kaki"+(walking?", dipilih":""));
            weighted(modes,car,1,true);weighted(modes,foot,1,false);append(sheetBody,modes,8);
            LinearLayout secondary=row();
            Button save=button("Simpan",false,()->open(Panel.SAVE));weighted(secondary,save,1,true);
            if(preview)weighted(secondary,button("Petunjuk",false,()->open(Panel.STEPS)),1,false);
            else weighted(secondary,button("Ganti tujuan",false,this::clearDestination),1,false);
            weighted(secondary,button("Lainnya",false,()->moreActions(preview)),1,false);
            append(sheetBody,secondary,0);
            if(journeyLeg>=0)append(sheetBody,text("Segmen "+(journeyLeg+1)+"/"+journey.stops.size()+" · "+(route!=null&&route.offline?"perlu hitung ulang":"perjalanan"),12,MUTED,true),4);
        }
        primaryButton=button(preview&&route.offline?"Hitung ulang online":preview?(walking?"Mulai jalan":"Mulai navigasi"):"Hitung rute",true,preview&&!route.offline?this::toggleNavigation:()->calculate(false));
        append(footer,primaryButton,8);
        if(!collapsed&&preview)append(footer,text(route.imported?"Jalur impor · belum diverifikasi · jalan kaki":route.offline?"Rute lama · hitung ulang online sebelum navigasi":"Estimasi perjalanan · navigasi beta",11,MUTED,false),4);
    }
    private void moreActions(boolean preview){
        List<String> names=new ArrayList<>();List<Runnable> actions=new ArrayList<>();
        if(preview){names.add("Hitung ulang");actions.add(()->calculate(false));}
        if(journeyLeg<0){names.add("Tambah tujuan ke perjalanan");actions.add(this::addJourneyStop);}
        names.add("Rute & perjalanan");actions.add(()->open(Panel.ROUTES));
        new AlertDialog.Builder(this).setTitle(destination.name).setItems(names.toArray(new String[0]),(d,i)->actions.get(i).run()).setNegativeButton("Tutup",null).show();
    }
    private void navigationPanel(){
        if(journeyLeg>=0)append(sheetBody,text("Segmen "+(journeyLeg+1)+"/"+journey.stops.size()+" · "+journey.prepared()+" tersimpan",12,MUTED,true),4);
        navRemaining=text(remainingLabel.isEmpty()?"Memeriksa posisi…":remainingLabel,20,INK,true);append(sheetBody,navRemaining,6);
        TextView dest=text(title(destination),13,MUTED,false);dest.setMaxLines(1);dest.setEllipsize(TextUtils.TruncateAt.END);append(sheetBody,dest,2);
        navBar=(ProgressBar)bar(routePercent());navBar.setContentDescription("Progres perjalanan");
        LinearLayout.LayoutParams barParams=new LinearLayout.LayoutParams(-1,dp(6));barParams.topMargin=dp(10);barParams.bottomMargin=dp(6);sheetBody.addView(navBar,barParams);
        LinearLayout secondary=row();
        Button voiceButton=button(voice?"Suara aktif":"Suara mati",false,()->toggleVoice());weighted(secondary,voiceButton,1,true);
        recalcButton=button(rerouting?"Menghitung…":"Hitung ulang",false,()->reroute(true));weighted(secondary,recalcButton,1,false);
        append(sheetBody,secondary,8);
        Button stop=button("Akhiri navigasi",false,this::toggleNavigation);
        stop.setTextColor(RED);stop.setBackground(new InsetDrawable(ripple(ERROR_SURFACE,26,0),0,dp(3),0,dp(3)));
        if(walking){
            LinearLayout actions=row();
            weighted(actions,button("Buka kamera AR",true,this::requestAR),3,true);
            weighted(actions,stop,2,false);
            append(footer,actions,2);
        }else append(footer,stop,2);
    }
    private void chooseShortcut(String key,String label){
        Network.Place p=stored(key);
        if(p!=null){choose(p);return;}
        if(destination!=null){saveAs(key,destination);return;}
        toast(label+" belum diatur. Pilih tujuan lalu ketuk Simpan.");
        open(Panel.EXPLORE);
    }
    private void resultsPanel(){
        heading.setText("Hasil pencarian");
        if(results.isEmpty())append(sheetBody,text("Tempat tidak ditemukan. Coba nama atau alamat lain.",14,MUTED,false),8);
        for(int i=0;i<results.size();i++){
            Network.Place p=results.get(i);
            Button result=placeRow(p.name,()->choose(p));append(sheetBody,result,i==0?0:8);
            if(motionEnabled()&&i<6){result.setAlpha(.75f);result.setTranslationY(dp(4));result.animate().alpha(1).translationY(0).setStartDelay(i*40L).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();}
        }
    }
    private Button placeRow(String label,Runnable action){
        Button b=button(label,false,action);b.setTypeface(Fonts.body(this));b.setTextSize(14);b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        b.setBackground(new InsetDrawable(ripple(CARD,18,0),0,dp(2),0,dp(2)));b.setPadding(dp(16),dp(10),dp(16),dp(10));return b;
    }
    private void explorePanel(){
        heading.setText("Jelajah");
        append(sheetBody,linkRow(R.drawable.ic_geoar_ar,"Eksplorasi AR","Lihat landmark sekitar lewat kamera",this::requestDiscovery),0);
        append(sheetBody,text("Tujuan tersimpan",14,INK,true),6);
        for(String key:new String[]{"home","work"}){
            Network.Place p=stored(key);String label=key.equals("home")?"Rumah":"Kantor";
            if(p!=null)append(sheetBody,placeRow(label+" · "+p.name,()->choose(p)),6);
            else append(sheetBody,placeRow("Atur "+label,()->{if(destination!=null)saveAs(key,destination);else{toast("Cari tujuan terlebih dahulu, lalu Simpan sebagai "+label+".");panel=Panel.MAIN;render(true);search.requestFocus();}}),6);
        }
        savedList("favorites","Favorit");savedList("history","Riwayat terbaru");
    }
    private void savedList(String key,String label){
        List<Network.Place> all=list(key);if(all.isEmpty())return;
        append(sheetBody,text(label,14,INK,true),6);append(sheetBody,text("Geser ke kiri untuk menghapus.",12,MUTED,false),2);
        for(Network.Place p:all)append(sheetBody,swipe(placeRow(p.name,()->choose(p)),()->{
            List<Network.Place> now=list(key);int at=-1;for(int i=0;i<now.size()&&at<0;i++)if(now.get(i).same(p))at=i;if(at<0)return;
            now.remove(at);writeList(key,now);final int index=at;int y=bodyScroll.getScrollY();render(false);bodyScroll.post(()->bodyScroll.scrollTo(0,y));
            offerUndo(title(p)+" dihapus",()->{List<Network.Place> back=list(key);if(back.stream().noneMatch(x->x.same(p)))back.add(Math.min(index,back.size()),p);writeList(key,back);if(panel==Panel.EXPLORE)render(false);});
        }),6);
    }
    // ---- Journal ----
    private void loadJournal(){
        summary=null;
        disk.submit(()->{JournalStore.Summary s=null;try{s=journal.summary(System.currentTimeMillis(),TimeZone.getDefault());}catch(RuntimeException ignored){}
            final JournalStore.Summary loaded=s;runOnUiThread(()->{if(destroyed)return;summary=loaded;if(panel==Panel.JOURNAL){int y=bodyScroll.getScrollY();if(loaded==null)toast("Jurnal tidak dapat dibuka.");else{render(false);bodyScroll.post(()->bodyScroll.scrollTo(0,y));}}});});
    }
    /** Changes the journal in the background and shows the new numbers. */
    private void changeJournal(Runnable change){
        disk.submit(()->{try{change.run();}catch(RuntimeException e){runOnUiThread(()->{if(!destroyed)toast("Jurnal tidak dapat diubah.");});}
            JournalStore.Summary s=null;try{s=journal.summary(System.currentTimeMillis(),TimeZone.getDefault());}catch(RuntimeException ignored){}
            final JournalStore.Summary loaded=s;runOnUiThread(()->{if(destroyed||loaded==null)return;summary=loaded;if(panel==Panel.JOURNAL){int y=bodyScroll.getScrollY();render(false);bodyScroll.post(()->bodyScroll.scrollTo(0,y));}});});
    }
    private void allowJournal(boolean yes){
        prefs.edit().putBoolean("journal",yes).apply();JournalStore.Trip t=pendingTrip;pendingTrip=null;
        if(yes&&t!=null)store(t);render(false);
    }
    private void openTrip(){tripOpen=true;tripStarted=System.currentTimeMillis();walked.start(progress,SystemClock.elapsedRealtime());nearGoal.reset();engine.reset();pendingTrip=null;journalNote="";}
    /** Ends the running trip. A stopped trip counts only for the metres walked; the person is asked once, after an arrival. */
    private void closeTrip(boolean arrived){
        if(!tripOpen)return;tripOpen=false;if(destination==null)return;
        JournalStore.Trip t=new JournalStore.Trip(destination,tripStarted,System.currentTimeMillis(),trip.elapsed(SystemClock.elapsedRealtime())/1000,walking?walked.metres():Math.max(0,progress-navStartedAt),walking,arrived);
        if(!arrived&&(!walking||t.metres<JournalMath.MIN_TRIP_METRES))return;
        if(!prefs.contains("journal")){if(arrived)pendingTrip=t;}
        else if(prefs.getBoolean("journal",false))store(t);
    }
    private void store(JournalStore.Trip t){
        disk.submit(()->{String note;try{note=journal.add(t);if(!note.isEmpty())note="Tersimpan di jurnal · "+note;}catch(RuntimeException e){note=t.arrived?"Jurnal tidak dapat disimpan":"";}
            final String shown=note;runOnUiThread(()->{if(destroyed)return;journalNote=shown;if(arrivalDistance!=null&&panel==Panel.MAIN)render(false);});});
    }
    private void journalPanel(){
        heading.setText("Jurnal perjalanan");
        if(summary==null){skeleton("Memuat jurnal…",4);return;}
        boolean on=prefs.getBoolean("journal",false);
        if(!on){
            append(sheetBody,text("Catat tempat yang Anda datangi, jarak jalan kaki, dan target pribadi. Semua tersimpan hanya di perangkat ini.",14,MUTED,false),0);
            append(sheetBody,button("Nyalakan jurnal",true,()->allowJournal(true)),6);
        }
        if(on||!summary.places.isEmpty()||summary.walked>0){
            LinearLayout totals=row();
            weighted(totals,metric(summary.walked<1000?distance(summary.walked):JournalMath.km(summary.walked)+" km","jalan kaki"),1,true);weighted(totals,metric(""+summary.places.size(),"tempat"),1,false);weighted(totals,metric(""+summary.trips,"perjalanan"),1,false);append(sheetBody,totals,4);
            goals();
            append(sheetBody,text("Tempat ditemukan",16,INK,true),6);
            append(sheetBody,text(summary.places.isEmpty()?"Belum ada. Tempat masuk ke sini setelah Anda tiba dengan navigasi.":"Ketuk untuk pergi lagi, geser ke kiri untuk menghapus.",12,MUTED,false),2);
            long now=System.currentTimeMillis();
            for(JournalStore.Place p:summary.places){
                View item=linkRow(R.drawable.ic_geoar_place,ArExperience.shortName(p.name),JournalMath.date(p.last,now,TimeZone.getDefault())+(p.visits>1?" · "+p.visits+" kunjungan":""),()->choose(new Network.Place(p.name,p.point.lat,p.point.lon)));
                item.setBackground(ripple(CARD,18,0));
                append(sheetBody,swipe(item,()->{summary.places.remove(p);changeJournal(()->journal.remove(p.id));offerUndo(ArExperience.shortName(p.name)+" dihapus dari jurnal",()->changeJournal(()->journal.restore(p)));}),6);
            }
        }
        append(sheetBody,text("Warna jalur AR",16,INK,true),6);LinearLayout colours=row();
        String[] keys={"mint","magenta","blue"},names={"Mint","Magenta","Biru"};String chosen=prefs.getString("pathColour","mint");
        for(int i=0;i<3;i++){final String key=keys[i];Button b=choice(names[i],key.equals(chosen),()->{prefs.edit().putString("pathColour",key).apply();int y=bodyScroll.getScrollY();render(false);bodyScroll.post(()->bodyScroll.scrollTo(0,y));});
            GradientDrawable dot=shape(0xff000000|Ar3dPlan.CORE_RGB[Ar3dPlan.tint(key)],7);dot.setBounds(0,0,dp(14),dp(14));b.setCompoundDrawables(dot,null,null,null);b.setCompoundDrawablePadding(dp(6));b.setContentDescription(names[i]+(key.equals(chosen)?", dipilih":""));weighted(colours,b,1,i==0);}
        append(sheetBody,colours,4);
    }
    private void goals(){
        LinearLayout title=row();title.addView(text("Target pribadi",16,INK,true),new LinearLayout.LayoutParams(0,-2,1));
        Button edit=button(editGoals?"Selesai":"Ubah",false,()->{editGoals=!editGoals;int y=bodyScroll.getScrollY();render(false);bodyScroll.post(()->bodyScroll.scrollTo(0,y));});edit.setContentDescription(editGoals?"Selesai mengubah target":"Ubah target");title.addView(edit,new LinearLayout.LayoutParams(-2,dp(48)));append(sheetBody,title,6);
        int km=prefs.getInt("goalKm",5),places=prefs.getInt("goalPlaces",3);
        if(editGoals){
            append(sheetBody,stepper("Jalan kaki per minggu","goalKm",km,JournalMath.MAX_WEEK_KM," km"),4);append(sheetBody,stepper("Tempat baru per bulan","goalPlaces",places,JournalMath.MAX_MONTH_PLACES," tempat"),4);return;
        }
        if(km>0)goal("Jalan kaki minggu ini",JournalMath.km(summary.week)+" / "+km+" km",JournalMath.percent(summary.week,km*1000.0));
        if(places>0)goal("Tempat baru bulan ini",summary.monthPlaces+" / "+places,JournalMath.percent(summary.monthPlaces,places));
        if(km<=0&&places<=0)append(sheetBody,text("Target dimatikan.",12,MUTED,false),2);
    }
    private void goal(String label,String value,int percent){
        LinearLayout card=column();card.setBackground(shape(CARD,18));card.setPadding(dp(16),dp(10),dp(16),dp(14));LinearLayout top=row();
        top.addView(text(label,14,INK,false),new LinearLayout.LayoutParams(0,-2,1));top.addView(text(value,16,TEAL,true));card.addView(top);
        View line=bar(percent);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(6));lp.topMargin=dp(8);line.setContentDescription(label+" "+percent+"%");card.addView(line,lp);append(sheetBody,card,4);
    }
    /** Minus and plus around a number. Zero turns the goal off. */
    private View stepper(String label,String key,int value,int most,String unit){
        LinearLayout card=row();card.setBackground(shape(CARD,18));card.setPadding(dp(16),dp(4),dp(6),dp(4));LinearLayout words=column();
        words.addView(text(label,14,INK,false));TextView amount=text(value==0?"Mati":value+unit,16,TEAL,true);amount.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);words.addView(amount);card.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton less=iconButton(R.drawable.ic_geoar_minus,"Kurangi "+label,()->{}),more=iconButton(R.drawable.ic_geoar_plus,"Tambah "+label,()->{});
        less.setBackground(ripple(PALE,24,0));more.setBackground(ripple(PALE,24,0));int[] now={value};
        Runnable show=()->{amount.setText(now[0]==0?"Mati":now[0]+unit);less.setEnabled(now[0]>0);more.setEnabled(now[0]<most);less.setAlpha(now[0]>0?1:.4f);more.setAlpha(now[0]<most?1:.4f);};
        less.setOnClickListener(v->{now[0]=Math.max(0,now[0]-1);prefs.edit().putInt(key,now[0]).apply();show.run();});more.setOnClickListener(v->{now[0]=Math.min(most,now[0]+1);prefs.edit().putInt(key,now[0]).apply();show.run();});show.run();
        card.addView(less,new LinearLayout.LayoutParams(dp(48),dp(48)));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(48),dp(48));lp.setMarginStart(dp(8));card.addView(more,lp);return card;
    }
    private void savePanel(){
        heading.setText("Simpan tujuan");
        if(destination==null){append(sheetBody,text("Pilih tujuan terlebih dahulu.",14,MUTED,false),0);return;}
        Network.Place p=destination;append(sheetBody,text(p.name,14,MUTED,false),0);
        append(sheetBody,placeRow("Jadikan Rumah",()->saveAs("home",p)),8);
        append(sheetBody,placeRow("Jadikan Kantor",()->saveAs("work",p)),8);
        boolean favorite=list("favorites").stream().anyMatch(place->place.same(p));
        append(sheetBody,placeRow(favorite?"Hapus dari favorit":"Tambah ke favorit",()->saveAs("favorites",p)),8);
    }
    private void saveAs(String key,Network.Place p){
        try{
            if(key.equals("favorites")){
                List<Network.Place> entries=list(key);boolean removed=entries.removeIf(x->x.same(p));if(!removed)entries.add(0,p);writeList(key,entries);
            }else prefs.edit().putString(key,p.json().toString()).apply();
            toast("Tujuan tersimpan diperbarui");panel=Panel.MAIN;collapsed=false;render(true);
        }catch(JSONException e){toast("Tujuan tidak dapat disimpan");}
    }
    private void stepsPanel(){
        heading.setText("Petunjuk rute");
        if(route==null){append(sheetBody,text("Hitung rute dahulu.",14,MUTED,false),0);return;}
        int i=0;for(Network.Step step:route.steps){
            LinearLayout item=column();item.setBackground(shape(CARD,18));item.setPadding(dp(16),dp(10),dp(16),dp(10));
            item.addView(text(step.instruction,14,INK,true));append(item,text(distance(step.length),13,MUTED,false),4);append(sheetBody,item,i++==0?0:8);
        }
    }
    private void settingsPanel(){
        heading.setText("Pengaturan Map.AR");
        append(sheetBody,text("Tema",14,INK,true),0);
        LinearLayout themes=row();
        String theme=prefs.getString("theme","system");
        weighted(themes,choice("Sistem",theme.equals("system"),()->changeTheme("system")),1,true);
        weighted(themes,choice("Terang",theme.equals("light"),()->changeTheme("light")),1,false);
        weighted(themes,choice("Gelap",theme.equals("dark"),()->changeTheme("dark")),1,false);
        append(sheetBody,themes,8);
        append(sheetBody,placeRow("Kompatibilitas perangkat",()->new AlertDialog.Builder(this).setTitle("Kompatibilitas perangkat").setMessage(DeviceCapabilities.report(this)).setPositiveButton("Tutup",null).show()),8);
        append(sheetBody,placeRow("AR Sandbox",()->PracticeActivity.launch(this,route,null,null,walking)),8);
        append(sheetBody,text("Mode simulasi · bukan navigasi aktual",12,MUTED,false),0);
        if(!navigating&&destination!=null&&route==null)append(sheetBody,placeRow("AR Sandbox · rute dari pusat peta",()->{
            if(map==null||map.getCameraPosition().target==null){toast("Peta belum siap.");return;}
            LatLng start=map.getCameraPosition().target;
            if(RouteGeometry.distance(new RouteGeometry.Point(start.getLatitude(),start.getLongitude()),destination.point)<15){
                toast("Geser peta agar lokasi awal berada di tengah, berbeda dari tujuan.");return;
            }
            new AlertDialog.Builder(this).setTitle("Titik awal simulasi")
                .setMessage(String.format(Locale.US,"Pusat peta: %.5f, %.5f. Rute online ini hanya untuk simulasi, bukan posisi aktual.",start.getLatitude(),start.getLongitude()))
                .setPositiveButton("Hitung rute simulasi",(dialog,i)->PracticeActivity.launch(this,null,new RouteGeometry.Point(start.getLatitude(),start.getLongitude()),destination,walking))
                .setNegativeButton("Batal",null).show();
        }),8);
        option("Hitung ulang rute otomatis","autoReroute",true);
        option("Rekam perjalanan (lokal)","recordTrip",false);
        option("Depth / occlusion bila tersedia","depth",true);
        option("Label tujuan AR","arLandmark",true);
        option("Landmark sekitar AR (data peta)","arSpatialPois",true);
        option("Mini map AR","arMiniRoute",true);
        option("Suara arah AR (stereo)","arAudio",false);
        option("Getaran waypoint AR","arHaptic",true);
        option("Kompas HUD AR","arAzimuth",true);
        option("Penstabil posisi jalan kaki (langkah + kompas)","positionEngine",true);
        option("Catat jurnal perjalanan","journal",false);
        option("Tampilan AR 3D","ar3d",true);
        option("Navigasi latar belakang (notifikasi)","backgroundNav",false);
        option("Utamakan rute tanpa tol","avoidTolls",false);
        option("Utamakan rute tanpa feri","avoidFerries",false);
        if(BuildConfig.GEOSPATIAL_CONFIGURED)option("Geospatial AR (layanan Google)","geospatial",false);
        else append(sheetBody,text("Geospatial AR: belum dikonfigurasi pada build ini.",12,MUTED,false),8);
        append(sheetBody,placeRow("Simpan area peta",()->open(Panel.OFFLINE)),8);
        Switch history=new Switch(this);history.setTypeface(Fonts.body(this));history.setText("Simpan riwayat navigasi");history.setTextSize(14);history.setTextColor(INK);history.setMinHeight(dp(48));
        history.setChecked(prefs.getBoolean("historyEnabled",false));history.setOnCheckedChangeListener((v,on)->{
            SharedPreferences.Editor edit=prefs.edit().putBoolean("historyEnabled",on);if(!on)edit.remove("history");edit.apply();
        });append(sheetBody,history,0);
        append(sheetBody,placeRow("Server pencarian dan rute",()->open(Panel.SERVERS)),8);
        append(sheetBody,placeRow("Sumber peta dan atribusi",()->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://openfreemap.org/quick_start/")))),8);
        append(sheetBody,placeRow("Hapus seluruh jurnal",()->new AlertDialog.Builder(this).setMessage("Hapus semua tempat, jarak, dan perjalanan di jurnal? Ini tidak dapat diurungkan.")
            .setPositiveButton("Hapus",(d,i)->{changeJournal(()->journal.clear());toast("Jurnal dihapus");}).setNegativeButton("Batal",null).show()),8);
        append(sheetBody,placeRow("Hapus semua tujuan tersimpan",()->new AlertDialog.Builder(this).setMessage("Hapus Rumah, Kantor, favorit, dan riwayat?")
            .setPositiveButton("Hapus",(d,i)->{prefs.edit().remove("home").remove("work").remove("favorites").remove("history").apply();toast("Tujuan tersimpan dihapus");})
            .setNegativeButton("Batal",null).show()),8);
        append(sheetBody,text("Pencarian dan rute baru memerlukan internet. Kata pencarian dan lokasi awal/tujuan dikirim ke layanan yang dipilih. Rute, rekaman, dan jurnal hanya ada di perangkat dan dapat dihapus. Penstabil posisi membaca sensor gerak selama navigasi jalan kaki dan tidak menyimpannya. Geospatial opsional menggunakan layanan Google untuk posisi visual. Navigasi layar mati bersifat opsional dengan notifikasi; kamera selalu ditutup saat aplikasi tidak aktif.",13,MUTED,false),16);
        append(sheetBody,text("Map.AR "+BuildConfig.VERSION_NAME+" · Android",12,MUTED,false),16);
    }
    private void serversPanel(){
        heading.setText("Server");
        EditText s=new EditText(this);s.setSingleLine(true);s.setText(prefs.getString("search",Network.DEFAULT_SEARCH));s.setTextSize(14);s.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        EditText r=new EditText(this);r.setSingleLine(true);r.setText(prefs.getString("route",Network.DEFAULT_ROUTE));r.setTextSize(14);r.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        append(sheetBody,text("Nominatim (HTTPS)",14,INK,true),0);append(sheetBody,s,4);append(sheetBody,text("Valhalla (HTTPS)",14,INK,true),16);append(sheetBody,r,4);
        append(sheetBody,button("Kembalikan default",false,()->{prefs.edit().remove("search").remove("route").apply();render(true);}),8);
        append(footer,button("Simpan",true,()->{
            String a=s.getText().toString().trim(),b=r.getText().toString().trim();
            if(!a.startsWith("https://")||!b.startsWith("https://")){toast("Server harus menggunakan HTTPS");return;}
            prefs.edit().putString("search",a).putString("route",b).apply();hideKeyboard();panel=Panel.SETTINGS;render(true);
        }),8);
    }
    private void changeTheme(String choice){
        if(choice.equals(prefs.getString("theme","system")))return;
        prefs.edit().putString("theme",choice).commit();renew();
    }
    private void option(String title,String key,boolean defaultValue){
        Switch cb=new Switch(this);cb.setTypeface(Fonts.body(this));cb.setText(title);cb.setTextSize(14);cb.setTextColor(INK);cb.setMinHeight(dp(48));
        cb.setChecked(prefs.getBoolean(key,defaultValue));cb.setOnCheckedChangeListener((v,on)->{
            SharedPreferences.Editor edit=prefs.edit().putBoolean(key,on);
            if(key.equals("saveLocalRoute")&&!on)edit.remove("lastRoute");
            if(key.equals("recordTrip")&&!on)edit.remove("lastTrip");
            edit.apply();
        });append(sheetBody,cb,0);
    }
    private void updateMapModeButton(){
        if(mapModeButton==null)return;
        mapModeButton.setContentDescription("Tampilan peta: "+MapPresentation.label(mapMode));
        mapModeButton.setSelected(mapMode!=MapPresentation.FLAT);
    }
    private void updateMapAttribution(){
        if(mapCredit==null||style==null)return;
        String base=style.getSource("osm")!=null?"© OpenStreetMap contributors · MapLibre":
            prefs.getString("offlineStyle","").isEmpty()?"OpenFreeMap © OpenMapTiles · OpenStreetMap":"MapLibre · atribusi penyedia pada peta";
        mapCredit.setText(base+(MapPresentation.relief(mapMode)&&immersiveMap.hasRelief?" · DEM Mapzen (atribusi)":""));
    }
    private void applyMapMode(boolean animate){
        updateMapModeButton();
        if(map==null)return;
        if(style!=null)immersiveMap.apply(style,mapMode);
        map.getUiSettings().setTiltGesturesEnabled(MapPresentation.buildings(mapMode));
        map.getUiSettings().setRotateGesturesEnabled(true);
        CameraPosition old=map.getCameraPosition();
        double pitch=MapPresentation.pitch(mapMode,old.tilt);
        if(Math.abs(pitch-old.tilt)>.1){
            org.maplibre.android.camera.CameraUpdate update=CameraUpdateFactory.newCameraPosition(new CameraPosition.Builder(old).tilt(pitch).build());
            if(animate)camera(update,380);else map.moveCamera(update);
        }
        updateMapAttribution();
    }
    private void cycleMapMode(){
        mapMode=MapPresentation.next(mapMode);prefs.edit().putInt("mapPresentation",mapMode).apply();
        applyMapMode(true);toast("Peta "+MapPresentation.label(mapMode));
        if(MapPresentation.buildings(mapMode)){
            if(style!=null&&!immersiveMap.hasBuildings)toast("Bangunan 3D belum tersedia pada peta ini.");
            else if(map!=null&&map.getCameraPosition().zoom<MapPresentation.BUILDING_MIN_ZOOM)toast("Perbesar peta untuk melihat bangunan 3D.");
        }else if(MapPresentation.relief(mapMode)&&style!=null&&!immersiveMap.hasRelief)toast("Relief belum tersedia · peta tetap dapat digunakan.");
    }
    private void loadMapStyle(){
        if(map==null)return;style=null;
        String custom=prefs.getString("offlineStyle","");
        String url=OfflineMaps.allowedStyle(custom)?custom:OfflineMaps.defaultStyle(dark);
        final int token=++styleGeneration;
        mapCredit.setText(custom.isEmpty()?"OpenFreeMap © OpenMapTiles · data OpenStreetMap":"MapLibre · atribusi penyedia pada peta");
        map.setStyle(new Style.Builder().fromUri(url),loaded->{
                if(destroyed||token!=styleGeneration)return;
                immersiveMap.install(loaded,dark);immersiveMap.apply(loaded,mapMode);
                loaded.addSource(new GeoJsonSource("mapar-accuracy"));loaded.addSource(new GeoJsonSource("mapar-route"));loaded.addSource(new GeoJsonSource("mapar-gps"));loaded.addSource(new GeoJsonSource("mapar-destination"));
                loaded.addLayer(new LineLayer("mapar-route-outline","mapar-route").withProperties(lineColor(dark?0x5552ffc0:0xff0b5c46),lineWidth(dark?13f:9f),lineCap(org.maplibre.android.style.layers.Property.LINE_CAP_ROUND),lineJoin(org.maplibre.android.style.layers.Property.LINE_JOIN_ROUND)));
                loaded.addLayer(new LineLayer("mapar-route-line","mapar-route").withProperties(lineColor(CyberHud.MINT),lineWidth(6f),lineCap(org.maplibre.android.style.layers.Property.LINE_CAP_ROUND),lineJoin(org.maplibre.android.style.layers.Property.LINE_JOIN_ROUND)));
                loaded.addLayer(new FillLayer("mapar-accuracy-fill","mapar-accuracy").withProperties(fillColor(CyberHud.MINT),fillOpacity(.18f),fillOutlineColor(0xff0b7a5c)));
                installFacing(loaded,"mapar-gps");
                loaded.addLayer(new CircleLayer("mapar-gps-dot","mapar-gps").withProperties(circleRadius(8f),circleColor(CyberHud.WHITE),circleStrokeColor(0xff0b7a5c),circleStrokeWidth(4f)));
                installDestinationPin(loaded,"mapar-destination");
                style=loaded;applyMapMode(false);updateMapAttribution();draw();if(panel!=Panel.PICK){if(route!=null&&!navigating)fitRoute();else if(mapUsable())recenter(false);}
        });
        // External style unavailable: preserve a route/location overlay with the OSM raster fallback.
        clock.postDelayed(()->{if(!destroyed&&token==styleGeneration&&style==null){
            ++styleGeneration;mapCredit.setText("© OpenStreetMap contributors · MapLibre · Valhalla");
            map.setStyle(new Style.Builder().fromJson(mapStyle()),loaded->{if(destroyed)return;immersiveMap.install(loaded,dark);installFacing(loaded,"gps");installDestinationPin(loaded,"destination");style=loaded;applyMapMode(false);updateMapAttribution();draw();if(panel!=Panel.PICK){if(route!=null&&!navigating)fitRoute();else if(mapUsable())recenter(false);}});
        }},12000);
    }
    private void offlinePanel(){
        heading.setText("Simpan area peta");
        append(sheetBody,text("Hanya tampilan peta, bukan penghitungan rute. Simpan area sekitar posisi peta (±1 km, zoom 12–16) dari OpenFreeMap. Unduhan dibatasi; pilih ulang tema untuk mengunduh style yang berbeda bila diperlukan.",13,MUTED,false),0);
        EditText url=new EditText(this);url.setText(prefs.getString("offlineStyle",""));url.setSingleLine(true);url.setHint("URL style HTTPS berlisensi");url.setTextSize(13);url.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        append(sheetBody,url,8);
        CheckBox permit=new CheckBox(this);permit.setText("Penyedia saya mengizinkan penggunaan offline dan penyimpanan tile");permit.setTextColor(INK);append(sheetBody,permit,8);
        TextView state=text("Tidak ada unduhan aktif.",12,MUTED,false);
        Button download=button("Unduh area ini",true,()->{
            if(map==null||map.getCameraPosition().target==null){toast("Peta belum siap.");return;}
            String current=OfflineMaps.defaultStyle(dark);LatLng center=map.getCameraPosition().target;
            if(!prefs.getString("offlineStyle","").isEmpty()){prefs.edit().remove("offlineStyle").apply();loadMapStyle();}
            offlineMaps.download(current,center,state::setText);
        });sheetBody.addView(download,1);append(sheetBody,state,8);
        append(sheetBody,button("Gunakan style khusus & unduh area",false,()->{
            String value=url.getText().toString().trim();
            if(!permit.isChecked()||!OfflineMaps.allowedStyle(value)||map==null){toast("Masukkan style HTTPS berlisensi dan konfirmasi hak offline.");return;}
            LatLng center=map.getCameraPosition().target;if(center==null)return;
            prefs.edit().putString("offlineStyle",value).apply();hideKeyboard();loadMapStyle();
            offlineMaps.download(value,center,state::setText);
        }),8);
        append(sheetBody,button("Unduh area depan rute",false,()->{
            if(route==null){toast("Buka rute dahulu.");return;}
            double at=Math.min(route.lengths[route.lengths.length-1],progress+1200);
            RouteGeometry.Point p=ArMath.at(route.points,route.lengths,at);
            String custom=prefs.getString("offlineStyle","");
            String style=OfflineMaps.allowedStyle(custom)?custom:OfflineMaps.defaultStyle(dark);
            offlineMaps.download(style,new LatLng(p.lat,p.lon),state::setText);
        }),8);
        append(sheetBody,button("Hentikan unduhan",false,()->{offlineMaps.stop();state.setText("Unduhan dihentikan.");}),8);
        append(sheetBody,button("Hapus area tersimpan",false,()->offlineMaps.clear(state::setText)),8);
        append(sheetBody,button("Kembali ke peta standar",false,()->{offlineMaps.stop();prefs.edit().remove("offlineStyle").apply();loadMapStyle();render(false);}),8);
    }
    private String mapStyle(){
        return """
        {"version":8,"sources":{
          "osm":{"type":"raster","tiles":["https://tile.openstreetmap.org/{z}/{x}/{y}.png"],"tileSize":256,"maxzoom":19,"attribution":"© OpenStreetMap contributors"},
          "route":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}},
          "accuracy":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}},
          "gps":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}},
          "destination":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}}
        },"layers":[
          {"id":"base","type":"raster","source":"osm","paint":{%s}},
          {"id":"route-outline","type":"line","source":"route","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"#0b5c46","line-width":9}},
          {"id":"route-line","type":"line","source":"route","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"#52ffc0","line-width":6}},
          {"id":"accuracy-fill","type":"fill","source":"accuracy","paint":{"fill-color":"#52ffc0","fill-opacity":0.15,"fill-outline-color":"#0b7a5c"}},
          {"id":"gps-dot","type":"circle","source":"gps","paint":{"circle-radius":8,"circle-color":"#eaf4f2","circle-stroke-width":4,"circle-stroke-color":"#0b7a5c"}}
        ]}
        """.replace("%s",dark?"\"raster-saturation\":-0.92,\"raster-brightness-min\":0.04,\"raster-brightness-max\":0.61,\"raster-contrast\":0.19":"\"raster-opacity\":1");
    }
    /** Triangle on the position dot that points where the camera faces, with a soft beam in front of it. Lies below the dot. */
    private void installFacing(Style loaded,String sourceId){
        int size=dp(112);float c=size/2f;android.graphics.Bitmap b=android.graphics.Bitmap.createBitmap(size,size,android.graphics.Bitmap.Config.ARGB_8888);
        b.setDensity(getResources().getDisplayMetrics().densityDpi);
        android.graphics.Canvas k=new android.graphics.Canvas(b);android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        int beam=dark?CyberHud.MINT:0xff0b7a5c;
        p.setShader(new android.graphics.RadialGradient(c,c,c,(beam&0xffffff)|0x99000000,beam&0xffffff,android.graphics.Shader.TileMode.CLAMP));
        k.drawArc(0,0,size,size,-90-28,56,true,p);p.setShader(null);
        android.graphics.Path tip=new android.graphics.Path();tip.moveTo(c-dp(9),c-dp(9));tip.lineTo(c,c-dp(25));tip.lineTo(c+dp(9),c-dp(9));tip.close();
        p.setStrokeJoin(android.graphics.Paint.Join.ROUND);p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(dp(7));p.setColor(CyberHud.WHITE);k.drawPath(tip,p);
        p.setStyle(android.graphics.Paint.Style.FILL_AND_STROKE);p.setStrokeWidth(dp(3.5f));p.setColor(0xff0b7a5c);k.drawPath(tip,p);
        loaded.addImage("mapar-facing-image",b);
        SymbolLayer layer=new SymbolLayer("mapar-facing",sourceId).withProperties(
            iconImage("mapar-facing-image"),iconAllowOverlap(true),iconIgnorePlacement(true),iconOpacity(0f),
            iconPitchAlignment(org.maplibre.android.style.layers.Property.ICON_PITCH_ALIGNMENT_MAP),iconRotationAlignment(org.maplibre.android.style.layers.Property.ICON_ROTATION_ALIGNMENT_MAP));
        if(loaded.getLayer("gps-dot")!=null)loaded.addLayerBelow(layer,"gps-dot");else loaded.addLayer(layer);
        facing.repeat();
    }
    /** An uncertain compass shows a faint triangle; without any compass there is only the dot. */
    private void onFacing(double degrees,boolean reliable){
        if(destroyed||style==null||arView!=null)return;
        org.maplibre.android.style.layers.Layer layer=style.getLayer("mapar-facing");
        if(layer!=null)layer.setProperties(iconRotate((float)degrees),iconOpacity(reliable?1f:.45f));
    }
    private void watchFacing(){facing.set(foreground&&arView==null);}
    private void installDestinationPin(Style loaded,String sourceId){
        android.graphics.drawable.Drawable d=getDrawable(R.drawable.ic_geoar_pin);
        android.graphics.Bitmap b=android.graphics.Bitmap.createBitmap(dp(34),dp(40),android.graphics.Bitmap.Config.ARGB_8888);
        b.setDensity(getResources().getDisplayMetrics().densityDpi);
        d.setBounds(0,0,b.getWidth(),b.getHeight());d.draw(new android.graphics.Canvas(b));
        loaded.addImage("mapar-pin-image",b);
        loaded.addLayer(new SymbolLayer("mapar-destination-pin",sourceId).withProperties(
            iconImage("mapar-pin-image"),iconAnchor(org.maplibre.android.style.layers.Property.ICON_ANCHOR_BOTTOM),iconAllowOverlap(true),iconIgnorePlacement(true),
            iconPitchAlignment(org.maplibre.android.style.layers.Property.ICON_PITCH_ALIGNMENT_VIEWPORT),iconRotationAlignment(org.maplibre.android.style.layers.Property.ICON_ROTATION_ALIGNMENT_VIEWPORT)));
    }
    private String pointJSON(RouteGeometry.Point p){
        return p==null?"{\"type\":\"FeatureCollection\",\"features\":[]}":String.format(Locale.US,
            "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[%.7f,%.7f]},\"properties\":{}}",p.lon,p.lat);
    }
    private void source(String name,String json){if(style!=null){GeoJsonSource s=style.getSourceAs(name);if(s==null)s=style.getSourceAs("mapar-"+name);if(s!=null)s.setGeoJson(json);}}
    private static final String EMPTY_FEATURES="{\"type\":\"FeatureCollection\",\"features\":[]}";
    private String lineJSON(List<RouteGeometry.Point> points){
        StringBuilder line=new StringBuilder("{\"type\":\"Feature\",\"geometry\":{\"type\":\"LineString\",\"coordinates\":[");
        for(RouteGeometry.Point p:points){if(line.charAt(line.length()-1)!='[')line.append(',');line.append('[').append(p.lon).append(',').append(p.lat).append(']');}
        return line.append("]},\"properties\":{}}").toString();
    }
    private void draw(){
        lastDrawnFix=mapUsable()?new Location(fix):null;if(lastDrawnFix!=null)facing.place(lastDrawnFix);
        source("gps",pointJSON(lastDrawnFix==null?null:new RouteGeometry.Point(fix.getLatitude(),fix.getLongitude())));
        source("accuracy",accuracyJSON(lastDrawnFix));
        source("destination",pointJSON(panel==Panel.PICK?picker.point():destination==null?null:destination.point));
        if(panel==Panel.PICK){source("route",EMPTY_FEATURES);lastRouteDrawn=null;lastRouteStyle=null;return;}
        if(journeyOverview!=null&&!navigating){source("route",journeyOverview);lastRouteDrawn=null;return;}
        long bucket=navigating?(long)(progress/250):-1;
        if(route==lastRouteDrawn&&style==lastRouteStyle&&bucket==lastRouteWindow)return;
        lastRouteDrawn=route;lastRouteStyle=style;lastRouteWindow=bucket;
        if(route==null){source("route",EMPTY_FEATURES);return;}
        List<RouteGeometry.Point> geometry=route.points;
        if(navigating&&route.lengths[route.lengths.length-1]>8000){
            int[] w=JourneyMath.window(route.lengths,progress,500,6500);geometry=geometry.subList(w[0],w[1]+1);
        }
        source("route",lineJSON(JourneyMath.overview(geometry,6000)));
    }
    private boolean hasLocation(){return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    private String accuracyJSON(Location l){
        if(l==null)return EMPTY_FEATURES;
        StringBuilder json=new StringBuilder("{\"type\":\"Feature\",\"geometry\":{\"type\":\"Polygon\",\"coordinates\":[[");
        double lat=Math.toRadians(l.getLatitude()),lon=Math.toRadians(l.getLongitude()),d=l.getAccuracy()/6371000.0;
        for(int i=0;i<=48;i++){
            double a=2*Math.PI*(i%48)/48, y=Math.asin(Math.sin(lat)*Math.cos(d)+Math.cos(lat)*Math.sin(d)*Math.cos(a));
            double x=lon+Math.atan2(Math.sin(a)*Math.sin(d)*Math.cos(lat),Math.cos(d)-Math.sin(lat)*Math.sin(y));
            if(i>0)json.append(',');json.append('[').append(Math.toDegrees(x)).append(',').append(Math.toDegrees(y)).append(']');
        }
        return json.append("]]},\"properties\":{}}").toString();
    }
    private void startGPS(){
        if(hasLocation()&&foreground)liveLocation.start();
        updateGPS();
    }
    private boolean mapUsable(){return hasLocation()&&liveLocation!=null&&liveLocation.enabled()&&DeviceCapabilities.actualFix(fix,5000,120_000_000_000L);}
    private boolean usable(){return mapUsable()&&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED&&DeviceCapabilities.actualFix(fix,80,30_000_000_000L);}
    @Override public void onLocationChanged(Location location){
        if(!foreground||!hasLocation()||!liveLocation.enabled()||!DeviceCapabilities.actualFix(location,5000,120_000_000_000L))return;
        if(mapUsable()&&!LocationPolicy.prefer(fix.getAccuracy(),location.getElapsedRealtimeNanos()-fix.getElapsedRealtimeNanos(),location.getAccuracy()))return;
        fix=new Location(location);
        boolean moved=lastDrawnFix==null||lastDrawnFix.distanceTo(fix)>=1.5f;
        boolean accuracyChanged=lastDrawnFix==null||Math.abs(lastDrawnFix.getAccuracy()-fix.getAccuracy())>=1;
        if(arView==null&&(moved||accuracyChanged))draw();
        if(navigating&&recording&&usable())recordPoint(location);
        updateGPS();
        if(panel!=Panel.PICK&&!centered&&mapUsable()&&map!=null&&style!=null)recenter(false);
        if(navigating&&usable()){
            if(arView==null&&moved&&following&&map!=null)camera(CameraUpdateFactory.newCameraPosition(facing(fix.getLatitude(),fix.getLongitude(),map.getCameraPosition().zoom,map.getCameraPosition().tilt)),350);
            updateProgress();
        }else updateAR();
    }
    @Override public void onProviderEnabled(String provider){updateGPS();}
    @Override public void onProviderDisabled(String provider){
        if(!liveLocation.enabled()||(fix!=null&&provider.equals(fix.getProvider()))){fix=null;if(arView==null)draw();updateAR();}
        updateGPS();
    }
    @Override public void onStatusChanged(String p,int status,Bundle b){}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] grants){
        super.onRequestPermissionsResult(r,p,grants);if(mapView==null)return;GodotLink.onPermissions(this,r,p,grants);
        if(r==4&&foreground)startGPS();
        if(r==9&&grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED&&foreground)startBackgroundNavigation();
        if(r==10){
            discoveryPermissionPending=grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED;
            if(discoveryPermissionPending&&foreground)openDiscovery();
        }
        if(r==8){
            cameraPermissionPending=false;
            if(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED){
                openCameraAfterPermission=true;if(foreground)openAR();
            }else toast("Izin kamera diperlukan untuk AR. Navigasi peta tetap tersedia.");
        }
    }
    private void requestDiscovery(){
        if(navigating||arView!=null)return;
        if(!usable()||!DeviceCapabilities.realFix(fix,15,15_000_000_000L)){toast("Eksplorasi memerlukan GPS akurat. AR Sandbox tersedia di Pengaturan.");return;}
        if(!DeviceCapabilities.camera(this)||!DeviceCapabilities.orientation(this)){toast("Kamera belakang atau kompas tidak tersedia. Gunakan peta.");return;}
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.CAMERA},10);return;
        }
        openDiscovery();
    }
    private void openDiscovery(){
        discoveryPermissionPending=false;
        if(!foreground||navigating||arView!=null||checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)return;
        if(!usable()||!DeviceCapabilities.realFix(fix,15,15_000_000_000L)||!DeviceCapabilities.orientation(this)){toast("GPS/kompas belum tersedia. Gunakan peta.");return;}
        hideKeyboard();discoveryOpen=true;
        arView=new ArNavigationView(this,this::closeAR,null,false,false,false,true);
        arView.enableDiscovery();arView.setMiniRoute(prefs.getBoolean("arMiniRoute",true));arView.setExploreTarget(poi->{closeAR();choose(new Network.Place(poi.name,poi.point.lat,poi.point.lon));});
        startSpatialRefresh();
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);arView.setClickable(true);
        arView.setInsets(insetLeft,insetTop,insetRight,insetBottom);systemBars(true);
        screen.addView(arView,new FrameLayout.LayoutParams(-1,-1));updateAR();arView.start();watchFacing();
    }
    private void startSpatialRefresh(){
        beforeAR=map==null?null:map.getCameraPosition();spatialRequestOrigin=null;spatialSnapshotOrigin=null;
        maybeRefreshSpatial();
    }
    private void maybeRefreshSpatial(){
        if(arView==null||map==null||style==null)return;
        if((!prefs.getBoolean("arSpatialPois",true)&&!prefs.getBoolean("arMiniRoute",true))||!DeviceCapabilities.realFix(fix,15,15_000_000_000L)){
            spatialToken++;spatialRequestOrigin=null;spatialSnapshotOrigin=null;arView.setSpatialContext(Collections.emptyList(),null,false);arView.setMiniRoads(Collections.emptyList());return;
        }
        RouteGeometry.Point now=new RouteGeometry.Point(fix.getLatitude(),fix.getLongitude());
        if(spatialSnapshotOrigin!=null&&RouteGeometry.distance(spatialSnapshotOrigin,now)>120){
            spatialSnapshotOrigin=null;arView.setSpatialContext(Collections.emptyList(),null,true);arView.setMiniRoads(Collections.emptyList());
        }
        long time=SystemClock.elapsedRealtime();
        if(!SpatialHud.refreshDue(spatialRequestOrigin,now,time-spatialRequestedAt))return;
        spatialRequestOrigin=now;spatialRequestedAt=time;int token=++spatialToken;
        ArNavigationView target=arView;
        target.setSpatialRefreshing(true);
        map.moveCamera(CameraUpdateFactory.newCameraPosition(new CameraPosition.Builder(map.getCameraPosition()).target(new LatLng(now.lat,now.lon)).zoom(16.5).tilt(0).bearing(0).build()));
        clock.postDelayed(()->readSpatial(token,target,now),1200);
        clock.postDelayed(()->readSpatial(token,target,now),3500);
    }
    private void readSpatial(int token,ArNavigationView target,RouteGeometry.Point origin){
        if(token!=spatialToken||arView!=target||!DeviceCapabilities.realFix(fix,15,15_000_000_000L))return;
        RouteGeometry.Point current=new RouteGeometry.Point(fix.getLatitude(),fix.getLongitude());
        if(RouteGeometry.distance(current,origin)>45)return;
        List<SpatialHud.Poi> available=SpatialPoiReader.read(map,style,mapView.getWidth(),mapView.getHeight());
        List<SpatialHud.Poi> pois=SpatialHud.select(available,current,discoveryOpen||destination==null?null:destination.point,fix.getAccuracy());
        SpatialHud.Area area=SpatialHud.nearestArea(SpatialPoiReader.areas(map,style,mapView.getWidth(),mapView.getHeight()),current);
        spatialSnapshotOrigin=current;
        target.setSpatialContext(prefs.getBoolean("arSpatialPois",true)?pois:Collections.emptyList(),prefs.getBoolean("arSpatialPois",true)?area:null,false);
        if(prefs.getBoolean("arMiniRoute",true))target.setMiniRoads(SpatialPoiReader.roads(map,style,mapView.getWidth(),mapView.getHeight(),current));
    }
    private void requestAR(){
        if(!walking||!navigating||route==null)return;
        if(!getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)){
            toast("Perangkat tidak memiliki kamera. Gunakan peta.");return;
        }
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            cameraPermissionPending=true;
            requestPermissions(new String[]{Manifest.permission.CAMERA},8);return;
        }
        openAR();
    }
    private void openAR(){
        openCameraAfterPermission=false;
        if(!foreground||!navigating||!walking||route==null||arView!=null)return;
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)return;
        hideKeyboard();
        com.google.ar.core.Session worldSession=null;
        try {
            com.google.ar.core.ArCoreApk apk=com.google.ar.core.ArCoreApk.getInstance();
            if(apk.checkAvailability(this).isSupported()||arInstallPending){
                if(apk.requestInstall(this,!arInstallRequested)==com.google.ar.core.ArCoreApk.InstallStatus.INSTALL_REQUESTED){
                    arInstallRequested=true;arInstallPending=true;openCameraAfterPermission=true;return;
                }
                worldSession=new com.google.ar.core.Session(this);
                com.google.ar.core.Config config=worldSession.getConfig();
                config.setPlaneFindingMode(com.google.ar.core.Config.PlaneFindingMode.HORIZONTAL);
                config.setUpdateMode(com.google.ar.core.Config.UpdateMode.LATEST_CAMERA_IMAGE);
                if(prefs.getBoolean("depth",true)&&worldSession.isDepthModeSupported(com.google.ar.core.Config.DepthMode.AUTOMATIC))
                    config.setDepthMode(com.google.ar.core.Config.DepthMode.AUTOMATIC);
                if(BuildConfig.GEOSPATIAL_CONFIGURED&&prefs.getBoolean("geospatial",false)
                    &&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED
                    &&worldSession.isGeospatialModeSupported(com.google.ar.core.Config.GeospatialMode.ENABLED))
                    config.setGeospatialMode(com.google.ar.core.Config.GeospatialMode.ENABLED);
                try{worldSession.configure(config);}catch(com.google.ar.core.exceptions.UnsupportedConfigurationException ex){
                    // Keep core motion tracking if optional capabilities cannot coexist on this device.
                    config.setGeospatialMode(com.google.ar.core.Config.GeospatialMode.DISABLED);
                    config.setDepthMode(com.google.ar.core.Config.DepthMode.DISABLED);
                    worldSession.configure(config);
                }
            }
        } catch(Exception | LinkageError ex){
            if(worldSession!=null){worldSession.close();worldSession=null;}
        }
        arInstallPending=false;
        if(worldSession==null)toast("Mode AR sensor · tanpa pelacakan permukaan");
        arArrival.reset();arArrived=false;
        arView=new ArNavigationView(this,this::closeAR,worldSession,prefs.getBoolean("arAudio",false),prefs.getBoolean("arHaptic",true),prefs.getBoolean("arLandmark",true),prefs.getBoolean("arAzimuth",true));
        arView.setMiniRoute(prefs.getBoolean("arMiniRoute",true));arView.setFinish(this::completeSegment);arView.setEnd(()->{if(navigating)toggleNavigation();});
        startSpatialRefresh();
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        arView.setClickable(true);
        arView.setInsets(insetLeft,insetTop,insetRight,insetBottom);systemBars(true);
        screen.addView(arView,new FrameLayout.LayoutParams(-1,-1));
        updateAR();arView.start();watchFacing();
    }
    private void updateAR(){
        if(arView==null)return;
        maybeRefreshSpatial();
        if(discoveryOpen){arView.updateDiscovery(usable()&&DeviceCapabilities.realFix(fix,15,15_000_000_000L)?fix:null);return;}
        if(arArrived){
            long now=SystemClock.elapsedRealtime();trip.arrive(now);long elapsed=trip.elapsed(now);
            arView.setArrival(distance(Math.max(0,progress-navStartedAt)),elapsed>0?JourneyMath.duration(elapsed/1000.0):"");
        }
        arView.update(route,fix,progress,arOffRoute,guidance,remainingLabel,guidanceWarning||!usable(),destination,arArrived);
    }
    private void closeAR(){
        if(arView==null)return;
        arView.stop();screen.removeView(arView);arView=null;systemBars(dark);discoveryOpen=false;spatialSnapshotOrigin=null;spatialRequestOrigin=null;spatialToken++;
        if(map!=null&&beforeAR!=null)map.moveCamera(CameraUpdateFactory.newCameraPosition(beforeAR));beforeAR=null;
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        root.setVisibility(View.VISIBLE);draw();watchFacing();
        if(following&&usable()&&map!=null)recenter(false);
    }
    private void updateGPS(){
        if(gps==null)return;
        if(!hasLocation()){gps.setText("Lokasi: izin belum diberikan");gps.setTextColor(AMBER);}
        else if(mapUsable()){gps.setText(DeviceCapabilities.sourceName(fix)+" · ±"+Math.round(fix.getAccuracy())+" m"+(usable()?"":" · perkiraan"));gps.setTextColor(usable()?GREEN:AMBER);}
        else{gps.setText(liveLocation.enabled()?"Menentukan lokasi Android…":"Aktifkan lokasi perangkat");gps.setTextColor(AMBER);}
        updateActions();
    }
    private final Runnable tick=new Runnable(){public void run(){
        if(destroyed)return;if(lastDrawnFix!=null&&!mapUsable()&&arView==null)draw();updateGPS();maybeRefreshSpatial();
        if(navigating&&checkpointEnabled&&"stopped".equals(NavCheckpoint.prefs(MainActivity.this).getString("state",""))){stopNav();render(false);return;}
        if(navigating&&!usable()){arArrival.reset();arArrived=false;showGuidance("Lokasi lemah — menunggu posisi terbaru",true,remainingLabel);}
        clock.postDelayed(this,3000);
    }};
    private void camera(org.maplibre.android.camera.CameraUpdate update,int millis){
        if(map==null)return;
        if(motionEnabled())map.animateCamera(update,millis);else map.moveCamera(update);
    }
    private void recenter(boolean requested){
        if(!hasLocation()){if(requested)requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},4);return;}
        if(!mapUsable()){if(requested){toast("Menunggu lokasi Android · aktifkan Wi-Fi dan lokasi");startGPS();}return;}
        if(map!=null){centered=true;following=navigating;camera(CameraUpdateFactory.newCameraPosition(facing(fix.getLatitude(),fix.getLongitude(),LocationPolicy.zoom(fix.getAccuracy()),MapPresentation.pitch(mapMode,map.getCameraPosition().tilt))),250);}
    }
    private void toast(String s){if(lastToast!=null)lastToast.cancel();lastToast=Toast.makeText(this,s,s.length()>24?Toast.LENGTH_LONG:Toast.LENGTH_SHORT);lastToast.show();}
    private void search(){
        if(navigating||request!=Request.NONE)return;
        String q=search.getText().toString().trim();if(q.length()<3){toast("Masukkan minimal 3 karakter");return;}
        hideKeyboard();panel=Panel.MAIN;collapsed=false;results=new ArrayList<>();message="";messageError=false;
        int token=++generation;request=Request.SEARCH;render(true);
        String endpoint=prefs.getString("search",Network.DEFAULT_SEARCH);
        worker.submit(()->{
            try{
                List<Network.Place> places=Network.search(endpoint,q);
                runOnUiThread(()->{if(!valid(token))return;request=Request.NONE;results=places;
                    panel=Panel.RESULTS;collapsed=false;render(true);
                });
            }catch(Exception e){fail(token,"Pencarian gagal. Periksa internet atau layanan pencarian.");}
        });
    }
    private boolean valid(int token){return !destroyed&&foreground&&token==generation;}
    private void fail(int token,String s){runOnUiThread(()->{if(!valid(token))return;request=Request.NONE;panel=Panel.MAIN;message=s;messageError=true;collapsed=false;render(true);});}
    private void cancelRequest(){
        generation++;request=Request.NONE;message="";messageError=false;panel=Panel.MAIN;collapsed=false;render(true);
    }
    private void choose(Network.Place place){choose(place,false);}
    private void choose(Network.Place place,boolean keepZoom){
        if(navigating)return;
        generation++;request=Request.NONE;journeyLeg=-1;journeyEpoch=-1;journeyOverview=null;resumePending=false;arrivalDistance=null;route=null;alternatives=new ArrayList<>();routeIndex=0;progress=0;following=false;tall=false;destination=place;
        hideKeyboard();search.setText(place.name);panel=Panel.MAIN;collapsed=false;message="";messageError=false;
        draw();render(true);if(map!=null)root.post(()->{if(!destroyed&&map!=null&&destination==place)camera(CameraUpdateFactory.newCameraPosition(facing(place.point.lat,place.point.lon,keepZoom?Math.max(15,map.getCameraPosition().zoom):15,map.getCameraPosition().tilt)),250);});
    }
    private void clearDestination(){
        generation++;request=Request.NONE;stopNav();journeyLeg=-1;journeyEpoch=-1;journeyOverview=null;resumePending=false;arrivalDistance=null;destination=null;route=null;alternatives=new ArrayList<>();routeIndex=0;results=new ArrayList<>();progress=0;
        search.setText("");panel=Panel.MAIN;collapsed=false;message="";messageError=false;draw();render(true);
    }
    private void selectMode(boolean value){
        if(walking==value||request!=Request.NONE||navigating)return;
        if(journeyLeg>=0){toast("Ubah moda dari pengelola perjalanan.");return;}
        if(route!=null&&route.imported){toast("Jalur impor hanya untuk jalan kaki.");return;}
        boolean recalc=route!=null;walking=value;prefs.edit().putBoolean("walking",value).apply();
        generation++;route=null;alternatives=new ArrayList<>();routeIndex=0;progress=0;message="";messageError=false;draw();
        if(recalc&&usable())calculate(false);else render(true);
    }
    private boolean internetAvailable(){
        ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        NetworkCapabilities caps=cm==null?null:cm.getNetworkCapabilities(cm.getActiveNetwork());
        return caps!=null&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }
    private String routingError(){
        return internetAvailable()?"Rute belum tersedia dari server. Coba lagi atau pilih titik singgah.":"Tidak ada internet. Sambungkan untuk menghitung rute.";
    }
    private List<Network.Route> requestRoutes(String endpoint,RouteGeometry.Point from,RouteGeometry.Point to,boolean mode,boolean alternatives)throws Exception{
        boolean toll=prefs.getBoolean("avoidTolls",false),ferry=prefs.getBoolean("avoidFerries",false);
        if(!internetAvailable())throw new IOException("Internet unavailable");
        return Network.alternatives(endpoint,from,to,mode,alternatives,toll,ferry);
    }
    private void calculate(boolean resume){
        if(request!=Request.NONE||destination==null)return;
        if(!usable()){toast("Lokasi belum cukup akurat untuk rute");return;}
        generation++;stopNav();journeyOverview=null;resumePending=false;arrivalDistance=null;route=null;alternatives=new ArrayList<>();routeIndex=0;progress=0;message="";messageError=false;panel=Panel.MAIN;collapsed=false;draw();
        final int token=++generation;request=Request.ROUTE;render(true);
        final Network.Place dest=destination;final boolean mode=walking;final int leg=journeyLeg;final long je=journeyEpoch;
        final RouteGeometry.Point origin=new RouteGeometry.Point(fix.getLatitude(),fix.getLongitude());
        final String endpoint=prefs.getString("route",Network.DEFAULT_ROUTE);
        worker.submit(()->{
            try{
                List<Network.Route> result=requestRoutes(endpoint,origin,dest.point,mode,true);
                if(leg>=0)journey.save(leg,result.get(0),dest,mode,je);
                runOnUiThread(()->{if(!valid(token))return;
                    request=Request.NONE;alternatives=result;routeIndex=0;route=result.get(0);cacheRoute();draw();render(true);fitRoute();if(resume&&usable())toggleNavigation();
                });
            }catch(Exception e){fail(token,routingError());}
        });
    }
    private String eta(Network.Route r){return JourneyMath.duration(r.seconds);}
    private String km(Network.Route r){return String.format(new Locale("id","ID"),"%.1f km",r.km);}
    private void fitRoute(){
        if(map==null||route==null||panel==Panel.PICK)return;
        final Network.Route expected=route;
        mapView.postDelayed(()->{
            if(destroyed||route!=expected||navigating||map==null||panel==Panel.PICK)return;
            LatLngBounds.Builder bounds=new LatLngBounds.Builder();for(RouteGeometry.Point p:expected.points)bounds.include(new LatLng(p.lat,p.lon));
            boolean side=sidePanel();int edge=dp(28),height=mapView.getHeight();
            int left=side?Math.min(mapView.getWidth()/2,topOverlay.getRight()+edge):edge;
            int top=side?edge+insetTop:Math.min(height/3,topOverlay.getBottom()+dp(48)),bottom=side?edge+insetBottom:Math.min(height/2,height-sheet.getTop()+edge);
            try{camera(CameraUpdateFactory.newLatLngBounds(bounds.build(),left,top,edge+(side?dp(60):0),bottom),300);
                if(MapPresentation.buildings(mapMode))mapView.postDelayed(()->{if(!destroyed&&route==expected&&MapPresentation.buildings(mapMode))applyMapMode(true);},360);}
            catch(RuntimeException ignored){}
        },100);
    }
    private void selectAlternative(int index){
        if(navigating||index<0||index>=alternatives.size())return;
        if(journeyLeg>=0){toast("Segmen perjalanan menggunakan rute yang disiapkan.");return;}
        routeIndex=index;route=alternatives.get(index);cacheRoute();draw();render(true);fitRoute();
    }
    private void reroute(boolean manual){
        if(!navigating||rerouting||!usable()||destination==null||route==null)return;
        if(route.imported){if(manual)toast("Jalur impor tidak dihitung ulang; gunakan peta untuk kembali ke jalur.");return;}
        rerouting=true;lastReroute=SystemClock.elapsedRealtime();updateActions();
        showGuidance("Menghitung ulang rute…",true,remainingLabel);
        int token=++generation;final Network.Place dest=destination;final boolean mode=walking;final int leg=journeyLeg;final long je=journeyEpoch;
        final RouteGeometry.Point origin=new RouteGeometry.Point(fix.getLatitude(),fix.getLongitude());
        final String endpoint=prefs.getString("route",Network.DEFAULT_ROUTE);
        worker.submit(()->{
            try{
                Network.Route result=requestRoutes(endpoint,origin,dest.point,mode,false).get(0);
                if(leg>=0)journey.save(leg,result,dest,mode,je);
                runOnUiThread(()->{if(!valid(token)||!navigating)return;rerouting=false;
                    double before=progress;route=result;alternatives=Collections.singletonList(result);routeIndex=0;progress=0;navStartedAt-=before;walked.rebase(0,SystemClock.elapsedRealtime());engine.reset();arArrival.reset();arArrived=false;spoken=-1;offCount=0;lastMatchTime=SystemClock.elapsedRealtime();
                    cacheRoute();saveCheckpoint();draw();render(false);updateProgress();
                });
            }catch(Exception e){runOnUiThread(()->{if(!valid(token)||!navigating)return;rerouting=false;updateActions();showGuidance(routingError(),true,remainingLabel);});}
        });
    }
    private void cacheRoute(){
        if(route==null||destination==null||!prefs.getBoolean("saveLocalRoute",true))return;
        try{String value=RouteFiles.saved(route,destination,walking).toString();if(value.length()<=4_500_000)prefs.edit().putString("lastRoute",value).apply();}catch(Exception ignored){}
    }
    private void recordPoint(Location loc){
        if(loc==null||!loc.hasAccuracy())return;
        RouteGeometry.Point p=new RouteGeometry.Point(loc.getLatitude(),loc.getLongitude());
        double movement=track.isEmpty()?Double.POSITIVE_INFINITY:RouteGeometry.distance(track.get(track.size()-1),p);
        if(NavigationPolicy.record(loc.getAccuracy(),(SystemClock.elapsedRealtimeNanos()-loc.getElapsedRealtimeNanos())/1_000_000,movement,track.size()))track.add(p);
    }
    private void saveTrip(){
        if(track.size()<2)return;
        try{prefs.edit().putString("lastTrip",RouteFiles.feature(track,"Perjalanan Map.AR").toString()).apply();}catch(Exception ignored){}
    }
    private void pickFile(int code){
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),code);
    }
    private void addJourneyStop(){
        if(destination==null||journeyBusy||navigating)return;
        try{if(journey.stops.isEmpty())journey.mode(walking);journey.append(destination);open(Panel.JOURNEY);}
        catch(Exception e){toast("Tidak dapat menambah titik. Maksimal 100 titik, hindari duplikat.");}
    }
    private void journeyPanel(){
        heading.setText("Perjalanan jauh");
        int total=journey.stops.size(),ready=journey.prepared();
        append(sheetBody,text(total==0?"Tambahkan tujuan atau titik singgah.":ready+" dari "+total+" segmen siap · "+journey.active+" selesai",16,INK,true),0);
        if(total>0){
            append(sheetBody,text(String.format(new Locale("id","ID"),"%.1f km",journey.totalKm())+(ready==total?" · "+JourneyMath.duration(journey.totalSeconds()):" tersedia · total belum lengkap"),13,MUTED,false),4);
            if(ready==total){ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(1000);bar.setProgress((int)(1000*journey.coveredKm()/Math.max(.001,journey.totalKm())));append(sheetBody,bar,8);}
        }
        LinearLayout modes=row();
        Button car=choice("Mobil",!journey.walking,()->journeyMode(false)),foot=choice("Jalan kaki",journey.walking,()->journeyMode(true));
        car.setEnabled(!journeyBusy);foot.setEnabled(!journeyBusy);weighted(modes,car,1,true);weighted(modes,foot,1,false);append(sheetBody,modes,8);
        for(int i=0;i<total;i++)append(sheetBody,stop(i,total),i==0?6:0);
        if(total>journey.active){
            Button next=button(journey.ready(journey.active)?"Buka segmen aktif":"Hitung segmen aktif",true,this::openJourneyLeg);next.setEnabled(!journeyBusy);append(footer,next,8);
        }
        Button prepare=button(journeyBusy?"Menyiapkan segmen…":"Siapkan segmen berikut",false,this::prepareJourney);prepare.setEnabled(!journeyBusy&&total>ready);append(sheetBody,prepare,8);
        Button overview=button("Peta perjalanan",false,this::showJourneyOverview);overview.setEnabled(!journeyBusy&&ready>0);append(sheetBody,overview,8);
        Button add=button("Tambah titik singgah",false,()->{open(Panel.MAIN);search.requestFocus();search.selectAll();((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(search,InputMethodManager.SHOW_IMPLICIT);});add.setEnabled(!journeyBusy);append(sheetBody,add,8);
        Button imp=button("Impor rencana",false,()->pickFile(IMPORT_JOURNEY));imp.setEnabled(!journeyBusy);append(sheetBody,imp,8);
        Button exp=button("Ekspor rencana",false,()->{try{exportFile("MapAR-journey.json",journey.plan());}catch(Exception e){toast("Ekspor gagal");}});exp.setEnabled(total>0&&!journeyBusy);append(sheetBody,exp,8);
        Button remove=button("Hapus titik terakhir",false,()->{try{journey.removeLast();journeyOverview=null;journeyLeg=-1;draw();render(false);}catch(Exception e){toast("Gagal menghapus");}});remove.setEnabled(total>0&&!journeyBusy);append(sheetBody,remove,8);
        Button clear=button("Hapus perjalanan",false,()->new AlertDialog.Builder(this).setMessage("Hapus semua titik singgah dan segmen tersimpan?").setPositiveButton("Hapus",(d,i)->{try{journey.clear();journeyLeg=-1;journeyOverview=null;draw();render(false);}catch(Exception e){toast("Gagal menghapus");}}).setNegativeButton("Batal",null).show());clear.setEnabled(total>0&&!journeyBusy);append(sheetBody,clear,8);
        append(sheetBody,text("Hitung tiap segmen melalui internet. Segmen tersimpan tidak diperbarui tanpa internet. Waktu total adalah waktu tempuh estimasi, tidak termasuk berhenti.",12,MUTED,false),12);
    }
    /** One stop of the long trip: a numbered dot, joined to the next one. */
    private View stop(int i,int total){
        boolean done=i<journey.active,now=i==journey.active;LinearLayout item=row();item.setGravity(Gravity.TOP);
        LinearLayout rail=column();rail.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView dot=text(done?"✓":""+(i+1),13,done?CyberHud.ON_MINT:now?TEAL:MUTED,true);dot.setGravity(Gravity.CENTER);dot.setIncludeFontPadding(false);dot.setBackground(done?shape(CyberHud.MINT,14):now?outline(PALE,14,TEAL):shape(PALE,14));
        rail.addView(dot,new LinearLayout.LayoutParams(dp(28),dp(28)));
        if(i<total-1){View line=new View(this);line.setBackgroundColor(done?CyberHud.MINT:LINE);rail.addView(line,new LinearLayout.LayoutParams(dp(2),0,1));}
        item.addView(rail,new LinearLayout.LayoutParams(dp(28),-1));
        LinearLayout words=column();words.setPadding(0,dp(2),0,dp(14));words.addView(text(journey.stops.get(i).name,14,INK,true));
        append(words,text((done?"Selesai":now?"Aktif":"Berikutnya")+(journey.ready(i)?String.format(new Locale("id","ID")," · %.1f km · tersimpan",journey.km[i]):" · belum dihitung"),12,MUTED,false),2);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMarginStart(dp(12));item.addView(words,lp);return item;
    }
    private void journeyMode(boolean walking){
        if(journeyBusy||journey.walking==walking)return;
        new AlertDialog.Builder(this).setMessage("Ubah moda? Semua segmen rute akan dihitung ulang.")
            .setPositiveButton("Ubah",(d,i)->{try{journey.mode(walking);journeyLeg=-1;journeyOverview=null;draw();render(false);}catch(Exception e){toast("Tidak dapat mengubah moda");}})
            .setNegativeButton("Batal",null).show();
    }
    private void openJourneyLeg(){
        if(journeyBusy||journey.active>=journey.stops.size())return;
        int i=journey.active;
        if(journey.ready(i)){
            journeyBusy=true;render(false);worker.submit(()->{try{RouteFiles.Loaded l=journey.load(i);
                runOnUiThread(()->{journeyBusy=false;if(destroyed)return;if(panel!=Panel.JOURNEY)return;applyLoaded(l);journeyLeg=i;journeyEpoch=journey.epoch;render(false);});
            }catch(Exception e){runOnUiThread(()->{journeyBusy=false;if(!destroyed){toast("Segmen tidak valid. Hitung ulang.");render(false);}});}});return;
        }
        if(!usable()){toast("Tunggu lokasi yang akurat");return;}
        try{if(i==0)journey.startAt(new Network.Place("Lokasi awal",fix.getLatitude(),fix.getLongitude()));}
        catch(Exception e){toast("Gagal menyimpan titik awal");return;}
        choose(journey.stops.get(i));walking=journey.walking;journeyLeg=i;journeyEpoch=journey.epoch;calculate(false);
    }
    private void prepareJourney(){
        if(journeyBusy)return;int i=journey.active;while(i<journey.stops.size()&&journey.ready(i))i++;
        if(i>=journey.stops.size())return;
        if(i==0&&journey.origin==null){
            if(!usable()){toast("Tunggu lokasi yang akurat");return;}
            try{journey.startAt(new Network.Place("Lokasi awal",fix.getLatitude(),fix.getLongitude()));}catch(Exception e){toast("Gagal menyimpan titik awal");return;}
        }
        final int index=i;final long epoch=journey.epoch;final boolean mode=journey.walking;
        final Network.Place from=i==0?journey.origin:journey.stops.get(i-1),to=journey.stops.get(i);
        if(from==null)return;
        final String endpoint=prefs.getString("route",Network.DEFAULT_ROUTE);journeyBusy=true;render(false);
        worker.submit(()->{String err=null;try{Network.Route r=requestRoutes(endpoint,from.point,to.point,mode,false).get(0);journey.save(index,r,to,mode,epoch);}catch(Exception e){err=routingError();}
            final String problem=err;runOnUiThread(()->{journeyBusy=false;if(destroyed)return;toast(problem==null?"Segmen "+(index+1)+" siap":problem);if(panel==Panel.JOURNEY)render(false);});});
    }
    private void showJourneyOverview(){
        if(journeyBusy||map==null)return;journeyBusy=true;
        int count=journey.stops.size();long epoch=journey.epoch;
        worker.submit(()->{StringBuilder features=new StringBuilder("{\"type\":\"FeatureCollection\",\"features\":[");List<RouteGeometry.Point> pts=new ArrayList<>();
            for(int i=0;i<count;i++)try{RouteFiles.Loaded l=journey.load(i);List<RouteGeometry.Point> sample=JourneyMath.overview(l.route.points,400);if(!pts.isEmpty())features.append(',');features.append(lineJSON(sample));pts.addAll(sample);}catch(Exception ignored){}
            String json=features.append("]}").toString();
            runOnUiThread(()->{journeyBusy=false;if(destroyed||panel!=Panel.JOURNEY||epoch!=journey.epoch||pts.size()<2)return;
                journeyOverview=json;draw();LatLngBounds.Builder b=new LatLngBounds.Builder();for(RouteGeometry.Point p:pts)b.include(new LatLng(p.lat,p.lon));
                try{camera(CameraUpdateFactory.newLatLngBounds(b.build(),dp(32)),350);}catch(Exception ignored){}toast("Ikhtisar segmen siap · jalur disederhanakan");});});
    }
    private void routesPanel(){
        heading.setText("Rute & perjalanan");
        append(sheetBody,text("Rute baru dan hitung ulang memerlukan internet. Rute tersimpan tidak diperbarui otomatis tanpa internet. Impor GeoJSON adalah jalur yang belum diverifikasi.",13,MUTED,false),0);
        
        if(NavCheckpoint.resumable(this))append(sheetBody,button("Lanjutkan navigasi tersimpan",false,this::resumeSavedNavigation),8);
        option("Simpan rute terakhir di perangkat","saveLocalRoute",true);
        boolean saved=prefs.contains("lastRoute");
        Button load=button("Buka rute tersimpan",true,()->{try{applyLoaded(RouteFiles.parse(prefs.getString("lastRoute",""),true));}catch(Exception e){toast("Rute tersimpan tidak valid.");}});load.setEnabled(saved);append(sheetBody,load,8);
        append(sheetBody,button("Kelola perjalanan jauh",true,()->open(Panel.JOURNEY)),8);
        append(sheetBody,button("Impor GeoJSON",false,()->{
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,IMPORT_ROUTE);
        }),8);
        Button export=button("Ekspor rute GeoJSON",false,()->{
            try{String value=route!=null?RouteFiles.saved(route,destination,walking).toString():prefs.getString("lastRoute","");exportFile("MapAR-route.geojson",value);}catch(Exception e){toast("Rute tidak dapat diekspor.");}
        });export.setEnabled(saved||route!=null);append(sheetBody,export,8);
        Button trip=button("Ekspor rekaman terakhir",false,()->exportFile("MapAR-trip.geojson",prefs.getString("lastTrip","")));trip.setEnabled(prefs.contains("lastTrip"));append(sheetBody,trip,8);
        append(sheetBody,button("Hapus rute & rekaman lokal",false,()->new AlertDialog.Builder(this).setMessage("Hapus rute dan rekaman yang tersimpan?").setPositiveButton("Hapus",(d,i)->{prefs.edit().remove("lastRoute").remove("lastTrip").apply();NavCheckpoint.clear(this);render(false);}).setNegativeButton("Batal",null).show()),8);
    }
    private void applyLoaded(RouteFiles.Loaded loaded){
        generation++;stopNav();journeyLeg=-1;journeyEpoch=-1;journeyOverview=null;resumePending=false;arrivalDistance=null;destination=loaded.destination;route=loaded.route;walking=loaded.walking;alternatives=Collections.singletonList(route);routeIndex=0;progress=0;
        search.setText(destination.name);panel=Panel.MAIN;collapsed=false;message=route.offline?"Rute lama · hitung ulang online sebelum navigasi.":route.imported?"Jalur impor · pastikan kondisi jalan secara langsung.":"Rute tersimpan · kondisi jalan mungkin berubah.";messageError=false;
        cacheRoute();draw();render(true);fitRoute();
    }
    private void exportFile(String name,String value){
        if(value==null||value.isEmpty()){toast("Tidak ada data untuk diekspor.");return;}
        pendingExport=value;
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/geo+json").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,name),EXPORT_FILE);
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);if(mapView==null)return;GodotLink.onResult(this,code,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null){if(code==EXPORT_FILE)pendingExport=null;return;}
        if(code==IMPORT_ROUTE){
            Uri uri=data.getData();
            worker.submit(()->{try{
                RouteFiles.Loaded loaded=RouteFiles.parse(RouteFiles.read(getContentResolver().openInputStream(uri)),false);
                runOnUiThread(()->{if(!destroyed)applyLoaded(loaded);});
            }catch(Exception e){runOnUiThread(()->{if(!destroyed)toast("Impor gagal. Gunakan satu LineString WGS84 (maks. 5 MB).");});}});
        }else if(code==IMPORT_JOURNEY){
            Uri uri=data.getData();
            worker.submit(()->{try{
                String value=RoadPack.read(getContentResolver().openInputStream(uri),256*1024);
                journey.importPlan(value);
                runOnUiThread(()->{if(!destroyed){toast("Rencana perjalanan dimuat");open(Panel.JOURNEY);}});
            }catch(Exception e){runOnUiThread(()->{if(!destroyed)toast("Impor tidak valid. Periksa format dan batas ukuran.");});}});
        }else if(code==EXPORT_FILE&&pendingExport!=null){
            String value=pendingExport;pendingExport=null;Uri uri=data.getData();
            worker.submit(()->{try(OutputStream out=getContentResolver().openOutputStream(uri)){
                if(out==null)throw new IOException("No destination");out.write(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                runOnUiThread(()->{if(!destroyed)toast("File diekspor.");});
            }catch(Exception e){runOnUiThread(()->{if(!destroyed)toast("Ekspor gagal.");});}});
        }
    }
    private void toggleNavigation(){
        if(navigating){generation++;stopNav();message="";messageError=false;panel=Panel.MAIN;render(true);fitRoute();return;}
        if(route!=null&&route.offline){toast("Hitung ulang online sebelum navigasi.");return;}
        if(!UiState.canStart(stage(),usable())){toast("Hitung rute dan pastikan lokasi akurat");return;}
        arrivalDistance=null;trip.start(SystemClock.elapsedRealtime());
        navigating=true;following=true;progress=resumePending?Math.min(resumeProgress,route.lengths[route.lengths.length-1]):0;resumePending=false;navStartedAt=progress;openTrip();arArrival.reset();arArrived=false;offSince=0;lastReroute=SystemClock.elapsedRealtime()-30000;rerouting=false;recording=prefs.getBoolean("recordTrip",false);track=new ArrayList<>();if(recording)recordPoint(fix);arOffRoute=Double.POSITIVE_INFINITY;guidanceWarning=true;offCount=0;spoken=-1;lastMatchTime=SystemClock.elapsedRealtime();
        guidance="Menentukan posisi pada rute…";remainingLabel=km(route)+" · "+eta(route);message="";messageError=false;collapsed=false;panel=Panel.MAIN;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);recordHistory();saveCheckpoint();startBackgroundNavigation();GodotLink.walking(true);render(true);followAfterLayout();updateProgress();
    }
    private void stopNav(){stopNav(false);}
    private void stopNav(boolean preserve){
        boolean was=navigating;if(was)closeTrip(false);
        closeAR();openCameraAfterPermission=false;if(was&&recording)saveTrip();recording=false;rerouting=false;navigating=false;following=false;backgrounded=false;GodotLink.walking(false);if(themeWaits)clock.post(this::renewWhenIdle);
        if(was){NavCheckpoint.state(this,preserve?"paused":"stopped");stopService(new Intent(this,NavigationService.class));checkpointEnabled=false;}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);if(tts!=null)tts.stop();
    }
    private void saveCheckpoint(){
        if(!navigating||route==null||destination==null)return;
        try{NavCheckpoint.save(this,route,destination,walking,progress,journeyLeg);checkpointEnabled=true;}
        catch(Exception e){checkpointEnabled=false;}
    }
    private void startBackgroundNavigation(){
        if(!navigating||!checkpointEnabled||!prefs.getBoolean("backgroundNav",false)||!foreground||!hasLocation())return;
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},9);return;
        }
        try{NavigationService.uiActive=true;Intent i=new Intent(this,NavigationService.class);
            if(Build.VERSION.SDK_INT>=26)startForegroundService(i);else startService(i);
        }catch(RuntimeException e){toast("Navigasi latar belakang tidak dapat dimulai.");}
    }
    private void resumeSavedNavigation(){
        try{RouteFiles.Loaded l=NavCheckpoint.load(this);float saved=NavCheckpoint.prefs(this).getFloat("progress",0);int index=NavCheckpoint.prefs(this).getInt("journey",-1);
            applyLoaded(l);if(l.route.offline)return;resumePending=true;resumeProgress=saved;
            if(index>=0&&index==journey.active&&index<journey.stops.size()&&l.destination.same(journey.stops.get(index))){journeyLeg=index;journeyEpoch=journey.epoch;}
            message="Posisi terakhir tersimpan · pastikan GPS dan mulai kembali";render(false);
        }catch(Exception e){toast("Sesi tersimpan tidak tersedia.");}
    }
    private void completeSegment(){
        closeTrip(true);double covered=Math.max(0,progress-navStartedAt);long elapsed=trip.elapsed(SystemClock.elapsedRealtime());
        int done=journeyLeg;stopNav();if(done>=0){try{journey.complete(done);journeyLeg=-1;journeyEpoch=-1;panel=Panel.JOURNEY;toast("Segmen selesai. Lanjutkan saat berhenti aman.");render(true);return;}catch(Exception ignored){}}
        arrivalDistance=distance(covered);arrivalTime=elapsed>=1000?JourneyMath.duration(elapsed/1000.0):"";
        panel=Panel.MAIN;collapsed=false;message="";messageError=false;render(true);GodotLink.arrived();
    }
    private void toggleVoice(){
        voice=!voice;prefs.edit().putBoolean("voice",voice).apply();
        if(!voice&&tts!=null)tts.stop();
        if(voice){spoken=-1;if(!voiceReady)toast("Layanan suara belum siap");}
        render(false);
    }
    private int routePercent(){return route==null?0:SpatialHud.percent(progress,route.lengths[route.lengths.length-1],false);}
    /** First line is the distance, second line the instruction. */
    private CharSequence guideText(String value){
        int split=value.indexOf('\n');if(split<=0)return value;
        android.text.SpannableString styled=new android.text.SpannableString(value);
        styled.setSpan(new android.text.style.AbsoluteSizeSpan(34,true),0,split,0);
        styled.setSpan(new android.text.style.ForegroundColorSpan(TEAL),0,split,0);
        if(Build.VERSION.SDK_INT>=28)styled.setSpan(new android.text.style.TypefaceSpan(Fonts.title(this)),0,split,0);
        return styled;
    }
    private void showGuidance(String instruction,boolean warning,String remaining){
        boolean changedWarning=warning!=guidanceWarning;
        guidance=instruction;remainingLabel=remaining;guidanceWarning=warning;
        if(!instruction.contentEquals(navInstruction.getText()))navInstruction.setText(guideText(instruction));
        if(changedWarning)navInstruction.setTextColor(warning?AMBER:INK);
        if(navBar!=null)navBar.setProgress(routePercent());
        if(navRemaining!=null)navRemaining.setText(remaining.isEmpty()?"Memeriksa posisi…":remaining);
        updateAR();
    }
    private void updateProgress(){
        if(route==null||!usable()||!navigating)return;
        RouteGeometry.Point pos=new RouteGeometry.Point(fix.getLatitude(),fix.getLongitude());
        long now=SystemClock.elapsedRealtime();
        double allowed=NavigationPolicy.advanceLimit(walking,(now-lastMatchTime)/1000.0,fix.getAccuracy());
        RouteGeometry.Match m=RouteGeometry.match(route.points,route.lengths,pos,progress,allowed);
        lastMatchTime=now;arOffRoute=m.offRoute;
        if(m.offRoute>NavigationPolicy.threshold(walking,fix.getAccuracy())){
            arArrival.reset();arArrived=false;
            nearGoal.reset();if(offCount++==0)offSince=now;if(offCount>=3)engine.reset();
            if(NavigationPolicy.reroute(prefs.getBoolean("autoReroute",true),route.imported,rerouting,offCount,now-offSince,now-lastReroute,fix.getAccuracy()))reroute(false);
            showGuidance(rerouting?"Menghitung ulang rute…":route.imported?"Di luar jalur impor · periksa peta":!internetAvailable()?"Di luar rute · sambungkan internet":"Di luar rute atau GPS tidak pasti",true,remainingLabel);
            return;
        }
        offCount=0;offSince=0;double matched=m.meters;
        if(walking&&prefs.getBoolean("positionEngine",true)){
            engine.fix(m.raw,fix.getAccuracy(),fix.hasSpeed()?fix.getSpeed():Double.NaN,fix.getElapsedRealtimeNanos(),route.lengths[route.lengths.length-1]);
            if(engine.ready())matched=Math.max(progress,engine.at());
        }
        progress=matched;if(walking)walked.add(progress,fix.getAccuracy(),now);
        if(checkpointEnabled&&now-lastCheckpoint>5000){lastCheckpoint=now;NavCheckpoint.progress(this,progress);}
        if(arView==null)draw();
        double total=route.lengths[route.lengths.length-1], remaining=Math.max(0,total-progress);
        double goalDistance=RouteGeometry.distance(pos,destination.point);
        double endDistance=RouteGeometry.distance(pos,route.points.get(route.points.size()-1));
        if(goalDistance>JourneyMath.TripClock.LEFT_METRES)trip.leave();
        if(arView!=null){
            arArrived=arArrival.update(fix.getElapsedRealtimeNanos(),fix.getAccuracy(),remaining,goalDistance,endDistance,m.offRoute<=12&&DeviceCapabilities.realFix(fix,10,15_000_000_000L));
            if(arArrived){showGuidance("Di sekitar tujuan",false,"Tujuan dekat · periksa lingkungan");return;}
            if(remaining<=12&&endDistance<=12&&fix.getAccuracy()<=10&&m.offRoute<=12&&goalDistance>12){
                showGuidance("Akhir jalur · periksa akses tujuan",false,"POI "+distance(goalDistance)+" · periksa akses aman");return;
            }
        }else if(remaining<25&&fix.getAccuracy()<=25&&goalDistance<Math.max(18,fix.getAccuracy()*1.5)){
            if(!nearGoal.update(fix.getElapsedRealtimeNanos(),true)){showGuidance("Di sekitar tujuan",false,"Memastikan posisi…");return;}
            if(journeyLeg>=0&&!arArrival.update(fix.getElapsedRealtimeNanos(),fix.getAccuracy(),remaining,goalDistance,endDistance,m.offRoute<=12))return;
            completeSegment();return;
        }else nearGoal.reset();
        int next=route.nextStep(progress);Network.Step step=route.steps.get(next);
        double until=Math.max(0,route.lengths[step.index]-progress);
        String duration=total>0?JourneyMath.duration(route.seconds*remaining/total):"";
        showGuidance(distance(until)+"\n"+step.instruction,false,"Sisa "+distance(remaining)+(duration.isEmpty()?"":" · ±"+duration));
        if(voice&&voiceReady&&tts!=null&&until<150&&spoken!=next){spoken=next;tts.speak(step.instruction,TextToSpeech.QUEUE_FLUSH,null,"step-"+next);}
    }
    /** Steps move the arrows between two location readings. The reading itself still decides whether they may be shown. */
    private void onSteps(int count,double stride,long at){
        if(!navigating||!walking||route==null||offCount>0||!engine.ready()||!usable())return;
        double heading=arView==null?Double.NaN:arView.headingNow();
        for(int i=0;i<count;i++)engine.step(stride,heading,route.points,route.lengths,SystemClock.elapsedRealtimeNanos());
        if(arView!=null&&!discoveryOpen)arView.advance(engine.at());
    }
    private String distance(double m){return m>=1000?String.format(new Locale("id","ID"),"%.1f km",m/1000):Math.round(m)+" m";}
    private void updateActions(){
        if(searchButton==null)return;
        steps.set(foreground&&navigating&&walking&&prefs.getBoolean("positionEngine",true));
        searchButton.setEnabled(request==Request.NONE&&!navigating);
        settingsButton.setEnabled(request==Request.NONE&&!navigating);
        clearButton.setEnabled(request==Request.NONE&&!navigating);
        if(primaryButton!=null){UiState.Stage s=stage();primaryButton.setEnabled(UiState.canCalculate(s,usable())||UiState.canStart(s,usable()));}
        if(recalcButton!=null)recalcButton.setEnabled(navigating&&usable()&&!rerouting);
    }
    @Override public void onBackPressed(){
        if(arView!=null){closeAR();return;}
        if(request!=Request.NONE||panel!=Panel.MAIN){handlePanel();return;}
        if(navigating){
            new AlertDialog.Builder(this).setMessage("Akhiri navigasi?").setPositiveButton("Akhiri",(d,i)->toggleNavigation()).setNegativeButton("Lanjut",null).show();return;
        }
        if(destination!=null){clearDestination();return;}super.onBackPressed();
    }
    private Network.Place stored(String key){
        try{return Network.Place.from(new JSONObject(prefs.getString(key,"")));}catch(Exception e){return null;}
    }
    private List<Network.Place> list(String key){
        List<Network.Place> result=new ArrayList<>();try{JSONArray a=new JSONArray(prefs.getString(key,"[]"));for(int i=0;i<a.length();i++)result.add(Network.Place.from(a.getJSONObject(i)));}catch(Exception ignored){}return result;
    }
    private void writeList(String key,List<Network.Place> items){
        try{JSONArray a=new JSONArray();for(Network.Place p:items)a.put(p.json());prefs.edit().putString(key,a.toString()).apply();}catch(JSONException ignored){}
    }
    private void recordHistory(){
        if(!prefs.getBoolean("historyEnabled",false)||destination==null)return;
        List<Network.Place> recent=list("history");recent.removeIf(p->p.same(destination));recent.add(0,destination);
        if(recent.size()>10)recent=new ArrayList<>(recent.subList(0,10));writeList("history",recent);
    }
    @Override protected void onStart(){super.onStart();if(leaving)return;mapView.onStart();GodotLink.onStart(this);}
    @Override protected void onResume(){
        super.onResume();if(leaving)return;GodotLink.onResume(this);foreground=true;NavigationService.uiActive=true;mapView.onResume();
        if(backgrounded&&navigating){
            backgrounded=false;progress=Math.max(progress,NavCheckpoint.prefs(this).getFloat("progress",0));lastMatchTime=SystemClock.elapsedRealtime();
            String state=NavCheckpoint.prefs(this).getString("state","");
            if("arrived".equals(state)){walked.add(progress,0,SystemClock.elapsedRealtime());completeSegment();}
            else if("stopped".equals(state)){stopNav();message="Navigasi diakhiri";}
            else if(!NavigationService.active){stopNav(true);message="Navigasi dijeda · lanjutkan sesi tersimpan";}
            else {getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);guidance="Memperbarui posisi…";}
        }
        startGPS();render(false);if(openCameraAfterPermission)openAR();else if(discoveryPermissionPending)openDiscovery();
        watchFacing();
        renewWhenIdle();
        if(GodotLink.hasAds(this))clock.postDelayed(()->{if(foreground&&!destroyed)GodotLink.start(this);},1500);
    }
    @Override protected void onPause(){
        if(leaving){super.onPause();return;}
        foreground=false;steps.set(false);facing.set(false);generation++;rerouting=false;if(offlineMaps!=null)offlineMaps.stop();
        if(request!=Request.NONE){request=Request.NONE;message="Proses dihentikan saat aplikasi ditutup. Coba lagi.";messageError=false;panel=Panel.MAIN;}
        closeAR();
        if(navigating&&!cameraPermissionPending&&!arInstallPending){
            saveCheckpoint();
            if(NavigationService.active&&checkpointEnabled){backgrounded=true;NavigationService.uiActive=false;if(tts!=null)tts.stop();}
            else{stopNav(true);message="Navigasi dijeda. Lanjutkan sesi tersimpan.";messageError=false;panel=Panel.MAIN;}
        }
        liveLocation.stop();mapView.onPause();GodotLink.onPause(this);super.onPause();
    }
    @Override protected void onStop(){if(!leaving||mapView!=null){mapView.onStop();GodotLink.onStop(this);}super.onStop();}
    @Override public void onLowMemory(){super.onLowMemory();if(mapView!=null)mapView.onLowMemory();}
    @Override protected void onSaveInstanceState(Bundle b){
        super.onSaveInstanceState(b);if(mapView==null)return;mapView.onSaveInstanceState(b);
        try{if(destination!=null)b.putString("geoar.destination",destination.json().toString());}catch(JSONException ignored){}
        b.putBoolean("geoar.collapsed",collapsed);b.putBoolean("mapar.route",route!=null);
        b.putBoolean("mapar.picking",panel==Panel.PICK);RouteGeometry.Point pick=picker.point();
        if(panel==Panel.PICK&&pick!=null){b.putBoolean("mapar.pickPoint",true);b.putDouble("mapar.pickLat",pick.lat);b.putDouble("mapar.pickLon",pick.lon);}
    }
    @Override protected void onDestroy(){if(mapView==null){super.onDestroy();return;}closeAR();GodotLink.onDestroy(this);destroyed=true;clock.removeCallbacks(tick);worker.shutdownNow();steps.set(false);disk.submit(()->journal.close());disk.shutdown();if(tts!=null){tts.stop();tts.shutdown();}mapView.onDestroy();super.onDestroy();}
}
