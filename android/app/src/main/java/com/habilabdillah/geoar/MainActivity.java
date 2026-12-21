package com.habilabdillah.geoar;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.*;
import android.net.Uri;
import android.os.*;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import org.json.*;
import org.maplibre.android.MapLibre;
import org.maplibre.android.maps.*;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.*;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.android.module.http.HttpRequestUtil;
import okhttp3.OkHttpClient;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity implements LocationListener {
    private static final int INK=Color.rgb(18,61,57), TEAL=Color.rgb(23,109,102), BG=Color.rgb(243,247,245);
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler clock=new Handler(Looper.getMainLooper());
    private MapView mapView;
    private MapLibreMap map;
    private Style style;
    private EditText search;
    private TextView gps, title, detail;
    private Button routeButton, navButton, stepsButton, saveButton, voiceButton;
    private CheckBox walk;
    private LocationManager locationManager;
    private Location fix;
    private Network.Place destination;
    private Network.Route route;
    private TextToSpeech tts;
    private boolean voiceReady=false,voice=false,navigating=false,busy=false,centered=false,destroyed=false,foreground=false;
    private int generation=0, spoken=-1, offCount=0;
    private double progress=0;
    private long lastMatchTime=0;
    private android.content.SharedPreferences prefs;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("geoar",MODE_PRIVATE);
        MapLibre.getInstance(this);
        HttpRequestUtil.setOkHttpClient(new OkHttpClient.Builder().addInterceptor(chain -> chain.proceed(
                chain.request().newBuilder().header("User-Agent",Network.AGENT).build())).build());
        locationManager=(LocationManager)getSystemService(LOCATION_SERVICE);
        tts=new TextToSpeech(this,status -> {if(status==TextToSpeech.SUCCESS && tts!=null){voiceReady=true;tts.setLanguage(new Locale("id","ID"));}});
        buildUI(state);
        if(!hasLocation()) requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},4);
        clock.postDelayed(tick,3000);
    }
    private int dp(float n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    private TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;
    }
    private GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private Button button(String s,boolean primary,Runnable action){
        Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextSize(13);b.setMinHeight(dp(45));
        b.setTextColor(primary?Color.WHITE:INK);b.setBackground(shape(primary?TEAL:Color.WHITE,12));
        b.setPadding(dp(8),dp(6),dp(8),dp(6));b.setOnClickListener(v->action.run());return b;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    private void add(LinearLayout parent,View v,int weight){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,weight);lp.setMargins(dp(3),dp(3),dp(3),dp(3));parent.addView(v,lp);
    }
    private void buildUI(Bundle state){
        LinearLayout root=column();root.setBackgroundColor(BG);root.setPadding(dp(12),dp(8),dp(12),dp(8));
        LinearLayout header=row();
        TextView logo=text("GeoAR",25,INK,true);header.addView(logo,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(button("Tujuan tersimpan",false,this::savedPlaces));header.addView(button("⚙",false,this::settings));
        root.addView(header);
        LinearLayout searchRow=row();
        search=new EditText(this);search.setSingleLine(true);search.setHint("Cari tempat atau alamat");search.setTextSize(15);
        search.setPadding(dp(12),dp(8),dp(8),dp(8));search.setBackground(shape(Color.WHITE,12));
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v,a,event)->{if(a==EditorInfo.IME_ACTION_SEARCH){search();return true;}return false;});
        searchRow.addView(search,new LinearLayout.LayoutParams(0,dp(48),1));searchRow.addView(button("Cari",true,this::search));
        root.addView(searchRow);
        LinearLayout mode=row(); walk=new CheckBox(this);walk.setText("Jalan kaki");walk.setTextColor(INK);mode.addView(walk);
        mode.addView(text("  (default mobil)",12,INK,false));
        Button locate=button("GPS saya",false,this::locate);mode.addView(locate,new LinearLayout.LayoutParams(0,-2,1));
        walk.setOnCheckedChangeListener((v,checked)->{resetRoute();if(destination!=null)title.setText("Moda berubah • hitung rute");});
        root.addView(mode);
        gps=text("Menunggu GPS…",12,INK,false);root.addView(gps);
        mapView=new MapView(this);mapView.onCreate(state);
        LinearLayout.LayoutParams mapParams=new LinearLayout.LayoutParams(-1,0,1);
        mapParams.setMargins(0,dp(6),0,dp(3));root.addView(mapView,mapParams);
        TextView credit=text("© OpenStreetMap contributors • MapLibre • Valhalla",11,INK,false);
        credit.setOnClickListener(v->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.openstreetmap.org/copyright"))));
        root.addView(credit);
        title=text("Tentukan tujuan",18,INK,true);title.setMaxLines(3);root.addView(title);
        detail=text("Cari alamat atau tekan lama pada peta. GPS diperlukan untuk menghitung rute.",14,INK,false);detail.setMaxLines(5);root.addView(detail);
        LinearLayout first=row();
        routeButton=button("Hitung rute",true,()->calculate(false));add(first,routeButton,1);
        saveButton=button("Simpan",false,this::saveDestination);add(first,saveButton,1);
        stepsButton=button("Petunjuk",false,this::showSteps);add(first,stepsButton,1);
        root.addView(first);
        LinearLayout second=row();
        navButton=button("Mulai navigasi",true,this::toggleNavigation);add(second,navButton,2);
        voiceButton=button("Suara mati",false,()->{voice=!voice;voiceButton.setText(voice?"Suara aktif":"Suara mati");if(!voice&&tts!=null)tts.stop();if(voice){spoken=-1;if(!voiceReady)toast("Layanan suara belum siap");}});add(second,voiceButton,1);
        root.addView(second);
        setContentView(root);root.setFocusableInTouchMode(true);root.requestFocus();
        updateButtons();
        mapView.getMapAsync(m->{
            map=m;
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(-2.5,118),4.5));
            map.setStyle(new Style.Builder().fromJson(mapStyle()),loaded->{style=loaded;draw();if(fix!=null)locate();});
            map.addOnMapLongClickListener(p->{choose(new Network.Place(String.format(Locale.US,"Titik %.5f, %.5f",p.getLatitude(),p.getLongitude()),p.getLatitude(),p.getLongitude()));return true;});
        });
    }
    private String mapStyle(){
        return """
        {"version":8,"sources":{
          "osm":{"type":"raster","tiles":["https://tile.openstreetmap.org/{z}/{x}/{y}.png"],"tileSize":256,"maxzoom":19,"attribution":"© OpenStreetMap contributors"},
          "route":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}},
          "gps":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}},
          "destination":{"type":"geojson","data":{"type":"FeatureCollection","features":[]}}
        },"layers":[
          {"id":"base","type":"raster","source":"osm"},
          {"id":"route-outline","type":"line","source":"route","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"#ffffff","line-width":9}},
          {"id":"route-line","type":"line","source":"route","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"#1678cb","line-width":6}},
          {"id":"gps-dot","type":"circle","source":"gps","paint":{"circle-radius":8,"circle-color":"#176DFF","circle-stroke-width":3,"circle-stroke-color":"#ffffff"}},
          {"id":"destination-dot","type":"circle","source":"destination","paint":{"circle-radius":9,"circle-color":"#c74134","circle-stroke-width":3,"circle-stroke-color":"#ffffff"}}
        ]}
        """;
    }
    private String pointJSON(RouteGeometry.Point p){
        return p==null?"{\"type\":\"FeatureCollection\",\"features\":[]}":String.format(Locale.US,
            "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[%.7f,%.7f]},\"properties\":{}}",p.lon,p.lat);
    }
    private void source(String name,String json){if(style!=null){GeoJsonSource s=style.getSourceAs(name);if(s!=null)s.setGeoJson(json);}}
    private void draw(){
        source("gps",pointJSON(fix==null?null:new RouteGeometry.Point(fix.getLatitude(),fix.getLongitude())));
        source("destination",pointJSON(destination==null?null:destination.point));
        if(route==null){source("route","{\"type\":\"FeatureCollection\",\"features\":[]}");return;}
        StringBuilder line=new StringBuilder("{\"type\":\"Feature\",\"geometry\":{\"type\":\"LineString\",\"coordinates\":[");
        for(RouteGeometry.Point p:route.points){if(line.charAt(line.length()-1)!='[')line.append(',');line.append('[').append(p.lon).append(',').append(p.lat).append(']');}
        line.append("]},\"properties\":{}}");source("route",line.toString());
    }
    private boolean hasLocation(){return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    @android.annotation.SuppressLint("MissingPermission")
    private void startGPS(){
        if(!hasLocation()){gps.setText("Izin lokasi belum diberikan");return;}
        try{
            for(String provider:Arrays.asList(LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER)){
                if(locationManager.isProviderEnabled(provider)){
                    locationManager.requestLocationUpdates(provider,1000,0,this);
                    Location last=locationManager.getLastKnownLocation(provider);if(last!=null)onLocationChanged(last);
                }
            }
        }catch(SecurityException|IllegalArgumentException e){gps.setText("GPS tidak tersedia");}
    }
    private boolean usable(){
        return fix!=null&&fix.hasAccuracy()&&fix.getAccuracy()<=80&&fix.getAccuracy()>=0&&
            SystemClock.elapsedRealtimeNanos()-fix.getElapsedRealtimeNanos()<30_000_000_000L;
    }
    @Override public void onLocationChanged(Location location){
        if(fix!=null&&location.getElapsedRealtimeNanos()<fix.getElapsedRealtimeNanos())return;
        if(fix!=null&&usable()&&location.hasAccuracy()&&location.getAccuracy()>80)return;
        if(fix!=null&&usable()&&location.hasAccuracy()&&location.getAccuracy()>fix.getAccuracy()*2&&location.getElapsedRealtimeNanos()-fix.getElapsedRealtimeNanos()<5_000_000_000L)return;
        fix=location;draw();updateGPS();
        if(!centered&&usable()&&map!=null&&style!=null)locate();
        if(navigating&&usable()&&map!=null){
            map.animateCamera(CameraUpdateFactory.newLatLng(new LatLng(fix.getLatitude(),fix.getLongitude())),350);
            updateProgress();
        }
    }
    @Override public void onProviderEnabled(String provider){}
    @Override public void onProviderDisabled(String provider){updateGPS();}
    @Override public void onStatusChanged(String p,int status,Bundle b){}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] grants){super.onRequestPermissionsResult(r,p,grants);if(r==4&&foreground)startGPS();}
    private void updateGPS(){
        if(!hasLocation())gps.setText("Izin GPS belum diberikan • ketuk GPS saya");
        else if(usable())gps.setText("GPS aktif • akurasi ±"+Math.round(fix.getAccuracy())+" m");
        else gps.setText("GPS belum akurat • aktifkan lokasi dan berada di area terbuka");
        updateButtons();
    }
    private final Runnable tick=new Runnable(){public void run(){
        if(destroyed)return;updateGPS();
        if(navigating&&!usable())detail.setText("Sinyal GPS lemah atau sudah lama. Menunggu posisi terbaru.");
        clock.postDelayed(this,3000);
    }};
    private void locate(){
        if(!hasLocation()){requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},4);return;}
        if(!usable()){toast("Menunggu posisi GPS yang akurat");startGPS();return;}
        if(map!=null){centered=true;map.animateCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(fix.getLatitude(),fix.getLongitude()),16));}
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void search(){
        String q=search.getText().toString().trim();if(q.length()<3){toast("Masukkan minimal 3 karakter");return;}
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);search.clearFocus();
        int token=++generation;busy=true;updateButtons();detail.setText("Mencari tempat…");
        String endpoint=prefs.getString("search",Network.DEFAULT_SEARCH);
        worker.submit(()->{
            try{
                List<Network.Place> places=Network.search(endpoint,q);
                runOnUiThread(()->{if(!valid(token))return;busy=false;updateButtons();detail.setText(route==null?"Pilih tujuan untuk menghitung rute.":summary());
                    if(places.isEmpty()){toast("Tempat tidak ditemukan");return;}
                    String[] names=places.stream().map(p->p.name).toArray(String[]::new);
                    new AlertDialog.Builder(this).setTitle("Hasil pencarian").setItems(names,(dialog,i)->choose(places.get(i))).setNegativeButton("Tutup",null).show();
                });
            }catch(Exception e){fail(token,"Pencarian gagal. Periksa internet atau layanan pencarian.");}
        });
    }
    private boolean valid(int token){return !destroyed&&foreground&&token==generation;}
    private void fail(int token,String s){runOnUiThread(()->{if(!valid(token))return;busy=false;detail.setText(s);updateButtons();});}
    private void choose(Network.Place place){
        resetRoute();destination=place;title.setText(place.name);detail.setText("Ketuk Hitung rute dari GPS terkini.");
        draw();updateButtons();if(map!=null)map.animateCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(place.point.lat,place.point.lon),15));
    }
    private void resetRoute(){generation++;busy=false;stopNav();route=null;progress=0;draw();updateButtons();}
    private void calculate(boolean resume){
        if(destination==null){toast("Pilih tujuan terlebih dahulu");return;}
        if(!usable()){toast("Menunggu GPS akurat");return;}
        resetRoute();final int token=++generation;busy=true;detail.setText("Menghitung rute jalan umum…");updateButtons();
        final Network.Place dest=destination;final boolean walking=walk.isChecked();
        final RouteGeometry.Point origin=new RouteGeometry.Point(fix.getLatitude(),fix.getLongitude());
        final String endpoint=prefs.getString("route",Network.DEFAULT_ROUTE);
        worker.submit(()->{
            try{
                Network.Route result=Network.route(endpoint,origin,dest.point,walking);
                runOnUiThread(()->{if(!valid(token))return;busy=false;route=result;draw();
                    title.setText(dest.name);detail.setText(summary());updateButtons();fitRoute();if(resume)toggleNavigation();});
            }catch(Exception e){fail(token,"Rute tidak tersedia. Periksa internet, GPS, tujuan, atau coba moda lain.");}
        });
    }
    private String summary(){
        return String.format(new Locale("id","ID"),"%.1f km • %d menit • %s",route.km,Math.max(1,(int)Math.ceil(route.seconds/60)),walk.isChecked()?"Jalan kaki":"Mobil");
    }
    private void fitRoute(){
        if(map==null||route==null)return;
        LatLngBounds.Builder bounds=new LatLngBounds.Builder();for(RouteGeometry.Point p:route.points)bounds.include(new LatLng(p.lat,p.lon));
        try{map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(),dp(38)));}catch(RuntimeException ignored){}
    }
    private void toggleNavigation(){
        if(navigating){stopNav();detail.setText(route==null?"Hitung rute.":summary());updateButtons();return;}
        if(route==null||!usable()){toast("Hitung rute dan pastikan GPS akurat");return;}
        navigating=true;progress=0;offCount=0;spoken=-1;lastMatchTime=SystemClock.elapsedRealtime();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);recordHistory();locate();updateProgress();updateButtons();
    }
    private void stopNav(){navigating=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);if(tts!=null)tts.stop();}
    private void updateProgress(){
        if(route==null||!usable()||!navigating)return;
        RouteGeometry.Point pos=new RouteGeometry.Point(fix.getLatitude(),fix.getLongitude());
        long now=SystemClock.elapsedRealtime();
        double allowed=Math.max(140,Math.min(1200,(now-lastMatchTime)/1000.0*45+90));
        RouteGeometry.Match m=RouteGeometry.match(route.points,route.lengths,pos,progress,allowed);
        lastMatchTime=now;
        if(m.offRoute>Math.max(65,fix.getAccuracy()*1.6)){
            if(++offCount>=3){detail.setText("Di luar rute atau GPS tidak pasti. Ketuk Hitung ulang.");}
            else detail.setText("Memeriksa posisi pada rute…");return;
        }
        offCount=0;progress=m.meters;
        double remaining=Math.max(0,route.lengths[route.lengths.length-1]-progress);
        if(remaining<25&&RouteGeometry.distance(pos,destination.point)<50){
            stopNav();detail.setText("Anda tiba di sekitar tujuan.");updateButtons();return;
        }
        int i=0;while(i+1<route.steps.size()&&route.lengths[route.steps.get(i+1).index]<=progress+12)i++;
        int next=Math.min(i+1,route.steps.size()-1);Network.Step step=route.steps.get(next);
        double until=Math.max(0,route.lengths[step.index]-progress);
        detail.setText("Dalam "+distance(until)+" — "+step.instruction+"\nSisa "+distance(remaining));
        if(voice&&voiceReady&&tts!=null&&until<150&&spoken!=next){
            spoken=next;tts.speak(step.instruction,TextToSpeech.QUEUE_FLUSH,null,"step-"+next);
        }
    }
    private String distance(double m){return m>=1000?String.format(new Locale("id","ID"),"%.1f km",m/1000):Math.round(m)+" m";}
    private void updateButtons(){
        if(routeButton==null)return;
        routeButton.setEnabled(!busy&&destination!=null&&usable());routeButton.setText(navigating?"Hitung ulang":"Hitung rute");
        routeButton.setOnClickListener(v->calculate(navigating));
        saveButton.setEnabled(destination!=null&&!busy);
        stepsButton.setEnabled(route!=null&&!busy);navButton.setEnabled(navigating||(route!=null&&usable()&&!busy));
        navButton.setText(navigating?"Akhiri navigasi":"Mulai navigasi");
    }
    private void showSteps(){
        if(route==null)return;
        String[] rows=new String[route.steps.size()];
        for(int i=0;i<rows.length;i++){Network.Step s=route.steps.get(i);rows[i]=s.instruction+" • "+distance(s.length);}
        new AlertDialog.Builder(this).setTitle("Petunjuk rute").setItems(rows,(d,i)->{}).setPositiveButton("Tutup",null).show();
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
    private void saveDestination(){
        if(destination==null)return;Network.Place p=destination;
        new AlertDialog.Builder(this).setTitle("Simpan tujuan").setItems(new String[]{"Jadikan Rumah","Jadikan Kantor","Tambah / hapus favorit"},(d,i)->{
            try{
                if(i==0||i==1)prefs.edit().putString(i==0?"home":"work",p.json().toString()).apply();
                else{List<Network.Place> a=list("favorites");boolean removed=a.removeIf(x->x.same(p));if(!removed)a.add(0,p);writeList("favorites",a);}
                toast("Tujuan tersimpan diperbarui");
            }catch(JSONException ignored){}
        }).setNegativeButton("Batal",null).show();
    }
    private void savedPlaces(){
        List<Network.Place> places=new ArrayList<>();List<String> labels=new ArrayList<>();
        for(String key:new String[]{"home","work"}){Network.Place p=stored(key);if(p!=null){places.add(p);labels.add((key.equals("home")?"Rumah • ":"Kantor • ")+p.name);}}
        for(Network.Place p:list("favorites")){places.add(p);labels.add("★ "+p.name);}
        for(Network.Place p:list("history")){places.add(p);labels.add("Riwayat • "+p.name);}
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("Tujuan tersimpan").setNegativeButton("Tutup",null).setNeutralButton("Kelola data",(d,i)->settings());
        if(labels.isEmpty())b.setMessage("Belum ada tujuan. Cari tempat lalu ketuk Simpan.");
        else b.setItems(labels.toArray(new String[0]),(d,i)->choose(places.get(i)));
        b.show();
    }
    private void settings(){
        LinearLayout form=column();form.setPadding(dp(18),0,dp(18),0);
        addSettingsControls(form);
        new AlertDialog.Builder(this).setTitle("Pengaturan GeoAR").setView(form).setPositiveButton("Tutup",null).show();
    }
    private void addSettingsControls(LinearLayout form){
        CheckBox history=new CheckBox(this);history.setText("Simpan 10 tujuan navigasi terakhir");history.setChecked(prefs.getBoolean("historyEnabled",false));
        history.setOnCheckedChangeListener((v,on)->{android.content.SharedPreferences.Editor e=prefs.edit().putBoolean("historyEnabled",on);if(!on)e.remove("history");e.apply();});form.addView(history);
        form.addView(button("Hapus Rumah, Kantor, favorit & riwayat",false,()->new AlertDialog.Builder(this).setMessage("Hapus semua tujuan tersimpan?")
                .setPositiveButton("Hapus",(d,i)->prefs.edit().remove("home").remove("work").remove("favorites").remove("history").apply()).setNegativeButton("Batal",null).show()));
        form.addView(button("Server pencarian & rute",false,this::serviceSettings));
        form.addView(text("Peta dan rute memerlukan internet. Kata pencarian dikirim ke server pencarian; koordinat awal dan tujuan dikirim ke server rute saat diminta. Data favorit tersimpan di perangkat. Navigasi beta hanya saat aplikasi terbuka. Ikuti rambu dan kondisi jalan.",13,INK,false));
    }
    private void serviceSettings(){
        LinearLayout f=column();f.setPadding(dp(16),0,dp(16),0);
        EditText s=new EditText(this);s.setSingleLine(true);s.setText(prefs.getString("search",Network.DEFAULT_SEARCH));
        EditText r=new EditText(this);r.setSingleLine(true);r.setText(prefs.getString("route",Network.DEFAULT_ROUTE));
        f.addView(text("Nominatim (HTTPS)",13,INK,true));f.addView(s);f.addView(text("Valhalla (HTTPS)",13,INK,true));f.addView(r);
        new AlertDialog.Builder(this).setTitle("Server").setView(f).setNegativeButton("Batal",null)
            .setNeutralButton("Default",(d,i)->prefs.edit().remove("search").remove("route").apply())
            .setPositiveButton("Simpan",(d,i)->{
                String a=s.getText().toString().trim(),b=r.getText().toString().trim();
                if(!a.startsWith("https://")||!b.startsWith("https://")){toast("Server harus menggunakan HTTPS");return;}
                prefs.edit().putString("search",a).putString("route",b).apply();
            }).show();
    }
    @Override protected void onStart(){super.onStart();mapView.onStart();}
    @Override protected void onResume(){super.onResume();foreground=true;mapView.onResume();startGPS();}
    @Override protected void onPause(){foreground=false;generation++;busy=false;stopNav();updateButtons();locationManager.removeUpdates(this);mapView.onPause();super.onPause();}
    @Override protected void onStop(){mapView.onStop();super.onStop();}
    @Override public void onLowMemory(){super.onLowMemory();mapView.onLowMemory();}
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);mapView.onSaveInstanceState(b);}
    @Override protected void onDestroy(){destroyed=true;clock.removeCallbacks(tick);worker.shutdownNow();if(tts!=null){tts.stop();tts.shutdown();}mapView.onDestroy();super.onDestroy();}
}
