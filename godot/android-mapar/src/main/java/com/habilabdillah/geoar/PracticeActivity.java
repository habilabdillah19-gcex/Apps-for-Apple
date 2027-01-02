package com.habilabdillah.geoar;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

/** Explicit rehearsal. Independent from live route, location, service, and trip history. */
public final class PracticeActivity extends Activity {
    private static final class Spec {
        Network.Route route; RouteGeometry.Point start; Network.Place dest; boolean walking,tolls,ferries; String endpoint;
    }
    private static Spec pending;
    static void launch(Activity host,Network.Route route,RouteGeometry.Point start,Network.Place dest,boolean walking){
        Spec s=new Spec();s.route=route;s.start=start;s.dest=dest;s.walking=walking;
        android.content.SharedPreferences prefs=host.getSharedPreferences("geoar",MODE_PRIVATE);
        s.endpoint=prefs.getString("route",Network.DEFAULT_ROUTE);s.tolls=prefs.getBoolean("avoidTolls",false);s.ferries=prefs.getBoolean("avoidFerries",false);
        pending=s;host.startActivity(new Intent(host,PracticeActivity.class));
    }
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Network.Route route;private PracticeProgress progress;
    private LinearLayout root,controls;
    private TextView metrics,info,steps;private Button play,advance,restart,camera;
    private RouteSketch sketch;private ArNavigationView ar;
    private boolean playing,active,loading,dark;private String source="Contoh sintetis · bukan jalan nyata";
    private int ink,muted,surface,accent;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        String theme=getSharedPreferences("geoar",MODE_PRIVATE).getString("theme","system");
        dark="dark".equals(theme)||("system".equals(theme)&&(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);
        ink=dark?CyberHud.WHITE:0xff10201d;muted=dark?0xffb4c2c0:0xff465a56;surface=dark?CyberHud.NAVY:0xffeef3f2;accent=dark?CyberHud.MINT:0xff0b7a5c;
        getWindow().setStatusBarColor(surface);getWindow().setNavigationBarColor(surface);
        if(!dark)getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
        Spec s=pending;pending=null;
        build();
        if(s!=null&&s.route!=null){source="Rute dipilih · hanya latihan";load(s.route);}
        else if(s!=null&&s.start!=null&&s.dest!=null){
            loading=true;info.setText("Menghitung rute online dari titik awal manual…");refresh();
            worker.submit(()->{
                try{Network.Route result=Network.alternatives(s.endpoint,s.start,s.dest.point,s.walking,false,s.tolls,s.ferries).get(0);
                    runOnUiThread(()->{if(isDestroyed()||isFinishing())return;loading=false;source="Rute online · titik awal manual";load(result);});
                }catch(Exception e){runOnUiThread(()->{if(isDestroyed()||isFinishing())return;loading=false;source="Rute online gagal · contoh sintetis pengganti";load(example());});}
            });
        }else load(example());
    }
    private static Network.Route example(){
        List<RouteGeometry.Point> p=Arrays.asList(new RouteGeometry.Point(0,0),new RouteGeometry.Point(.0007,0),new RouteGeometry.Point(.0007,.0006),new RouteGeometry.Point(.0013,.0006));
        List<Network.Step> steps=Arrays.asList(new Network.Step(1,"Belok kanan",78),new Network.Step(2,"Belok kiri",67),new Network.Step(3,"Menuju akhir latihan",67));
        double[] l=RouteGeometry.cumulative(p);return new Network.Route(p,steps,l[3]/1000,l[3]/1.4);
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String text,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);v.setTypeface(!bold?Fonts.body(this):size>=16?Fonts.title(this):Fonts.bold(this));return v;
    }
    private Button button(String text,Runnable action){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setTextSize(14);b.setTextColor(ink);b.setMinHeight(dp(48));
        b.setTypeface(Fonts.bold(this));b.setStateListAnimator(null);b.setPadding(dp(16),0,dp(16),0);
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(dark?0x24eaf4f2:0x1a0b7a5c);d.setCornerRadius(dp(24));
        b.setBackground(new android.graphics.drawable.InsetDrawable(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x3352ffc0),d,d.getConstantState().newDrawable()),dp(2)));b.setOnClickListener(v->action.run());return b;
    }
    private void build(){
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(16),dp(12),dp(16),dp(12));root.setBackgroundColor(surface);setContentView(root);
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.addView(label("AR Sandbox",20,ink,true),new LinearLayout.LayoutParams(0,-2,1));bar.addView(button("Keluar",this::finish));root.addView(bar);
        root.addView(label("SIMULASI · BUKAN NAVIGASI",12,ink,true));
        info=label(source,13,muted,false);root.addView(info);
        sketch=new RouteSketch();sketch.setContentDescription("Skema lintasan simulasi, bukan peta aktual");root.addView(sketch,new LinearLayout.LayoutParams(-1,0,1));
        metrics=label("—",24,ink,true);root.addView(metrics);
        steps=label("—",14,muted,false);root.addView(steps);
        LinearLayout row=new LinearLayout(this);play=button("Putar simulasi",()->{if(progress==null||progress.done())return;playing=!playing;refresh();});advance=button("Maju 20 m",()->{if(progress!=null){progress.advance(20);refresh();}});row.addView(play,new LinearLayout.LayoutParams(0,-2,1));row.addView(advance,new LinearLayout.LayoutParams(0,-2,1));root.addView(row);
        controls=new LinearLayout(this);restart=button("Ulangi",()->{if(progress!=null){playing=false;progress.seek(0);refresh();}});camera=button("Kamera latihan",this::requestCamera);controls.addView(restart,new LinearLayout.LayoutParams(0,-2,1));controls.addView(camera,new LinearLayout.LayoutParams(0,-2,1));root.addView(controls);
        root.addView(label("Skema saja. Jangan gunakan simulasi sebagai petunjuk di jalan.",12,muted,false));
    }
    private void load(Network.Route r){route=r;progress=new PracticeProgress(r.lengths[r.lengths.length-1]);info.setText(source);refresh();}
    private String distance(double m){return m>=1000?String.format(new Locale("id","ID"),"%.1f km",m/1000):Math.round(m)+" m";}
    private void refresh(){
        boolean ready=progress!=null&&!loading;play.setEnabled(ready&&!progress.done());advance.setEnabled(ready&&!progress.done());restart.setEnabled(ready);camera.setEnabled(ready&&DeviceCapabilities.camera(this));
        if(!ready)return;
        if(progress.done())playing=false;
        String direction=progress.done()?"Latihan selesai":practiceInstruction();
        metrics.setText("Sisa "+distance(progress.remaining())+" · "+progress.percent()+"%");
        steps.setText(direction);play.setText(playing?"Jeda":"Putar simulasi");sketch.invalidate();
        if(ar!=null){ar.updatePractice(direction,progress.remaining(),progress.done());ar.updatePracticeProgress(progress.percent());ar.practicePlayback(this::togglePlay,playing,progress.done());}
    }
    private String practiceInstruction(){
        for(Network.Step step:route.steps)if(route.lengths[step.index]>progress.meters()+.5)return step.instruction;
        return "Menuju akhir latihan";
    }
    private void togglePlay(){if(progress!=null&&!progress.done()){playing=!playing;refresh();}}
    private final Runnable tick=new Runnable(){public void run(){if(!active)return;if(playing&&progress!=null){progress.advance(Math.max(2,route.lengths[route.lengths.length-1]/300));refresh();}handler.postDelayed(this,500);}};
    @Override protected void onResume(){super.onResume();active=true;if(ar!=null)ar.start();handler.post(tick);}
    @Override protected void onPause(){active=false;playing=false;handler.removeCallbacks(tick);if(ar!=null)ar.stop();refresh();super.onPause();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);worker.shutdownNow();if(ar!=null)ar.stop();super.onDestroy();}
    private void requestCamera(){
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},6);return;}openCamera();
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] g){super.onRequestPermissionsResult(code,p,g);if(code==6&&g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED&&!isFinishing())openCamera();}
    private void openCamera(){
        if(ar!=null||progress==null)return;
        ar=new ArNavigationView(this,this::closeCamera,null,false,false,false,false,true);
        playing=false;setContentView(ar);if(active)ar.start();refresh();
    }
    private void closeCamera(){if(ar==null)return;playing=false;ar.stop();ar=null;setContentView(root);refresh();}
    @Override public void onBackPressed(){if(ar!=null)closeCamera();else super.onBackPressed();}
    private final class RouteSketch extends View{
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        RouteSketch(){super(PracticeActivity.this);}
        @Override protected void onDraw(Canvas c){
            if(route==null||progress==null)return;
            List<RouteGeometry.Point> points=JourneyMath.overview(route.points,1200);
            RouteGeometry.Point origin=points.get(0);double minX=0,maxX=0,minY=0,maxY=0;
            for(RouteGeometry.Point q:points){double x=ArMath.east(origin,q),y=ArMath.north(origin,q);minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);}
            double pad=dp(28),scale=Math.min(Math.max(1,getWidth()-2*pad)/Math.max(1,maxX-minX),Math.max(1,getHeight()-2*pad)/Math.max(1,maxY-minY));
            double cx=(minX+maxX)/2,cy=(minY+maxY)/2;Path path=new Path();boolean first=true;
            for(RouteGeometry.Point q:points){float x=(float)(getWidth()/2+(ArMath.east(origin,q)-cx)*scale),y=(float)(getHeight()/2-(ArMath.north(origin,q)-cy)*scale);if(first){path.moveTo(x,y);first=false;}else path.lineTo(x,y);}
            p.setColor(muted);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(dp(5));c.drawPath(path,p);
            RouteGeometry.Point q=ArMath.at(route.points,route.lengths,progress.meters());
            float x=(float)(getWidth()/2+(ArMath.east(origin,q)-cx)*scale),y=(float)(getHeight()/2-(ArMath.north(origin,q)-cy)*scale);
            p.setStyle(Paint.Style.FILL);p.setColor(accent);c.drawCircle(x,y,dp(9),p);p.setColor(ink);c.drawCircle(x,y,dp(3),p);
        }
    }
}
