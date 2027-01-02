package com.habilabdillah.geoar;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import android.speech.tts.TextToSpeech;
import java.util.Locale;

/** Opt-in foreground location service, started only by a visible Activity.
 * Camera and networking remain off while UI is hidden; no automatic background reroute. */
public final class NavigationService extends Service implements LocationListener {
    static volatile boolean active=false,uiActive=true;
    static final String STOP="com.habilabdillah.geoar.NAV_STOP";
    private static final String CHANNEL="mapar-navigation";
    private static final int ID=981;
    private LiveLocation liveLocation;private NotificationManager notifications;
    private final Handler main=new Handler(Looper.getMainLooper());
    private Network.Route route;private Network.Place destination;private boolean walking,voiceReady;
    private TextToSpeech tts;private long revision=-1,lastFix=0,lastMatch=0,lastNotice=0;
    private Location lastAccepted;
    private double progress=0;private int spoken=-1;
    private final ArExperience.Arrival arrival=new ArExperience.Arrival();
    @Override public void onCreate(){
        super.onCreate();liveLocation=new LiveLocation(this,this);notifications=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        if(Build.VERSION.SDK_INT>=26){NotificationChannel c=new NotificationChannel(CHANNEL,"Navigasi Map.AR",NotificationManager.IMPORTANCE_LOW);c.setShowBadge(false);notifications.createNotificationChannel(c);}
    }
    private Notification notification(String text,String detail){
        Intent launch=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Intent stop=new Intent(this,NavigationService.class).setAction(STOP);
        PendingIntent open=PendingIntent.getActivity(this,1,launch,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent halt=PendingIntent.getService(this,2,stop,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
        return b.setSmallIcon(R.drawable.ic_geoar).setContentTitle(text).setContentText(detail).setStyle(new Notification.BigTextStyle().bigText(detail))
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(new Notification.Action.Builder(null,"Akhiri",halt).build()).build();
    }
    @android.annotation.SuppressLint("MissingPermission")
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null&&STOP.equals(intent.getAction())){NavCheckpoint.state(this,"stopped");stopSelf();return START_NOT_STICKY;}
        try{
            if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED)throw new SecurityException("GPS permission");
            startForeground(ID,notification("Map.AR · navigasi aktif","Ketuk untuk membuka peta"));
            active=true;reload();
            if(tts==null)tts=new TextToSpeech(this,status->{if(status==TextToSpeech.SUCCESS&&tts!=null){int lang=tts.setLanguage(new Locale("id","ID"));if(lang<TextToSpeech.LANG_AVAILABLE)lang=tts.setLanguage(Locale.US);voiceReady=lang>=TextToSpeech.LANG_AVAILABLE;}});
            liveLocation.start();
            main.removeCallbacks(tick);main.postDelayed(tick,5000);
        }catch(Exception e){active=false;NavCheckpoint.state(this,"paused");stopSelf();}
        return START_NOT_STICKY;
    }
    private void reload()throws Exception{
        long v=NavCheckpoint.prefs(this).getLong("revision",0);
        if(v==revision)return;
        RouteFiles.Loaded l=NavCheckpoint.load(this);if(l.route.offline)throw new IllegalStateException("Legacy route requires online recalculation");route=l.route;destination=l.destination;walking=l.walking;progress=NavCheckpoint.prefs(this).getFloat("progress",0);
        revision=v;lastMatch=SystemClock.elapsedRealtime();arrival.reset();spoken=-1;
    }
    private boolean voice(){return getSharedPreferences("geoar",MODE_PRIVATE).getBoolean("voice",false);}
    @android.annotation.SuppressLint("MissingPermission")
    private void notifyText(String title,String detail){
        if(SystemClock.elapsedRealtime()-lastNotice<1500)return;lastNotice=SystemClock.elapsedRealtime();notifications.notify(ID,notification(title,detail));
    }
    private final Runnable tick=new Runnable(){public void run(){
        if(!active)return;
        if(!uiActive&&SystemClock.elapsedRealtime()-lastFix>30000)notifyText("Map.AR · lokasi belum stabil","Buka peta bila posisi tidak tersedia.");
        main.postDelayed(this,5000);
    }};
    @Override public void onLocationChanged(Location fix){
        if(uiActive||!active)return;
        try{
            reload();
            long age=SystemClock.elapsedRealtimeNanos()-fix.getElapsedRealtimeNanos();
            if(!liveLocation.enabled()||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED||!DeviceCapabilities.actualFix(fix,35,15_000_000_000L)){arrival.reset();notifyText("Map.AR · lokasi belum stabil","Panduan suara dijeda.");return;}
            if(lastAccepted!=null&&!LocationPolicy.prefer(lastAccepted.getAccuracy(),fix.getElapsedRealtimeNanos()-lastAccepted.getElapsedRealtimeNanos(),fix.getAccuracy()))return;
            lastAccepted=new Location(fix);long now=SystemClock.elapsedRealtime();lastFix=now;
            RouteGeometry.Point p=new RouteGeometry.Point(fix.getLatitude(),fix.getLongitude());
            double limit=NavigationPolicy.advanceLimit(walking,(now-lastMatch)/1000.,fix.getAccuracy());lastMatch=now;
            RouteGeometry.Match m=RouteGeometry.match(route.points,route.lengths,p,progress,limit);
            if(m.offRoute>NavigationPolicy.threshold(walking,fix.getAccuracy())){
                arrival.reset();notifyText("Map.AR · keluar dari rute","Berhenti di tempat aman lalu buka peta untuk menghitung ulang.");return;
            }
            progress=m.meters;NavCheckpoint.progress(this,progress);
            double total=route.lengths[route.lengths.length-1],left=Math.max(0,total-progress);
            if(arrival.update(fix.getElapsedRealtimeNanos(),fix.getAccuracy(),left,RouteGeometry.distance(p,destination.point),RouteGeometry.distance(p,route.points.get(route.points.size()-1)),m.offRoute<=12)){
                NavCheckpoint.state(this,"arrived");notifyText("Map.AR · sekitar tujuan","Buka aplikasi untuk menyelesaikan segmen.");stopSelf();return;
            }
            int next=route.nextStep(progress);Network.Step step=route.steps.get(next);
            double dist=Math.max(0,route.lengths[step.index]-progress);
            String remain=String.format(Locale.US,"%.1f km · %s",left/1000,JourneyMath.duration(route.seconds*left/Math.max(1,total)));
            notifyText(step.instruction,"Sisa "+remain);
            if(voice()&&voiceReady&&tts!=null&&dist<150&&spoken!=next){spoken=next;tts.speak(step.instruction,TextToSpeech.QUEUE_FLUSH,null,"nav-"+next);}
        }catch(Exception e){notifyText("Map.AR · sesi perlu dimuat ulang","Buka aplikasi di tempat aman.");}
    }
    @Override public void onProviderEnabled(String provider){}
    @Override public void onProviderDisabled(String provider){if(!uiActive&&!liveLocation.enabled())notifyText("Map.AR · lokasi dinonaktifkan","Aktifkan lokasi untuk melanjutkan.");}
    @Override public void onStatusChanged(String provider,int status,Bundle extras){}
    @Override public android.os.IBinder onBind(Intent intent){return null;}
    @Override public void onDestroy(){
        active=false;main.removeCallbacks(tick);if(liveLocation!=null)liveLocation.stop();if(tts!=null){tts.stop();tts.shutdown();tts=null;}
        if("active".equals(NavCheckpoint.prefs(this).getString("state","")))NavCheckpoint.state(this,"paused");
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
