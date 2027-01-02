package com.habilabdillah.geoar;

import android.app.Activity;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.FrameLayout;
import java.util.*;
import org.godotengine.godot.*;
import org.godotengine.godot.plugin.GodotPlugin;
import org.godotengine.godot.utils.ProcessPhoenix;

/**
 * The Godot engine inside Map.AR. It lives as long as the process and can only be used by one activity: when that activity
 * goes away its OpenGL context is lost and Godot cannot start twice. The next activity therefore restarts the process,
 * or draws AR with Filament while a navigation runs in the background.
 */
final class GodotLink implements GodotHost {
    /** What the activity offers to the engine. */
    interface Screen {FrameLayout below();FrameLayout above();void engineReady();void room(float dp);}
    private static final String TRIES="godotTries",TRIES_VERSION="godotTriesVersion",STATE="mapar.state",ADS="iklan/penyedia.gd";
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static GodotLink link;
    /** Started in this process, even when its activity is gone. */
    private static boolean started;
    static volatile float[] packet;static volatile long takenAt;static volatile boolean navigating;
    private static volatile int drawn=-1;

    private Activity activity;private Godot godot;private MapArPlugin plugin;private FrameLayout container;private boolean resumed,arOpen;
    private final ViewGroup.OnHierarchyChangeListener lift=new ViewGroup.OnHierarchyChangeListener(){
        @Override public void onChildViewAdded(View parent,View child){MAIN.post(GodotLink.this::raise);}
        @Override public void onChildViewRemoved(View parent,View child){}
    };
    private GodotLink(){}

