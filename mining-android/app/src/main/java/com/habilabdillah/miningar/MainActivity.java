package com.habilabdillah.miningar;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.content.res.Configuration;
import android.text.TextWatcher;
import android.text.Editable;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    static final int NAVY=0xff10151d,GRAPHITE=0xff242d38,WHITE=0xffeaf4f2,MINT=0xff52ffc0,AMBER=0xffffce74;
    static final int DXF=21,ROUTE=22,PERMISSIONS=23,MAX_BYTES=20*1024*1024;
    final ExecutorService executor=Executors.newSingleThreadExecutor();
    final Map<String,Design> datasets=new LinkedHashMap<>();
    Design design,routes;Utm.Crs crs;Set<String> visible=new HashSet<>();String name="",routeName="";boolean sample=false,busy=false;
    LinearLayout root,controls;PlanView plan;TextView meta,crsLabel,message;Button layers,ar,route,filterBtn,modeBtn,panBtn;ArPreview preview;CorePreview corePreview;double pendingRl;ManualPose pendingManual;ControlAlignment pendingControl;boolean installPending;
    Geometry.Window window=Geometry.Window.ALL;boolean orbit=false,panMode=false;
    int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle b){super.onCreate(b);showPlan();}
    TextView txt(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    Button button(String label,Runnable r){
        Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(13);b.setTextColor(MINT);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        GradientDrawable g=new GradientDrawable();g.setColor(GRAPHITE);g.setCornerRadius(dp(10));b.setBackground(g);b.setOnClickListener(v->r.run());return b;
    }
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    void addButton(LinearLayout row,Button b){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);p.setMargins(dp(3),dp(3),dp(3),dp(3));row.addView(b,p);}
    void showPlan(){
        if(preview!=null){preview.stop();preview=null;}
        if(corePreview!=null){corePreview.stop();corePreview=null;}
        root=new LinearLayout(this);root.setBackgroundColor(NAVY);root.setPadding(dp(10),dp(8),dp(10),dp(8));
        Configuration config=getResources().getConfiguration();
        boolean wide=config.orientation==Configuration.ORIENTATION_LANDSCAPE&&config.screenWidthDp>=600;
        root.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);setContentView(root);
        controls=new LinearLayout(this);controls.setOrientation(LinearLayout.VERTICAL);
        if(wide){
            ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(controls);
            root.addView(scroll,new LinearLayout.LayoutParams(dp(Math.min(320,config.screenWidthDp/2-30)),-1));
        }else root.addView(controls,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout heading=row();heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand=txt("Mining.AR",26,MINT,true);heading.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        Button check=button("Perangkat",this::showDevice);heading.addView(check,new LinearLayout.LayoutParams(dp(110),dp(44)));
        controls.addView(heading);controls.addView(txt("DESIGN VIEWER  /  2.0.0 ALPHA.4",11,WHITE,true));
        crsLabel=txt("",13,WHITE,true);crsLabel.setPadding(dp(4),dp(6),dp(4),dp(2));controls.addView(crsLabel);
        LinearLayout a=row();addButton(a,button("Pilih zona UTM",this::chooseCrs));addButton(a,button("Impor DXF / STR",()->pick(DXF)));controls.addView(a);
        LinearLayout b=row();route=button("Impor GeoJSON",()->pick(ROUTE));addButton(b,route);addButton(b,button("Contoh sintetis",this::loadExample));controls.addView(b);
        meta=txt("",12,WHITE,false);meta.setPadding(dp(4),dp(4),dp(4),dp(4));controls.addView(meta);
        LinearLayout viewRow=row();
        modeBtn=button("3D",()->{orbit=!orbit;panMode=false;plan.setOrbit(orbit);refresh();});addButton(viewRow,modeBtn);
        filterBtn=button("Filter RL",this::chooseElevation);addButton(viewRow,filterBtn);
        layers=button("Lapisan",this::chooseLayers);addButton(viewRow,layers);controls.addView(viewRow);
        LinearLayout viewport=new LinearLayout(this);viewport.setOrientation(LinearLayout.VERTICAL);
        root.addView(viewport,wide?new LinearLayout.LayoutParams(0,-1,1):new LinearLayout.LayoutParams(-1,0,1));
        plan=new PlanView(this);viewport.addView(plan,new LinearLayout.LayoutParams(-1,0,1));plan.setData(design,routes,visible,window);plan.setOrbit(orbit);plan.panMode=panMode;
        LinearLayout actions=row();panBtn=button("Geser",()->{panMode=!panMode;plan.panMode=panMode;refresh();});addButton(actions,panBtn);
        addButton(actions,button("Fit",()->plan.fit()));ar=button("AR pratinjau",this::requestAr);addButton(actions,ar);viewport.addView(actions);
        LinearLayout footer=row();footer.setGravity(Gravity.CENTER_VERTICAL);
        message=txt("",11,AMBER,false);message.setPadding(dp(4),dp(2),dp(4),dp(2));footer.addView(message,new LinearLayout.LayoutParams(0,-2,1));
        Button clear=button("Hapus desain",this::clearDesign);footer.addView(clear,new LinearLayout.LayoutParams(dp(108),dp(44)));viewport.addView(footer);
        refresh();
    }
    void showDevice(){
        String core;
        try{com.google.ar.core.ArCoreApk.Availability a=com.google.ar.core.ArCoreApk.getInstance().checkAvailability(this);core=a.isSupported()?"didukung (instalasi/izin diperiksa saat dibuka)":a.isTransient()?"sedang diperiksa":"belum terkonfirmasi ("+a.name()+")";}
        catch(Exception|LinkageError e){core="tidak tersedia";}
        report("Kompatibilitas perangkat",new DeviceProfile(this).report()+"\nARCore: "+core);
    }
    void refresh(){
        crsLabel.setText(crs==null?"Zona UTM belum dipilih":crs.title());
        String m=design==null?"Belum ada desain":(sample?"CONTOH SINTETIS":name)+" · "+design.lines.size()+" string · "+design.vertices+" vertex\n"+
            String.format(Locale.US,"RL %.2f – %.2f m · %d/%d layer",design.minZ,design.maxZ,visible.size(),design.layers().size())+(design.skipped>0?" · "+design.skipped+" entitas dilewati":"");
        if(design!=null&&!window.all())m+=String.format(Locale.US,"\nFilter %.2f–%.2f m · %d segmen",window.min,window.max,plan.geometry.visibleCount(visible));
        if(routes!=null)m+="\nRute: "+routes.lines.size()+" garis (2D)"+(routes.skipped>0?" · "+routes.skipped+" dilewati":"");
        meta.setText(m);ar.setEnabled(!busy&&design!=null&&!sample&&crs!=null&&design.utmBounds()&&design.skipped==0&&plan.geometry.visibleCount(visible)>0);
        filterBtn.setEnabled(!busy&&design!=null);layers.setEnabled(!busy&&design!=null);route.setEnabled(!busy&&crs!=null&&!sample);
        modeBtn.setText(orbit?"2D":"3D");panBtn.setEnabled(orbit);panBtn.setText(panMode?"Orbit":"Geser");
        message.setText(busy?"Membaca file…":sample?"Data sintetis · AR lapangan mati.":design==null?"DXF ASCII / STR biner. DWG belum didukung.":design.skipped>0?"Impor sebagian · AR mati.":!design.utmBounds()?"Koordinat di luar rentang UTM.":orbit?"Model string 3D · tanpa permukaan TIN.": "Denah lokal · AR bukan survei.");
    }
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);showPlan();}
    EditText number(String hint,Double initial){
        EditText e=new EditText(this);e.setTextSize(14);e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);e.setSingleLine(true);e.setHint(hint);
        if(initial!=null)e.setText(Double.toString(initial));return e;
    }
    double value(EditText e){return Double.parseDouble(e.getText().toString().trim());}
    void chooseElevation(){
        if(design==null||busy)return;
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(20),0,dp(20),0);
        EditText low=number("RL minimum (m)",window.all()?design.minZ:window.min),high=number("RL maksimum (m)",window.all()?design.maxZ:window.max);
        content.addView(low);content.addView(high);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Filter elevasi RL").setMessage("Segmen yang melintasi batas dipotong pada nilai RL; file asli tidak berubah. GeoJSON 2D tidak difilter.").setView(content)
            .setNegativeButton("Batal",null).setNeutralButton("Semua RL",(x,y)->{window=Geometry.Window.ALL;plan.setWindow(window);refresh();}).setPositiveButton("Terapkan",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{window=Geometry.Window.finite(value(low),value(high));plan.setWindow(window);refresh();d.dismiss();}catch(IllegalArgumentException err){high.setError("RL minimum ≤ maksimum, angka valid");}
        }));d.show();
    }
    void chooseCrs(){
        if(busy)return;
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(24),dp(8),dp(24),0);
        EditText z=new EditText(this);z.setInputType(InputType.TYPE_CLASS_NUMBER);z.setHint("Zona 1–60");if(crs!=null)z.setText(""+crs.zone);content.addView(z);
        RadioGroup rg=new RadioGroup(this);rg.setOrientation(RadioGroup.VERTICAL);RadioButton n=new RadioButton(this);n.setId(View.generateViewId());n.setText("Utara (N)");rg.addView(n);RadioButton s=new RadioButton(this);s.setId(View.generateViewId());s.setText("Selatan (S)");rg.addView(s);if(crs!=null)rg.check(crs.south?s.getId():n.getId());content.addView(rg);
        CheckBox ack=new CheckBox(this);ack.setText("Datum horizontal WGS84, satuan meter. Z mengikuti datum vertikal desain.");content.addView(ack);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Sistem koordinat desain").setView(content).setNegativeButton("Batal",null).setPositiveButton("Gunakan",null).create();
        dialog.setOnShowListener(x->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                if(!ack.isChecked()||rg.getCheckedRadioButtonId()==-1)throw new IllegalArgumentException("Konfirmasi datum dan hemisfer");
                Utm.Crs next=new Utm.Crs(Integer.parseInt(z.getText().toString().trim()),rg.getCheckedRadioButtonId()==s.getId());
                if(sample||crs==null||next.epsg()!=crs.epsg()){datasets.clear();design=null;routes=null;visible.clear();name=routeName="";sample=false;window=Geometry.Window.ALL;}
                crs=next;plan.setData(design,routes,visible,window);refresh();dialog.dismiss();
            }catch(IllegalArgumentException e){z.setError("Masukkan zona 1–60, hemisfer dan konfirmasi datum");}
        }));dialog.show();
    }
    void pick(int request){
        if(busy)return;if(crs==null||sample){toast("Pilih zona UTM desain terlebih dahulu");chooseCrs();return;}
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");if(request==DXF)i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);try{startActivityForResult(i,request);}catch(ActivityNotFoundException e){toast("Pemilih file tidak tersedia");}
    }
    String filename(Uri uri){
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())return c.getString(0);}catch(Exception ignored){}
        return "File";
    }
    byte[] readBytes(Uri u)throws IOException{
        try(InputStream in=getContentResolver().openInputStream(u);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            if(in==null)throw new IOException("File tidak dapat dibuka");byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1){if(out.size()+n>MAX_BYTES)throw new IOException("Maksimum file 20 MiB");out.write(buf,0,n);}return out.toByteArray();
        }
    }
    void clearDesign(){
        if(busy||design==null)return;
        new AlertDialog.Builder(this).setTitle("Hapus semua desain?").setMessage("File asli tidak dihapus.").setNegativeButton("Batal",null).setPositiveButton("Hapus",(d,w)->{
            datasets.clear();design=null;visible.clear();name="";window=Geometry.Window.ALL;if(sample)crs=null;sample=false;plan.setData(null,routes,visible,window);refresh();
        }).show();
    }
    @Override public void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||(request!=DXF&&request!=ROUTE)||busy)return;
        List<Uri> uris=new ArrayList<>();
        if(request==DXF&&data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount();i++)uris.add(data.getClipData().getItemAt(i).getUri());}
        else if(data.getData()!=null)uris.add(data.getData());
        if(uris.isEmpty())return;
        if(uris.size()>32){toast("Maksimum 32 file per impor");return;}
        Utm.Crs selected=crs;
        Map<String,Design> previous=new LinkedHashMap<>(datasets);
        Set<String> oldLayers=design==null?Collections.emptySet():design.layers();
        busy=true;refresh();executor.execute(()->{
            if(request==ROUTE){
                try{Uri u=uris.get(0);String file=filename(u);Design loaded=GeoRoutes.read(new String(readBytes(u),StandardCharsets.UTF_8),selected);
                    runOnUiThread(()->{if(isDestroyed())return;busy=false;routes=loaded;routeName=file;plan.setData(design,routes,visible,window);refresh();});
                }catch(Exception ex){runOnUiThread(()->{if(isDestroyed())return;busy=false;refresh();report("Impor gagal",ex.getMessage());});}
                return;
            }
            List<String> errors=new ArrayList<>();int accepted=0;
            for(Uri u:uris){
                String file=filename(u);String ext=file.toLowerCase(Locale.ROOT);
                try{
                    if(!ext.endsWith(".str")&&!ext.endsWith(".dxf"))throw new IOException("Pilih DXF ASCII atau STR biner; DWG perlu konversi");
                    byte[] bytes=readBytes(u);
                    Design loaded=ext.endsWith(".str")?StrReader.read(bytes):DxfReader.read(new StringReader(new String(bytes,StandardCharsets.UTF_8)));
                    if(previous.containsKey(file))throw new IOException("Nama file sudah dimuat; hapus desain dahulu untuk mengganti");
                    Map<String,Design> candidate=new LinkedHashMap<>(previous);candidate.put(file,loaded);
                    ProjectDesign.merge(candidate);previous.put(file,loaded);accepted++;
                }catch(Exception ex){errors.add(file+": "+ex.getMessage());}
            }
            final Design combined=previous.isEmpty()?null:ProjectDesign.merge(previous);
            final int ok=accepted;
            runOnUiThread(()->{
                if(isDestroyed())return;busy=false;
                if(ok>0){datasets.clear();datasets.putAll(previous);design=combined;sample=false;name=datasets.size()+" file desain";
                    visible.retainAll(design.layers());for(String layer:design.layers())if(!oldLayers.contains(layer))visible.add(layer);
                    plan.setData(design,routes,visible,window);
                }
                refresh();if(!errors.isEmpty())report(ok+" file ditambahkan · "+errors.size()+" gagal",android.text.TextUtils.join("\n",errors));
            });
        });
    }
    void report(String title,String text){new AlertDialog.Builder(this).setTitle(title).setMessage(text==null?"Format file tidak didukung":text).setPositiveButton("Tutup",null).show();}
    void loadExample(){
        if(busy)return;datasets.clear();crs=new Utm.Crs(50,true);sample=true;routes=null;window=Geometry.Window.ALL;name="Pit sintetis";List<Design.StringLine> d=new ArrayList<>();
        for(int j=0;j<5;j++){
            List<Design.Vertex> p=new ArrayList<>();double r=110-j*16;
            for(int i=0;i<18;i++){double a=2*Math.PI*i/18;double f=1+.12*Math.sin(a*3);p.add(new Design.Vertex(500000+r*f*Math.cos(a),9100000+.72*r*f*Math.sin(a),130-j*10));}
            d.add(new Design.StringLine(j%2==0?"CREST":"TOE",p,true));
        }design=new Design(d,0,6);visible=new HashSet<>(design.layers());plan.setData(design,null,visible,window);refresh();
    }
    void chooseLayers(){
        if(design==null)return;
        Set<String> all=design.layers();Set<String> draft=new HashSet<>(visible);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(4),dp(16),0);
        EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Cari file / layer");search.setTextSize(14);body.addView(search);
        LinearLayout buttons=row();body.addView(buttons);
        ScrollView scroll=new ScrollView(this);LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);scroll.addView(list);body.addView(scroll,new LinearLayout.LayoutParams(-1,dp(270)));
        Runnable build=()->{
            list.removeAllViews();String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);
            Map<String,List<String>> groups=new LinkedHashMap<>();
            for(String l:all)if(l.toLowerCase(Locale.ROOT).contains(q)){
                int slash=l.indexOf(" / ");String file=slash>=0?l.substring(0,slash):"Desain";
                groups.computeIfAbsent(file,k->new ArrayList<>()).add(l);
            }
            for(Map.Entry<String,List<String>> g:groups.entrySet()){
                CheckBox head=new CheckBox(this);head.setText(g.getKey());head.setTextColor(MINT);head.setTextSize(13);head.setChecked(draft.containsAll(g.getValue()));list.addView(head);
                List<CheckBox> checks=new ArrayList<>();
                for(String l:g.getValue()){
                    CheckBox box=new CheckBox(this);int slash=l.indexOf(" / ");box.setText(slash<0?l:l.substring(slash+3));box.setPadding(dp(16),0,0,0);box.setTextSize(13);box.setChecked(draft.contains(l));
                    box.setOnCheckedChangeListener((v,on)->{if(on)draft.add(l);else draft.remove(l);head.setChecked(draft.containsAll(g.getValue()));});
                    checks.add(box);list.addView(box);
                }
                head.setOnClickListener(w->{boolean enable=head.isChecked();for(CheckBox box:checks)box.setChecked(enable);});
            }
            if(groups.isEmpty())list.addView(txt("Tidak ada layer yang cocok",13,WHITE,false));
        };
        addButton(buttons,button("Pilih semua",()->{draft.addAll(all);build.run();}));addButton(buttons,button("Sembunyikan",()->{draft.clear();build.run();}));
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){build.run();}public void afterTextChanged(Editable e){}});
        build.run();
        new AlertDialog.Builder(this).setTitle("Layer desain").setView(body).setNegativeButton("Batal",null).setPositiveButton("Terapkan",(d,w)->{
            visible.clear();visible.addAll(draft);plan.invalidate();refresh();
        }).show();
    }
    void requestAr(){
        if(!ar.isEnabled())return;
        DeviceProfile profile=new DeviceProfile(this);
        if(!profile.rear){report("Kamera tidak tersedia","Gunakan 2D/3D tanpa kamera.");return;}
        new AlertDialog.Builder(this).setTitle("Mode tampilan kamera")
            .setItems(new String[]{"ARCore · 2 titik kontrol lokal","GNSS + orientasi · pratinjau sensor","Simulasi manual · tanpa GPS / kompas"},(d,w)->{if(w==0)controlDialog();else if(w==1)sensorDialog();else manualDialog();})
            .setNegativeButton("Batal",null).show();
    }
    void controlDialog(){
        try{
            com.google.ar.core.ArCoreApk.Availability capability=com.google.ar.core.ArCoreApk.getInstance().checkAvailability(this);
            if(!capability.isSupported()){report("ARCore belum tersedia",capability.isTransient()?"Pemeriksaan perangkat berlangsung. Coba buka kembali.":"Perangkat/layanan belum mendukung ARCore. Gunakan viewer atau simulasi kamera manual.");return;}
        }catch(Exception|LinkageError e){report("ARCore tidak tersedia","Gunakan viewer atau simulasi kamera manual.");return;}
        pendingManual=null;pendingControl=null;
        ScrollView scroll=new ScrollView(this);LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(18),0,dp(18),0);scroll.addView(panel);
        EditText ae=number("A — Easting",null),an=number("A — Northing",null),az=number("A — RL",null),be=number("B — Easting",null),bn=number("B — Northing",null),bz=number("B — RL",null);
        for(EditText e:new EditText[]{ae,an,az,be,bn,bz})panel.addView(e);
        CheckBox ack=new CheckBox(this);ack.setText("A dan B adalah titik fisik yang diketahui pada CRS/RL desain. Saya berada di area aman. Pratinjau bukan survei.");panel.addView(ack);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Kalibrasi ARCore A/B")
            .setMessage("Masukkan dua koordinat kontrol pada permukaan yang terlihat. Jarak horizontal 2–8 m. Setelah kamera terbuka tekan titik fisik A lalu B. Tidak perlu GPS atau kompas.").setView(scroll)
            .setNegativeButton("Batal",null).setPositiveButton("Buka",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                Design.Vertex a=new Design.Vertex(value(ae),value(an),value(az)),b=new Design.Vertex(value(be),value(bn),value(bz));
                if(a.e<100000||a.e>900000||b.e<100000||b.e>900000||a.n<0||a.n>10000000||b.n<0||b.n>10000000||Math.abs(a.z)>10000||Math.abs(b.z)>10000)throw new IllegalArgumentException("Periksa koordinat UTM dan RL");
                ControlAlignment c=new ControlAlignment(a,b);if(!c.near(design))throw new IllegalArgumentException("Titik A harus dekat desain");
                if(!ack.isChecked())throw new IllegalArgumentException("Konfirmasi kontrol diperlukan");
                pendingControl=c;d.dismiss();askPermission();
            }catch(IllegalArgumentException e){bz.setError(e.getMessage()==null?"Koordinat tidak valid":e.getMessage());}
        }));d.show();
    }
    void openCore(boolean userRequested){
        if(pendingControl==null||design==null||sample||corePreview!=null)return;
        com.google.ar.core.Session session=null;
        try{
            com.google.ar.core.ArCoreApk.InstallStatus status=com.google.ar.core.ArCoreApk.getInstance().requestInstall(this,userRequested);
            if(status==com.google.ar.core.ArCoreApk.InstallStatus.INSTALL_REQUESTED){installPending=true;return;}
            installPending=false;session=new com.google.ar.core.Session(this);
            com.google.ar.core.Config cfg=session.getConfig();cfg.setPlaneFindingMode(com.google.ar.core.Config.PlaneFindingMode.HORIZONTAL);cfg.setFocusMode(com.google.ar.core.Config.FocusMode.AUTO);session.configure(cfg);
            corePreview=new CorePreview(this,session,pendingControl,design,visible,window,this::showPlan);setContentView(corePreview);
            if(!corePreview.start())throw new IllegalStateException("Kamera/sesi ARCore gagal");
        }catch(Exception|LinkageError e){
            installPending=false;
            if(corePreview!=null)showPlan();else if(session!=null)try{session.close();}catch(RuntimeException ignored){}
            report("ARCore tidak dapat dibuka","Periksa Google Play Services for AR dan dukungan perangkat. Viewer dan simulasi manual tetap tersedia.");
        }
    }
    void manualDialog(){
        pendingControl=null;
        ScrollView scroll=new ScrollView(this);
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(20),0,dp(20),0);scroll.addView(content);
        EditText e=number("Easting kamera (m)",null),n=number("Northing kamera (m)",null),z=number("RL kamera (m)",null),
            h=number("Azimut grid, utara=0°",null),p=number("Tilt: 0° datar, + ke atas",0d);
        for(EditText field:new EditText[]{e,n,z,h,p})content.addView(field);
        CheckBox check=new CheckBox(this);check.setText("Ini simulasi pose input, bukan posisi terukur. Saya tidak akan menggunakannya sebagai panduan kerja.");content.addView(check);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Simulasi kamera manual").setMessage("Untuk perangkat tanpa GPS / kompas / ARCore. Masukkan koordinat, RL, dan orientasi kamera secara manual. Overlay tidak akan mengikuti posisi aktual.").setView(scroll)
            .setNegativeButton("Batal",null).setPositiveButton("Buka",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                ManualPose pose=new ManualPose(value(e),value(n),value(z),value(h),value(p));
                if(!pose.near(design))throw new IllegalArgumentException("Pose di luar area desain ±120 m");
                if(!check.isChecked())throw new IllegalArgumentException("Konfirmasi simulasi diperlukan");
                pendingManual=pose;pendingRl=pose.rl;d.dismiss();askPermission();
            }catch(IllegalArgumentException err){p.setError(err.getMessage()==null?"Input tidak valid":err.getMessage());}
        }));d.show();
    }
    void sensorDialog(){
        if(!new DeviceProfile(this).sensorMode()){report("Sensor terbatas","Pratinjau GNSS memerlukan kamera belakang, GNSS dan rotation vector. Gunakan simulasi manual atau model 3D.");return;}
        pendingManual=null;pendingControl=null;
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(20),0,dp(20),0);
        EditText e=new EditText(this);e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);e.setSingleLine(true);e.setHint("RL kamera (meter)");content.addView(e);
        CheckBox check=new CheckBox(this);check.setText("Saya berada di titik aman; RL kamera sesuai datum Z desain. Ini bukan panduan kerja/survei.");content.addView(check);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Kalibrasi pratinjau").setMessage("Masukkan RL kamera, bukan altitude GPS. Tetap di titik tersebut selama melihat desain.").setView(content).setNegativeButton("Batal",null).setPositiveButton("Buka",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{pendingRl=Double.parseDouble(e.getText().toString());if(!Double.isFinite(pendingRl)||Math.abs(pendingRl)>10000||!check.isChecked())throw new IllegalArgumentException();d.dismiss();askPermission();}catch(IllegalArgumentException err){e.setError("RL dalam meter dan konfirmasi diperlukan");}
        }));d.show();
    }
    void askPermission(){
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED||(pendingManual==null&&pendingControl==null&&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)){
            requestPermissions((pendingManual!=null||pendingControl!=null)?new String[]{Manifest.permission.CAMERA}:new String[]{Manifest.permission.CAMERA,Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},PERMISSIONS);
        }else openAr();
    }
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){
        super.onRequestPermissionsResult(r,p,g);if(r==PERMISSIONS){if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED&&(pendingManual!=null||pendingControl!=null||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED))openAr();else toast("Izin kamera / lokasi yang diperlukan belum diberikan");}
    }
    void openAr(){if(design==null||sample||crs==null||preview!=null||corePreview!=null)return;if(pendingControl!=null){openCore(true);return;}preview=new ArPreview(this,design,visible,crs,pendingRl,window,pendingManual,this::showPlan);setContentView(preview);preview.start();}
    void toast(String t){Toast.makeText(this,t,Toast.LENGTH_LONG).show();}
    @Override public void onBackPressed(){if(preview!=null||corePreview!=null)showPlan();else super.onBackPressed();}
    @Override protected void onPause(){if(preview!=null)preview.stop();if(corePreview!=null)corePreview.stop();super.onPause();}
    @Override protected void onResume(){super.onResume();if(installPending){installPending=false;openCore(false);}else if((preview!=null&&!preview.running)||(corePreview!=null&&!corePreview.running))showPlan();}
    @Override protected void onDestroy(){if(preview!=null)preview.stop();if(corePreview!=null)corePreview.stop();executor.shutdownNow();super.onDestroy();}
}
