package com.habilabdillah.miningar;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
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
    LinearLayout root;PlanView plan;TextView meta,crsLabel,message;Button layers,ar,route;ArPreview preview;double pendingRl;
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
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(NAVY);root.setPadding(dp(12),dp(10),dp(12),dp(10));setContentView(root);
        root.addView(txt("Mining.AR",30,MINT,true));root.addView(txt("DESIGN VIEWER  /  2.0.0 ALPHA",11,WHITE,true));
        crsLabel=txt("",14,WHITE,true);crsLabel.setPadding(dp(4),dp(9),dp(4),dp(2));root.addView(crsLabel);
        LinearLayout a=row();addButton(a,button("Pilih zona UTM",this::chooseCrs));addButton(a,button("Impor DXF / STR",()->pick(DXF)));root.addView(a);
        LinearLayout b=row();route=button("Impor GeoJSON",()->pick(ROUTE));addButton(b,route);addButton(b,button("Contoh sintetis",this::loadExample));root.addView(b);
        LinearLayout clear=row();addButton(clear,button("Hapus desain",this::clearDesign));root.addView(clear);
        meta=txt("",13,WHITE,false);meta.setPadding(dp(4),dp(6),dp(4),dp(6));root.addView(meta);
        plan=new PlanView(this);root.addView(plan,new LinearLayout.LayoutParams(-1,0,1));plan.setData(design,routes,visible);
        LinearLayout actions=row();layers=button("Lapisan",this::chooseLayers);addButton(actions,layers);addButton(actions,button("Fit",()->plan.fit()));ar=button("AR pratinjau",this::requestAr);addButton(actions,ar);root.addView(actions);
        message=txt("",12,AMBER,false);message.setPadding(dp(4),dp(4),dp(4),dp(4));root.addView(message);
        refresh();
    }
    void refresh(){
        crsLabel.setText(crs==null?"Zona UTM belum dipilih":crs.title());
        String m=design==null?"Belum ada desain":(sample?"CONTOH SINTETIS":name)+"\n"+design.lines.size()+" string · "+design.vertices+" vertex · "+design.layers().size()+" layer\n"+String.format(Locale.US,"RL %.2f – %.2f m",design.minZ,design.maxZ)+(design.skipped>0?" · "+design.skipped+" entitas dilewati":"");
        if(routes!=null)m+="\nRute: "+routeName+" · "+routes.lines.size()+" garis (2D)"+(routes.skipped>0?" · "+routes.skipped+" dilewati":"");
        meta.setText(m);ar.setEnabled(!busy&&design!=null&&!sample&&crs!=null&&design.utmBounds()&&design.skipped==0&&!visible.isEmpty());layers.setEnabled(design!=null);route.setEnabled(!busy&&crs!=null&&!sample);
        message.setText(busy?"Membaca file…":sample?"Data sintetis. AR lapangan dinonaktifkan.":design==null?"Pilih EPSG sesuai desain. DXF ASCII / STR biner meter; DWG belum didukung.":design.skipped>0?"Impor sebagian. AR dinonaktifkan: periksa entitas yang dilewati.":!design.utmBounds()?"Koordinat di luar rentang UTM. Periksa desain.":"Denah lokal · geser/pinch. Pratinjau AR bukan pengukuran survei.");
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
                if(sample||crs==null||next.epsg()!=crs.epsg()){datasets.clear();design=null;routes=null;visible.clear();name=routeName="";sample=false;}
                crs=next;plan.setData(design,routes,visible);refresh();dialog.dismiss();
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
            datasets.clear();design=null;visible.clear();name="";if(sample)crs=null;sample=false;plan.setData(null,routes,visible);refresh();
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
                    runOnUiThread(()->{if(isDestroyed())return;busy=false;routes=loaded;routeName=file;plan.setData(design,routes,visible);refresh();});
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
                    plan.setData(design,routes,visible);
                }
                refresh();if(!errors.isEmpty())report(ok+" file ditambahkan · "+errors.size()+" gagal",android.text.TextUtils.join("\n",errors));
            });
        });
    }
    void report(String title,String text){new AlertDialog.Builder(this).setTitle(title).setMessage(text==null?"Format file tidak didukung":text).setPositiveButton("Tutup",null).show();}
    void loadExample(){
        if(busy)return;datasets.clear();crs=new Utm.Crs(50,true);sample=true;routes=null;name="Pit sintetis";List<Design.StringLine> d=new ArrayList<>();
        for(int j=0;j<5;j++){
            List<Design.Vertex> p=new ArrayList<>();double r=110-j*16;
            for(int i=0;i<18;i++){double a=2*Math.PI*i/18;double f=1+.12*Math.sin(a*3);p.add(new Design.Vertex(500000+r*f*Math.cos(a),9100000+.72*r*f*Math.sin(a),130-j*10));}
            d.add(new Design.StringLine(j%2==0?"CREST":"TOE",p,true));
        }design=new Design(d,0,6);visible=new HashSet<>(design.layers());plan.setData(design,null,visible);refresh();
    }
    void chooseLayers(){
        if(design==null)return;String[] a=design.layers().toArray(new String[0]);boolean[] checked=new boolean[a.length];for(int i=0;i<a.length;i++)checked[i]=visible.contains(a[i]);
        new AlertDialog.Builder(this).setTitle("Layer desain").setMultiChoiceItems(a,checked,(d,i,on)->{if(on)visible.add(a[i]);else visible.remove(a[i]);plan.invalidate();refresh();}).setPositiveButton("Tutup",null).show();
    }
    void requestAr(){
        if(!ar.isEnabled())return;
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(20),0,dp(20),0);
        EditText e=new EditText(this);e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);e.setSingleLine(true);e.setHint("RL kamera (meter)");content.addView(e);
        CheckBox check=new CheckBox(this);check.setText("Saya berada di titik aman; RL kamera sesuai datum Z desain. Ini bukan panduan kerja/survei.");content.addView(check);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Kalibrasi pratinjau").setMessage("Masukkan RL kamera, bukan altitude GPS. Tetap di titik tersebut selama melihat desain.").setView(content).setNegativeButton("Batal",null).setPositiveButton("Buka",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{pendingRl=Double.parseDouble(e.getText().toString());if(!Double.isFinite(pendingRl)||Math.abs(pendingRl)>10000||!check.isChecked())throw new IllegalArgumentException();d.dismiss();askPermission();}catch(IllegalArgumentException err){e.setError("RL dalam meter dan konfirmasi diperlukan");}
        }));d.show();
    }
    void askPermission(){
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.CAMERA,Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},PERMISSIONS);
        }else openAr();
    }
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){
        super.onRequestPermissionsResult(r,p,g);if(r==PERMISSIONS){if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)openAr();else toast("Kamera dan lokasi presisi diperlukan");}
    }
    void openAr(){if(design==null||sample||crs==null||preview!=null)return;preview=new ArPreview(this,design,visible,crs,pendingRl,this::showPlan);setContentView(preview);preview.start();}
    void toast(String t){Toast.makeText(this,t,Toast.LENGTH_LONG).show();}
    @Override public void onBackPressed(){if(preview!=null)showPlan();else super.onBackPressed();}
    @Override protected void onPause(){if(preview!=null)preview.stop();super.onPause();}
    @Override protected void onResume(){super.onResume();if(preview!=null&&!preview.running)showPlan();}
    @Override protected void onDestroy(){if(preview!=null)preview.stop();executor.shutdownNow();super.onDestroy();}
}