    /** False on devices without OpenGL ES 3, after the engine stopped the app twice, or when its activity is gone. */
    static boolean available(Activity a){
        if(!(a instanceof Screen))return false;
        if(started)return link!=null&&link.activity==a;
        android.app.ActivityManager manager=(android.app.ActivityManager)a.getSystemService(Context.ACTIVITY_SERVICE);
        if(manager==null||manager.getDeviceConfigurationInfo().reqGlEsVersion<0x30000||manager.isLowRamDevice())return false;
        SharedPreferences prefs=prefs(a);
        return prefs.getInt(TRIES_VERSION,0)!=BuildConfig.VERSION_CODE||prefs.getInt(TRIES,0)<2;
    }
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("geoar",Context.MODE_PRIVATE);}
    /** Advertising code in the Godot project (iklan/penyedia.gd) has to run from the first screen. */
    static boolean hasAds(Context c){
        for(String name:new String[]{ADS,ADS+"c",ADS+".remap"})try(java.io.InputStream in=c.getAssets().open(name)){return true;}catch(java.io.IOException ignored){}
        return false;
    }
    static boolean start(Activity a){
        if(started)return link!=null&&link.activity==a;
        if(!available(a))return false;
        // Written before any native call: a driver crash then counts as a failed start.
        SharedPreferences prefs=prefs(a);int tries=prefs.getInt(TRIES_VERSION,0)==BuildConfig.VERSION_CODE?prefs.getInt(TRIES,0):0;
        prefs.edit().putInt(TRIES_VERSION,BuildConfig.VERSION_CODE).putInt(TRIES,tries+1).commit();
        started=true;GodotLink made=new GodotLink();
        try{
            made.open(a);link=made;return true;
        }catch(RuntimeException|LinkageError|AssertionError e){android.util.Log.w("MapARGodot","Filament fallback",e);made.activity=null;return false;}
    }
    private void open(Activity a){
        activity=a;godot=Godot.getInstance(a.getApplicationContext());plugin=new MapArPlugin(godot);
        if(!godot.initEngine(this,Collections.singletonList("--xr_mode_regular"),Collections.singleton(plugin)))throw new IllegalStateException("initEngine");
        godot.onStart(this);
        container=godot.onInitRenderView(this);
        if(container==null||godot.getRenderView()==null)throw new IllegalStateException("onInitRenderView");
        SurfaceView surface=godot.getRenderView().getView();
        // Above the camera, below the window with all text and buttons.
        surface.setZOrderMediaOverlay(true);surface.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        surface.setFocusable(false);surface.setFocusableInTouchMode(false);
        container.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        ((Screen)a).below().addView(container,new FrameLayout.LayoutParams(-1,-1));fit();
        container.setOnHierarchyChangeListener(lift);raise();
        godot.onResume(this);resumed=true;
    }
    /** Views of plugins, such as a banner, belong above the app and not behind the map. */
    private void raise(){
        if(activity==null||container==null)return;FrameLayout above=((Screen)activity).above();View surface=godot.getRenderView().getView();
        for(int i=container.getChildCount()-1;i>container.indexOfChild(surface);i--){
            View v=container.getChildAt(i);ViewGroup.LayoutParams p=v.getLayoutParams();container.removeViewAt(i);above.addView(v,p);
        }
    }
    /** A closed AR layer keeps a tiny picture, so the map does not pay for a second full screen. */
    private void fit(){
        View surface=godot.getRenderView().getView();ViewGroup.LayoutParams p=surface.getLayoutParams();int side=arOpen?-1:16;
        if(p.width!=side){p.width=side;p.height=side;surface.setLayoutParams(p);}
    }
    // ---- Life of the activity ----
    private static boolean owns(Activity a){return link!=null&&link.activity==a;}
    static void onStart(Activity a){if(owns(a))link.godot.onStart(link);}
    static void onResume(Activity a){if(owns(a)&&!link.resumed){link.resumed=true;link.godot.onResume(link);}}
    static void onPause(Activity a){if(owns(a)&&link.resumed){link.resumed=false;settle();link.godot.onPause(link);}}
    static void onStop(Activity a){if(owns(a))link.godot.onStop(link);}
    static void onDestroy(Activity a){if(owns(a)){packet=null;link.activity=null;link.container=null;link=null;}}
    static void onConfiguration(Activity a,android.content.res.Configuration c){if(owns(a))link.godot.onConfigurationChanged(c);}
    static void onPermissions(Activity a,int code,String[] names,int[] grants){if(owns(a))link.godot.onRequestPermissionsResult(code,names,grants);}
    static void onResult(Activity a,int code,int result,Intent data){if(owns(a))link.godot.onActivityResult(code,result,data);}

    /** True when a new process is on its way, so the caller must finish. Never during a navigation in the background. */
    static boolean renew(Activity a,Bundle state){
        if(!started||NavigationService.active)return false;
        Intent again=new Intent(a,a.getClass()).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
        if(state!=null)again.putExtra(STATE,state);
        ProcessPhoenix.triggerRebirth(a,again);return true;
    }
    /** Screen state that was carried over from the previous process. */
    static Bundle carried(Activity a){
        try{
            Bundle extras=a.getIntent()==null?null:a.getIntent().getExtras();if(extras==null)return null;
            extras.setClassLoader(a.getClassLoader());Bundle state=extras.getBundle(STATE);if(state!=null)state.setClassLoader(a.getClassLoader());
            a.getIntent().removeExtra(STATE);return state;
        }catch(RuntimeException e){return null;}
    }
    // ---- Between the app and GDScript ----
    static void show(float[] p){packet=p;}
    static int drawn(){return drawn;}
    static void drew(int layer){
        drawn=layer;MAIN.post(GodotLink::settle);
    }
    /** The start went well. Leaving the app is not a crash either. */
    private static void settle(){
        if(link==null||link.activity==null)return;SharedPreferences prefs=prefs(link.activity);
        if(prefs.getInt(TRIES,0)!=0)prefs.edit().putInt(TRIES,0).apply();
    }
    static void arOpen(boolean open){if(link==null)return;link.arOpen=open;link.fit();if(!open)settle();}
    static void walking(boolean on){if(navigating==on)return;navigating=on;if(link!=null)link.plugin.tell(MapArPlugin.WALK,on);}
    static void arrived(){if(link!=null)link.plugin.tell(MapArPlugin.ARRIVED);}
    static void tripClosed(){if(link!=null)link.plugin.tell(MapArPlugin.CLOSED);}
    static void room(float dp){MAIN.post(()->{if(link!=null&&link.activity!=null)((Screen)link.activity).room(dp);});}
    static void mainLoop(){MAIN.post(()->{if(link!=null&&link.activity!=null)((Screen)link.activity).engineReady();});}

    // ---- GodotHost ----
    @Override public Activity getActivity(){return activity;}
    @Override public Godot getGodot(){return godot;}
    @Override public Set<GodotPlugin> getHostPlugins(Godot engine){return Collections.singleton(plugin);}
    @Override public void runOnHostThread(Runnable action){if(Looper.myLooper()==Looper.getMainLooper())action.run();else MAIN.post(action);}
    /** The engine never closes the app: a navigation may be running. */
    @Override public void onGodotForceQuit(Godot instance){}
    @Override public boolean onGodotForceQuit(int id){return true;}
    @Override public void onGodotRestartRequested(Godot instance){}
}
