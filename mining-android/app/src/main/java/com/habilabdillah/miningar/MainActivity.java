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
import android.content.res.ColorStateList;
import android.content.Context;
import android.text.TextUtils;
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
    MiningUi ui=new MiningUi(false);boolean light,reduceMotion,wide;String workLabel="";
    final List<DigitizedShape> measurements=new ArrayList<>();final List<DigitizedShape.Point> draft=new ArrayList<>();
    boolean drawing=false,polygon=false;LinearLayout measureBar;TextView measureMetric,measureHint;Button measureBtn,resultsBtn,undoMeasure,saveMeasure,cancelMeasure;
    LinearLayout layerPanel,contextBar,navRail,toolsRail,actionRail;ScrollView layerScroll;ProgressBar progress;TextView selectionText;Button inspectBtn,swatchBtn,hideBtn;Button mapBtn,dataBtn,settingsBtn,analysisBtn,fitBtn;TextView projectTitle;boolean layerPanelDirty=true;String panelKey="";
    static final int DXF=21,ROUTE=22,PERMISSIONS=23,RASTER=24,DEM=25,MAX_BYTES=20*1024*1024;
    final ExecutorService executor=Executors.newSingleThreadExecutor();
    final Map<String,Design> datasets=new LinkedHashMap<>();
    Design design,routes;SurfaceMesh tin,dem;int surfaceMode=0;boolean texture=true,surfaceAr=false;GeoRaster raster;boolean rasterOn=true;int rasterOpacity=75;Utm.Crs crs;SourceCoordinates source=SourceCoordinates.DEFAULT;Set<String> visible=new HashSet<>();String name="",routeName="";boolean sample=false,busy=false;
    LinearLayout root,controls;PlanView plan;TextView meta,crsLabel,message;Button layers,ar,filterBtn,modeBtn,panBtn,projectBtn,rasterBtn,surfaceBtn;ArPreview preview;CorePreview corePreview;double pendingRl;ManualPose pendingManual;ControlAlignment pendingControl;boolean installPending;
    MapLocationTracker locationTracker;boolean foreground=false;Button locateBtn;TextView locStatus;boolean locatePending;
    Geometry.Window window=Geometry.Window.ALL;boolean orbit=false,panMode=false,rlLabels=true,dirty=false;
    final Map<String,Integer> colors=new HashMap<>();ProjectStore projects;String activeProject="";
    int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);light=getPreferences(MODE_PRIVATE).getBoolean("light_theme",true);reduceMotion=getPreferences(MODE_PRIVATE).getBoolean("reduce_motion",false);applyTheme();projects=new ProjectStore(this);locationTracker=new MapLocationTracker(this,this::updateLocation);showPlan();
        String last=getPreferences(MODE_PRIVATE).getString("last_project","");
        if(!last.isEmpty())try{if(projects.exists(last))openProject(last);else remember("");}catch(IllegalArgumentException e){remember("");}
    }
    void applyTheme(){
        ui=new MiningUi(light);setTheme(light?R.style.AppThemeLight:R.style.AppTheme);
        getWindow().setStatusBarColor(ui.background);getWindow().setNavigationBarColor(ui.background);
        int flags=light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR:0;
        if(android.os.Build.VERSION.SDK_INT>=26&&light)flags|=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }
    TextView txt(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(Math.max(11,size-1));t.setTextColor(color);t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));return t;}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    Button button(String label,Runnable r){
        Button b=new Button(this);b.setText(label);b.setTextSize(12);b.setMaxLines(1);b.setEllipsize(TextUtils.TruncateAt.END);ui.button(b,false,false,true);
        b.setOnClickListener(v->r.run());return b;
    }
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    void addButton(LinearLayout row,Button b){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);p.setMargins(dp(2),0,dp(2),0);row.addView(b,p);}
    // Toolbars use bounded control widths, never weight-fill on tablets.
    void compactButton(LinearLayout rail,Button b,int width,int height,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(width),dp(height));p.setMargins(dp(gap),0,dp(gap),0);rail.addView(b,p);
    }
    void divider(LinearLayout parent){View line=new View(this);line.setBackgroundColor(ui.divider);parent.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));}
    void labelLine(LinearLayout parent,String label){TextView t=txt(label,12,ui.secondary,true);t.setPadding(dp(4),dp(12),dp(4),dp(4));parent.addView(t);}
    void icon(Button b,String kind,boolean above,int size){
        MiningIcon d=ui.icon(this,kind,size,ui.text);
        if(above)b.setCompoundDrawablesRelativeWithIntrinsicBounds(null,d,null,null);
        else b.setCompoundDrawablesRelativeWithIntrinsicBounds(d,null,null,null);
        b.setCompoundDrawablePadding(dp(above?2:4));
        if(above){b.setTextSize(10.5f);b.setGravity(Gravity.CENTER);}
        ui.button(b,false,false,true);
    }
    void navItem(LinearLayout rail,Button b,String kind){
        icon(b,kind,!wide,20);if(wide){compactButton(rail,b,Math.min(96,Math.max(76,(getResources().getConfiguration().screenWidthDp-40)/6)),48,2);}else{LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(52),1);lp.setMargins(dp(2),0,dp(2),0);rail.addView(b,lp);}
    }
    /** A compact native task panel, with no per-row card chrome or proprietary interface assets. */
    final class TaskPanel {
        final Dialog dialog;final LinearLayout body;final LinearLayout outer;final ScrollView scroll;
        TaskPanel(String title,String subtitle){
            dialog=new Dialog(MainActivity.this);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            outer=column();outer.setPadding(dp(16),dp(11),dp(16),dp(12));outer.setBackground(ui.shape(MainActivity.this,ui.panel,24));
            View handle=new View(MainActivity.this);handle.setBackground(ui.shape(MainActivity.this,ui.divider,4));
            LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(30),dp(4));hp.gravity=Gravity.CENTER_HORIZONTAL;hp.bottomMargin=dp(7);outer.addView(handle,hp);
            LinearLayout head=row();LinearLayout titles=column();TextView h=txt(title,21,ui.text,true);titles.addView(h);
            if(subtitle!=null&&!subtitle.isEmpty())titles.addView(txt(subtitle,12,ui.secondary,false));
            head.addView(titles,new LinearLayout.LayoutParams(0,-2,1));Button close=button("Tutup",dialog::dismiss);close.setTextSize(12);close.setTextColor(ui.secondary);head.addView(close,new LinearLayout.LayoutParams(dp(60),dp(48)));outer.addView(head);
            scroll=new ScrollView(MainActivity.this){
                @Override protected void onMeasure(int w,int h){int max=Math.min(dp(560),Math.round(getResources().getDisplayMetrics().heightPixels*.66f));if(MeasureSpec.getMode(h)!=MeasureSpec.UNSPECIFIED)max=Math.min(max,MeasureSpec.getSize(h));super.onMeasure(w,MeasureSpec.makeMeasureSpec(max,MeasureSpec.AT_MOST));}
            };scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(true);
            body=column();body.setPadding(0,dp(5),0,dp(5));scroll.addView(body,new ScrollView.LayoutParams(-1,-2));outer.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
            dialog.setContentView(outer);
        }
        void section(String title){TextView t=txt(title,12,ui.secondary,true);t.setPadding(dp(2),dp(14),0,dp(5));body.addView(t);}
        void hint(String value){TextView t=txt(value,13,ui.secondary,false);t.setPadding(dp(2),dp(12),dp(2),dp(12));body.addView(t);}
        void item(String kind,String name,String sub,int color,Runnable action){panelRow(body,kind,name,sub,color,()->{dialog.dismiss();action.run();});}
        void show(){dialog.show();Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));w.setDimAmount(.24f);w.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);w.setLayout(wide?Math.min(dp(480),getResources().getDisplayMetrics().widthPixels-dp(28)):getResources().getDisplayMetrics().widthPixels-dp(16),-2);}}
    }
    void panelRow(LinearLayout body,String kind,String name,String sub,int color,Runnable action){
        LinearLayout line=row();line.setMinimumHeight(dp(sub==null?48:58));line.setPadding(dp(5),dp(6),dp(5),dp(6));line.setBackground(ui.touch(this,Color.TRANSPARENT,12));line.setClickable(true);line.setFocusable(true);
        ImageView iv=new ImageView(this);iv.setImageDrawable(ui.icon(this,kind,21,color));line.addView(iv,new LinearLayout.LayoutParams(dp(30),dp(24)));
        LinearLayout detail=column();detail.setPadding(dp(10),0,dp(10),0);TextView nameView=txt(name,15,ui.text,false);nameView.setMaxLines(2);nameView.setEllipsize(TextUtils.TruncateAt.END);detail.addView(nameView);
        if(sub!=null){TextView ss=txt(sub,12,ui.secondary,false);ss.setMaxLines(2);detail.addView(ss);}
        line.addView(detail,new LinearLayout.LayoutParams(0,-2,1));ImageView chev=new ImageView(this);chev.setImageDrawable(ui.icon(this,"chevron",16,ui.secondary));line.addView(chev,new LinearLayout.LayoutParams(dp(20),dp(20)));
        line.setOnClickListener(v->action.run());body.addView(line,new LinearLayout.LayoutParams(-1,-2));
    }
    void showPlan(){
        if(preview!=null){preview.stop();preview=null;}
        if(corePreview!=null){corePreview.stop();corePreview=null;}
        applyTheme();
        Configuration config=getResources().getConfiguration();
        wide=config.screenWidthDp>=720||(config.screenWidthDp>=600&&config.orientation==Configuration.ORIENTATION_LANDSCAPE);
        // Reuse the canvas for theme, orientation and return from AR; do not clear the viewport.
        PlanView old=plan;boolean reuse=old!=null&&old.design==design&&old.routes==routes&&old.raster==raster&&old.surface==activeSurface()&&old.visible==visible&&old.window==window&&old.orbit==orbit;
        if(reuse){if(old.getParent() instanceof android.view.ViewGroup)((android.view.ViewGroup)old.getParent()).removeView(old);plan=old;}
        else{
            plan=new PlanView(this);plan.setMeasurements(measurements,draft,drawing,polygon);plan.setData(design,routes,visible,window);plan.setRaster(raster,rasterOn,rasterOpacity);plan.setSurface(activeSurface(),texture);plan.setStyles(colors,rlLabels);plan.setOrbit(orbit);plan.panMode=panMode;
        }
        plan.setPalette(ui);plan.onDigitize=this::addMeasurePoint;plan.setMeasurements(measurements,draft,drawing,polygon);
        root=column();root.setBackgroundColor(ui.background);
        LinearLayout header=row();header.setPadding(dp(12),dp(4),dp(8),dp(4));header.setBackgroundColor(ui.panel);
        ImageView mark=new ImageView(this);mark.setImageDrawable(ui.icon(this,"pit",29,ui.accent));header.addView(mark,new LinearLayout.LayoutParams(dp(30),dp(32)));
        LinearLayout title=column();title.setPadding(dp(8),0,dp(5),0);
        TextView brand=txt("Mining.AR",wide?20:18,ui.text,true);title.addView(brand);
        projectTitle=txt("",13,ui.secondary,false);projectTitle.setSingleLine();projectTitle.setEllipsize(TextUtils.TruncateAt.END);title.addView(projectTitle);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        crsLabel=txt("",11,ui.secondary,false);crsLabel.setTypeface(Typeface.MONOSPACE);crsLabel.setMaxLines(2);crsLabel.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);crsLabel.setOnClickListener(v->{if(!busy&&!drawing)chooseCrs();});
        header.addView(crsLabel,new LinearLayout.LayoutParams(dp(wide?160:105),-2));
        settingsBtn=button("",this::settingsMenu);icon(settingsBtn,"settings",false,22);settingsBtn.setContentDescription("Pengaturan");header.addView(settingsBtn,new LinearLayout.LayoutParams(dp(48),dp(48)));
        root.addView(header,new LinearLayout.LayoutParams(-1,dp(58)));divider(root);
        LinearLayout nav=navRail=row();nav.setPadding(dp(8),dp(4),dp(8),dp(4));nav.setBackgroundColor(ui.panel);
        projectBtn=button("Proyek",this::projectMenu);dataBtn=button("Data",this::dataMenu);mapBtn=button("Peta",()->switchView(false));modeBtn=button("3D",()->switchView(true));ar=button("AR",this::requestAr);ar.setContentDescription("AR pratinjau");analysisBtn=button("Analisis",this::volumeDialog);
        navItem(nav,projectBtn,"folder");navItem(nav,dataBtn,"data");navItem(nav,mapBtn,"map");navItem(nav,modeBtn,"cube");navItem(nav,ar,"ar");
        if(wide){navItem(nav,analysisBtn,"mesh");root.addView(nav);divider(root);}
        LinearLayout main=row();main.setGravity(Gravity.TOP);
        root.addView(main,new LinearLayout.LayoutParams(-1,0,1));
        layerPanel=null;layerScroll=null;panelKey="";
        if(wide){
            LinearLayout side=column();side.setPadding(dp(12),dp(8),dp(12),dp(8));side.setBackgroundColor(ui.panel);
            LinearLayout sh=row();TextView lh=txt("Lapisan",18,ui.text,true);sh.addView(lh,new LinearLayout.LayoutParams(0,-2,1));Button ib=button("＋ Impor",this::dataMenu);sh.addView(ib,new LinearLayout.LayoutParams(dp(88),dp(48)));side.addView(sh);divider(side);
            layerScroll=new ScrollView(this);layerScroll.setFillViewport(true);layerPanel=column();layerScroll.addView(layerPanel);
            side.addView(layerScroll,new LinearLayout.LayoutParams(-1,0,1));
            main.addView(side,new LinearLayout.LayoutParams(dp(Math.min(270,config.screenWidthDp/3)),-1));View separator=new View(this);separator.setBackgroundColor(ui.divider);main.addView(separator,new LinearLayout.LayoutParams(dp(1),-1));
        }
        LinearLayout viewport=column();main.addView(viewport,new LinearLayout.LayoutParams(0,-1,1));
        int viewportDp=config.screenWidthDp-(wide?Math.min(270,config.screenWidthDp/3)+1:0);
        boolean compact=viewportDp<360;
        int toolWidth=Math.min(112,Math.max(48,(viewportDp-28)/4));
        LinearLayout tools=toolsRail=row();tools.setPadding(dp(6),dp(1),dp(6),dp(1));tools.setBackgroundColor(ui.panel);
        layers=button("Lapisan",this::chooseLayers);rasterBtn=button("GeoTIFF",this::rasterMenu);filterBtn=button("Filter RL",this::chooseElevation);surfaceBtn=button("Mesh",this::surfaceMenu);
        icon(layers,"layers",compact,compact?18:15);icon(rasterBtn,"raster",compact,compact?18:15);icon(filterBtn,"filter",compact,compact?18:15);icon(surfaceBtn,"mesh",compact,compact?18:15);
        for(Button b:new Button[]{layers,rasterBtn,filterBtn,surfaceBtn})compactButton(tools,b,toolWidth,compact?52:48,2);
        viewport.addView(tools);divider(viewport);
        FrameLayout planFrame=new FrameLayout(this);planFrame.addView(plan,new FrameLayout.LayoutParams(-1,-1));viewport.addView(planFrame,new LinearLayout.LayoutParams(-1,0,1));
        locateBtn=button("",this::locateUser);locateBtn.setContentDescription("Lokasi saya");locateBtn.setCompoundDrawablesRelativeWithIntrinsicBounds(null,ui.icon(this,"locate",22,0xff2563eb),null,null);locateBtn.setGravity(Gravity.CENTER);locateBtn.setBackground(ui.shape(this,ui.panel,14));locateBtn.setElevation(dp(2));FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.END);lp.setMargins(0,dp(34),dp(10),0);planFrame.addView(locateBtn,lp);
        locStatus=txt("",12,ui.text,true);locStatus.setPadding(dp(8),dp(5),dp(8),dp(5));locStatus.setBackground(ui.shape(this,ui.panel,8));locStatus.setMaxWidth(dp(190));FrameLayout.LayoutParams ls=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.START);ls.setMargins(dp(8),dp(32),0,0);planFrame.addView(locStatus,ls);
        contextBar=row();contextBar.setBackground(ui.shape(this,ui.panel,16));contextBar.setElevation(dp(3));contextBar.setPadding(dp(8),0,dp(4),0);
        selectionText=txt("",12,ui.text,true);selectionText.setMaxLines(1);selectionText.setEllipsize(TextUtils.TruncateAt.END);contextBar.addView(selectionText,new LinearLayout.LayoutParams(0,-2,1));
        inspectBtn=button("Info",this::inspectSelection);swatchBtn=button("Warna",()->{if(!busy&&plan.selected!=null)chooseLayerColor(plan.selected.layer);});hideBtn=button("Hide",()->{if(!busy&&plan.selected!=null){visible.remove(plan.selected.layer);plan.select(null);layerChanged();}});hideBtn.setContentDescription("Sembunyikan layer terpilih");
        Button dismiss=button("×",()->plan.select(null));dismiss.setContentDescription("Batal pilih objek");
        for(Button b:new Button[]{inspectBtn,swatchBtn,hideBtn,dismiss})contextBar.addView(b,new LinearLayout.LayoutParams(dp(b==dismiss?48:60),dp(48)));
        FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(wide?dp(Math.min(480,viewportDp-16)):-1,-2,Gravity.BOTTOM|Gravity.START);cp.setMargins(dp(8),0,dp(8),dp(40));planFrame.addView(contextBar,cp);
        plan.onSelection=v->updateSelectionUi();updateSelectionUi();
        LinearLayout actions=actionRail=row();actions.setBackgroundColor(ui.panel);actions.setPadding(dp(7),dp(1),dp(7),dp(1));
        panBtn=button("Geser",()->{panMode=!panMode;plan.panMode=panMode;refresh();});fitBtn=button("Fit",()->plan.fit());Button plus=button("",()->plan.zoomBy(1.25f));plus.setContentDescription("Perbesar");Button minus=button("",()->plan.zoomBy(.8f));minus.setContentDescription("Perkecil");
        icon(minus,"minus",false,20);icon(plus,"plus",false,20);icon(fitBtn,"fit",false,15);
        measureBtn=button("Ukur",this::measureMenu);resultsBtn=button("Hasil",this::showMeasurements);icon(measureBtn,"ruler",false,18);icon(resultsBtn,"list",false,18);
        measureBtn.setContentDescription("Ukur");resultsBtn.setContentDescription("Hasil digitasi");
        for(Button b:new Button[]{minus,plus,fitBtn})compactButton(actions,b,b==fitBtn?(compact?56:64):48,48,0);
        View actionSpace=new View(this);actions.addView(actionSpace,new LinearLayout.LayoutParams(0,dp(1),1));
        int actionWidth=compact?Math.max(65,Math.min(76,(viewportDp-174)/2)):wide?96:88;
        for(Button b:new Button[]{panBtn,measureBtn,resultsBtn})compactButton(actions,b,actionWidth,48,1);
        measureBar=column();measureBar.setPadding(dp(12),dp(8),dp(12),dp(5));measureBar.setBackgroundColor(ui.panel);
        measureMetric=txt("",18,ui.text,true);measureMetric.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);measureBar.addView(measureMetric);
        measureHint=txt("",12,ui.secondary,false);measureBar.addView(measureHint);
        LinearLayout digitActions=row();digitActions.setPadding(0,dp(4),0,0);undoMeasure=button("Urung",()->{if(!draft.isEmpty()){draft.remove(draft.size()-1);updateMeasureUi();}});saveMeasure=button("Simpan hasil",this::saveMeasureDialog);cancelMeasure=button("Batal",this::cancelMeasureDialog);
        digitActions.addView(cancelMeasure,new LinearLayout.LayoutParams(dp(60),dp(48)));digitActions.addView(undoMeasure,new LinearLayout.LayoutParams(dp(66),dp(48)));digitActions.addView(new View(this),new LinearLayout.LayoutParams(0,dp(1),1));compactButton(digitActions,saveMeasure,compact?112:132,48,2);measureBar.addView(digitActions);
        viewport.addView(measureBar);divider(viewport);
        viewport.addView(actions);divider(viewport);
        LinearLayout info=column();info.setBackgroundColor(ui.panel);info.setPadding(dp(12),dp(5),dp(12),dp(5));
        meta=txt("",11,ui.secondary,false);meta.setMaxLines(2);meta.setEllipsize(TextUtils.TruncateAt.END);meta.setOnClickListener(v->report("Informasi proyek",meta.getText().toString()));info.addView(meta);
        message=txt("",11,ui.warning,false);message.setPadding(0,dp(3),0,0);info.addView(message);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setIndeterminateTintList(ColorStateList.valueOf(ui.accent));progress.setVisibility(View.GONE);info.addView(progress,new LinearLayout.LayoutParams(-1,dp(4)));
        viewport.addView(info);
        if(!wide){divider(root);root.addView(nav);}
        setContentView(root);refresh();
    }
    void updateSelectionUi(){
        if(contextBar==null||plan==null)return;PlanView.Selection selected=plan.selected;
        boolean show=selected!=null&&!drawing&&!orbit&&visible.contains(selected.layer)&&!busy;
        contextBar.setVisibility(show?View.VISIBLE:View.GONE);
        if(show){int slash=selected.layer.lastIndexOf(" / ");selectionText.setText(slash<0?selected.layer:selected.layer.substring(slash+3));}
    }
    void inspectSelection(){
        if(busy||plan.selected==null)return;PlanView.Selection q=plan.selected;
        report("Objek desain",q.layer+String.format(Locale.US,"\nE %.3f m\nN %.3f m\nRL %.3f m\nPanjang XY segmen %.3f m",q.e,q.n,q.z,q.length)+"\n\nTitik interpolasi pada segmen yang terlihat (termasuk clipping RL). Bukan hasil survei atau titik ukur kamera.");
    }
    void switchView(boolean next){
        if(busy||drawing||orbit==next||next&&design==null&&activeSurface()==null)return;
        orbit=next;panMode=false;plan.switchOrbit(next);changed();refresh();
    }
    void settingsMenu(){
        if(busy||drawing)return;
        TaskPanel panel=new TaskPanel("Pengaturan","Workspace dan preferensi perangkat");
        panel.section("Tampilan");
        panel.item("sun",light?"Tema · gunakan gelap":"Tema · gunakan terang",light?"Mode terang":"Mode gelap",ui.accent,()->{light=!light;getPreferences(MODE_PRIVATE).edit().putBoolean("light_theme",light).apply();showPlan();if(!reduceMotion&&(android.os.Build.VERSION.SDK_INT<26||android.animation.ValueAnimator.areAnimatorsEnabled())){root.setAlpha(.91f);root.animate().alpha(1f).setDuration(180).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();}});
        panel.item("motion",reduceMotion?"Gerak UI · normal":"Gerak UI · hemat",reduceMotion?"Animasi dikurangi":"Animasi ringan",ui.secondary,()->{reduceMotion=!reduceMotion;getPreferences(MODE_PRIVATE).edit().putBoolean("reduce_motion",reduceMotion).apply();toast(reduceMotion?"Gerak UI hemat":"Gerak UI normal");});
        panel.section("Perangkat dan koordinat");
        panel.item("device","Perangkat","Periksa kamera, sensor dan dukungan ARCore",ui.secondary,this::showDevice);
        panel.item("globe","Pilih zona UTM",crs==null?"Belum dipilih":"EPSG:"+crs.epsg(),ui.secondary,this::chooseCrs);
        panel.item("globe","CRS sumber desain",source.title(),ui.secondary,this::chooseSource);
        panel.section("Aplikasi");
        panel.item("info","Tentang Mining.AR","2.0.0-alpha.16",ui.secondary,()->report("Mining.AR · alpha.16","Workspace pertambangan lokal. 2D/3D tidak memerlukan sensor AR. Data desain tidak dikirim ke jaringan. Pratinjau AR bukan survei atau panduan keselamatan."));
        panel.show();
    }
    void dataMenu(){
        if(busy||drawing)return;TaskPanel p=new TaskPanel("Data proyek",null);
        p.section("Sistem koordinat");p.item("globe","Pilih zona UTM",crs==null?"Belum dipilih":"EPSG:"+crs.epsg(),ui.secondary,this::chooseCrs);
        p.section("Impor data");
        p.item("layers","Impor DXF / STR","String desain tambang",ui.accent,()->pick(DXF));
        p.item("raster","Impor GeoTIFF","Orthophoto georeferensi",ui.secondary,()->pick(RASTER));
        p.item("mesh","Impor DEM aktual","Elevasi permukaan",ui.secondary,this::demDialog);
        p.item("measureline","Impor GeoJSON","Rute internal",ui.secondary,()->pick(ROUTE));
        p.section("Workspace");p.item("pit","Contoh sintetis",null,ui.secondary,this::loadExample);
        p.item("info","Informasi proyek",null,ui.secondary,()->report("Informasi proyek",meta.getText().toString()));
        p.item("mesh","Analisis cut & fill",null,ui.secondary,this::volumeDialog);
        p.item("trash","Hapus desain",null,ui.warning,this::clearDesign);p.show();
    }
    void beginWork(String label){busy=true;workLabel=label;refresh();}
    void workerStage(String label){runOnUiThread(()->{if(!isDestroyed()&&busy){workLabel=label;message.setText(label);}});}
    void layerChanged(){
        if(tin!=null){invalidateTin();plan.setSurface(activeSurface(),texture);toast("Layer berubah; buat ulang TIN desain.");}
        plan.setStyles(colors,rlLabels);changed();refresh();
    }
    void renderSidebar(){
        if(layerPanel==null)return;
        String key=System.identityHashCode(design)+":"+visible.hashCode()+":"+colors.hashCode()+":"+System.identityHashCode(raster)+":"+rasterOn+":"+rasterOpacity+":"+busy+":"+drawing+":"+rlLabels;
        if(key.equals(panelKey))return;panelKey=key;int scroll=layerScroll.getScrollY();layerPanel.removeAllViews();
        if(design==null){labelLine(layerPanel,"Garis desain");layerPanel.addView(txt("Belum ada DXF / STR",12,ui.secondary,false));}
        else{
            String group="";int count=0;for(String l:design.layers()){
                if(count++>=35){labelLine(layerPanel,"Layer lainnya · Kelola layer");break;}
                int slash=l.indexOf(" / ");String file=slash>=0?l.substring(0,slash):"Desain";
                if(!file.equals(group)){labelLine(layerPanel,file);group=file;}
                LinearLayout lr=row();CheckBox cb=new CheckBox(this);cb.setText(slash<0?l:l.substring(slash+3));cb.setTextColor(ui.text);cb.setTextSize(12);cb.setMinHeight(dp(48));cb.setButtonTintList(ColorStateList.valueOf(ui.accent));cb.setChecked(visible.contains(l));cb.setEnabled(!busy&&!drawing);
                lr.addView(cb,new LinearLayout.LayoutParams(0,-2,1));
                Button sw=button("●",()->{});sw.setTextColor(LayerStyle.color(l,colors));sw.setContentDescription("Warna "+l);sw.setEnabled(!busy&&!drawing);sw.setOnClickListener(v->chooseLayerColor(l));
                lr.addView(sw,new LinearLayout.LayoutParams(dp(48),dp(48)));layerPanel.addView(lr);divider(layerPanel);
                cb.setOnCheckedChangeListener((v,on)->{if(busy||drawing)return;if(on)visible.add(l);else visible.remove(l);layerChanged();});
            }
        }
        labelLine(layerPanel,"Raster georeferensi");
        if(raster==null){Button imp=button("Impor GeoTIFF",()->pick(RASTER));imp.setEnabled(!busy&&!drawing);layerPanel.addView(imp,new LinearLayout.LayoutParams(-1,dp(48)));}
        else{
            TextView file=txt(raster.name,12,ui.text,true);file.setMaxLines(2);file.setEllipsize(TextUtils.TruncateAt.END);layerPanel.addView(file);
            CheckBox show=new CheckBox(this);show.setText("Tampilkan raster");show.setTextSize(12);show.setTextColor(ui.text);show.setButtonTintList(ColorStateList.valueOf(ui.accent));show.setMinHeight(dp(48));show.setChecked(rasterOn);show.setEnabled(!busy&&!drawing);layerPanel.addView(show);
            show.setOnCheckedChangeListener((v,on)->{if(busy)return;rasterOn=on;plan.setRaster(raster,on,rasterOpacity);changed();refresh();});
            TextView amount=txt("Opasitas · "+rasterOpacity+"%",12,ui.secondary,false);layerPanel.addView(amount);
            SeekBar sb=new SeekBar(this);sb.setMax(100);sb.setProgress(rasterOpacity);sb.setEnabled(!busy&&!drawing);sb.setContentDescription("Opasitas raster");sb.setProgressTintList(ColorStateList.valueOf(ui.accent));sb.setThumbTintList(ColorStateList.valueOf(ui.accent));layerPanel.addView(sb,new LinearLayout.LayoutParams(-1,dp(48)));
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int v,boolean user){if(user&&!busy){rasterOpacity=v;amount.setText("Opasitas · "+v+"%");plan.setRaster(raster,rasterOn,v);changed();}}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){refresh();}});
        }
        if(design!=null){labelLine(layerPanel,"Tampilan");CheckBox rl=new CheckBox(this);rl.setText("Label RL");rl.setTextColor(ui.text);rl.setTextSize(12);rl.setButtonTintList(ColorStateList.valueOf(ui.accent));rl.setChecked(rlLabels);rl.setEnabled(!busy&&!drawing);rl.setMinHeight(dp(48));layerPanel.addView(rl);
            rl.setOnCheckedChangeListener((v,on)->{rlLabels=on;plan.setStyles(colors,rlLabels);changed();refresh();});}
        ScrollView sc=layerScroll;sc.post(()->sc.scrollTo(0,scroll));
    }
    void chooseLayerColor(String l){
        if(busy||drawing)return;String[] palette=new String[LayerStyle.NAMES.length+1];palette[0]="Otomatis";System.arraycopy(LayerStyle.NAMES,0,palette,1,LayerStyle.NAMES.length);
        new AlertDialog.Builder(this).setTitle("Warna layer").setItems(palette,(d,i)->{if(i==0)colors.remove(l);else colors.put(l,LayerStyle.PALETTE[i-1]);plan.setStyles(colors,rlLabels);changed();refresh();}).setNegativeButton("Batal",null).show();
    }
    boolean hasProjectData(){return design!=null||routes!=null||raster!=null||dem!=null||!measurements.isEmpty();}
    boolean canMeasure(){return crs!=null&&!orbit&&(raster!=null||design!=null&&design.utmBounds()||routes!=null&&routes.utmBounds()||dem!=null||!measurements.isEmpty());}
    void resetMeasurements(){measurements.clear();draft.clear();drawing=false;polygon=false;if(plan!=null)plan.setMeasurements(measurements,draft,false,false);}
    void measureMenu(){
        if(busy||drawing||!canMeasure())return;
        TaskPanel p=new TaskPanel("Ukur di peta","Digitasi manual · grid UTM");
        p.item("measureline","Garis · jarak horizontal","Ketuk dua titik atau lebih",ui.accent,()->startMeasure(false));
        p.item("polygon","Poligon · luas dan keliling","Ketuk sedikitnya tiga titik",ui.light?0xff48743b:0xffb8dd91,()->startMeasure(true));p.show();
    }
    void startMeasure(boolean area){polygon=area;drawing=true;draft.clear();plan.select(null);refresh();}
    void addMeasurePoint(DigitizedShape.Point p){
        if(!drawing||busy)return;if(draft.size()>=DigitizedShape.MAX_POINTS){toast("Maksimum 512 titik per objek");return;}
        if(!draft.isEmpty()&&DigitizedShape.distance(draft.get(draft.size()-1),p)<DigitizedShape.EPS){toast("Titik sudah dipilih");return;}
        // Polygon closure is automatic. Tapping the initial vertex again would create a duplicate.
        if(polygon&&draft.size()>1&&DigitizedShape.distance(draft.get(0),p)<DigitizedShape.EPS){toast("Simpan hasil untuk menutup poligon");return;}
        draft.add(p);updateMeasureUi();
    }
    void updateMeasureUi(){
        if(measureBar==null||plan==null)return;
        plan.setMeasurements(measurements,draft,drawing,polygon);
        measureBar.setVisibility(drawing&&!orbit?View.VISIBLE:View.GONE);
        if(navRail!=null)navRail.setVisibility(drawing?View.GONE:View.VISIBLE);
        if(toolsRail!=null)toolsRail.setVisibility(drawing?View.GONE:View.VISIBLE);
        if(actionRail!=null)actionRail.setVisibility(drawing?View.GONE:View.VISIBLE);
        if(!drawing)return;
        boolean ready=draft.size()>=(polygon?3:2);boolean simple=!polygon||draft.size()<3||DigitizedShape.simple(draft);
        double distance=DigitizedShape.length(draft,polygon),area=polygon?DigitizedShape.area(draft):0;
        if(polygon){measureMetric.setText(simple?String.format(Locale.US,"%,.2f m²  ·  %.3f ha",area,area/10000):"Poligon berpotongan");measureMetric.setTextColor(simple?(ui.light?0xff315c16:0xffc5e89c):ui.warning);}
        else{measureMetric.setText(String.format(Locale.US,"%,.2f m",distance));measureMetric.setTextColor(ui.accent);}
        measureHint.setText((polygon?"Poligon":"Garis")+" · "+draft.size()+" titik · "+(polygon&&ready&&simple?String.format(Locale.US,"keliling %.2f m",distance):"ketuk peta; geser/cubit untuk ubah tampilan"));
        undoMeasure.setEnabled(!draft.isEmpty());saveMeasure.setEnabled(!busy&&ready&&simple&&distance>DigitizedShape.EPS&&(!polygon||area>DigitizedShape.EPS));ui.button(saveMeasure,false,true,false);
    }
    void cancelMeasureDialog(){
        if(!drawing)return;if(draft.isEmpty()){endMeasure();return;}
        new AlertDialog.Builder(this).setTitle("Batalkan digitasi?").setMessage("Titik yang belum disimpan akan dibuang.").setNegativeButton("Lanjut ukur",null).setPositiveButton("Buang",(d,w)->endMeasure()).show();
    }
    void endMeasure(){drawing=false;draft.clear();refresh();}
    void saveMeasureDialog(){
        if(busy||!drawing)return;EditText input=new EditText(this);input.setSingleLine(true);input.setText((polygon?"Area ":"Garis ")+(measurements.size()+1));input.selectAll();
        AlertDialog alert=new AlertDialog.Builder(this).setTitle("Simpan hasil digitasi").setMessage("Geometri dan nilai grid UTM disimpan bersama proyek offline. Jika proyek sudah bernama, perubahan proyek ikut tersimpan.").setView(input).setNegativeButton("Batal",null).setPositiveButton("Simpan",null).create();
        alert.setOnShowListener(x->alert.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{DigitizedShape shape=new DigitizedShape(input.getText().toString(),polygon,true,draft);List<DigitizedShape> check=new ArrayList<>(measurements);check.add(shape);DigitizedShape.validateAll(check);measurements.add(shape);alert.dismiss();drawing=false;draft.clear();persistMeasures();}
            catch(IllegalArgumentException e){input.setError(e.getMessage());}
        }));alert.show();
    }
    void persistMeasures(){changed();refresh();if(activeProject.isEmpty())saveAs();else saveProject(activeProject);}
    void showMeasurements(){
        if(busy||drawing)return;TaskPanel panel=new TaskPanel("Hasil digitasi",measurements.size()+" hasil · "+(dirty?"perubahan belum disimpan":"proyek lokal"));
        if(measurements.isEmpty())panel.hint("Belum ada hasil. Pilih Ukur untuk digitasi garis atau poligon.");
        else for(int i=0;i<measurements.size();i++){
            final int index=i;DigitizedShape m=measurements.get(i);int col=m.polygon?(ui.light?0xff48743b:0xffb8dd91):ui.accent;
            LinearLayout line=row();line.setPadding(dp(3),dp(8),0,dp(8));line.setMinimumHeight(dp(65));
            ImageView iv=new ImageView(this);iv.setImageDrawable(ui.icon(this,m.polygon?"polygon":"measureline",22,col));line.addView(iv,new LinearLayout.LayoutParams(dp(32),dp(26)));
            LinearLayout detail=column();detail.setPadding(dp(7),0,dp(3),0);TextView title=txt(m.name,15,ui.text,true);title.setMaxLines(1);title.setEllipsize(TextUtils.TruncateAt.END);detail.addView(title);
            TextView metric=txt(m.metric(),13,col,false);metric.setTypeface(Typeface.MONOSPACE);detail.addView(metric);
            TextView desc=txt((m.polygon?"Poligon · keliling "+String.format(Locale.US,"%.2f m",m.length):"Garis")+" · "+m.points.size()+" titik"+(m.visible?"":" · tersembunyi"),12,ui.secondary,false);detail.addView(desc);
            detail.setBackground(ui.touch(this,Color.TRANSPARENT,12));detail.setOnClickListener(v->{panel.dialog.dismiss();focusResult(index);});line.addView(detail,new LinearLayout.LayoutParams(0,-2,1));
            Button more=button("",()->{panel.dialog.dismiss();measurementActions(index);});icon(more,"more",false,20);more.setContentDescription("Kelola "+m.name);line.addView(more,new LinearLayout.LayoutParams(dp(48),dp(48)));
            panel.body.addView(line);if(i+1<measurements.size())divider(panel.body);
        }
        panel.show();
    }
    void focusResult(int index){if(index<0||index>=measurements.size())return;DigitizedShape m=measurements.get(index);if(!m.visible){toast("Tampilkan objek terlebih dahulu");measurementActions(index);return;}if(orbit)switchView(false);plan.focusMeasurement(m);}
    void measurementActions(int index){
        if(busy||index<0||index>=measurements.size())return;DigitizedShape m=measurements.get(index);
        TaskPanel p=new TaskPanel(m.name,m.metric());
        p.item("fit","Zoom ke objek",null,ui.secondary,()->focusResult(index));p.item("info","Detail pengukuran",null,ui.secondary,()->report(m.name,m.metric()+(m.polygon?String.format(Locale.US,"\nKeliling: %.2f m",m.length):"")+"\n"+m.points.size()+" titik · EPSG:"+crs.epsg()+"\nJarak/luas horizontal pada grid UTM. Bukan jarak lereng atau hasil survei."));
        if(!m.polygon&&(tin!=null||dem!=null))p.item("mesh","Profil elevasi","Penampang TIN / DEM sepanjang garis",ui.accent,()->sectionProfile(m));
        p.item("layers",m.visible?"Sembunyikan":"Tampilkan",null,ui.secondary,()->{measurements.set(index,m.show(!m.visible));persistMeasures();});
        p.item("data","Ubah nama",null,ui.secondary,()->{EditText input=new EditText(this);input.setSingleLine(true);input.setText(m.name);AlertDialog rename=new AlertDialog.Builder(this).setTitle("Ubah nama").setView(input).setNegativeButton("Batal",null).setPositiveButton("Simpan",null).create();rename.setOnShowListener(a->rename.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{measurements.set(index,m.rename(input.getText().toString()));rename.dismiss();persistMeasures();}catch(IllegalArgumentException e){input.setError(e.getMessage());}}));rename.show();});
        p.item("trash","Hapus",null,ui.warning,()->new AlertDialog.Builder(this).setTitle("Hapus hasil digitasi?").setMessage(m.name+" akan dihapus dari proyek, bukan dari file desain asli.").setNegativeButton("Batal",null).setPositiveButton("Hapus",(a,b)->{measurements.remove(index);persistMeasures();}).show());
        p.item("list","Kembali",null,ui.secondary,this::showMeasurements);p.show();
    }
    void changed(){dirty=true;}
    void remember(String project){getPreferences(MODE_PRIVATE).edit().putString("last_project",project).apply();}
    void openStudio(){
        if(busy)return;
        final Design snapshot=design;
        final Geometry.Window range=window;
        final Set<String> enabled=new HashSet<>(visible);
        final Map<String,Integer> styles=new HashMap<>(colors);
        busy=true;
        executor.execute(()->{
            try{
                java.io.File file=new java.io.File(getCacheDir(),"studio.json");
                try(android.util.JsonWriter w=new android.util.JsonWriter(new java.io.BufferedWriter(new java.io.OutputStreamWriter(new java.io.FileOutputStream(file),java.nio.charset.StandardCharsets.UTF_8)))){
                    w.beginArray();
                    if(snapshot!=null){
                        Geometry g=Geometry.build(snapshot,range);
                        int count=g.visibleCount(enabled);
                        if(count==0||count>60000)throw new IllegalArgumentException("Pilih 1–60.000 segmen melalui Lapisan dan Filter RL");
                        double e=snapshot.minE,n=snapshot.minN,z=snapshot.minZ;
                        for(Geometry.Batch group:g.batches)if(enabled.contains(group.layer)&&group.size()>0){
                            w.beginArray().value(group.layer).value(String.format(Locale.US,"%06x",LayerStyle.color(group.layer,styles)&0xffffff)).beginArray();
                            for(int i=0;i<group.xyz.length;i+=3)w.value(group.xyz[i]-e).value(group.xyz[i+1]-n).value(group.xyz[i+2]-z);
                            w.endArray().endArray();
                        }
                    }
                    w.endArray();
                }
                runOnUiThread(()->{busy=false;if(!isDestroyed())startActivity(new Intent(this,StudioActivity.class));});
            }catch(Exception e){runOnUiThread(()->{busy=false;toast("Studio belum dibuka • "+e.getMessage());});}
        });
    }
    void projectMenu(){
        if(busy||drawing)return;TaskPanel p=new TaskPanel("Proyek",activeProject.isEmpty()?"Workspace lokal":activeProject);
        p.section("Workspace aktif");
        p.item("save","Simpan proyek",dirty?"Perubahan belum disimpan":"Snapshot lokal",ui.accent,()->{if(activeProject.isEmpty())saveAs();else saveProject(activeProject);});
        p.item("data","Simpan sebagai…",null,ui.secondary,this::saveAs);
        p.item("plus","Proyek baru",null,ui.accent,()->discardThen(this::newProject));
        p.section("Proyek tersimpan");
        List<String> names=projects.names();p.item("search","Buka proyek",names.size()+" proyek lokal",ui.secondary,()->pickProject(false));
        p.item("layers","Studio Godot",design==null?"Buka contoh sintetis":"Tampilkan desain aktif",ui.accent,this::openStudio);
        p.item("info","Uji AdMob","Banner pengujian Google",ui.secondary,()->startActivity(new Intent(this,AdTestActivity.class)));
        // Direct access to actual recent snapshots, not a fabricated history.
        names.sort((a,b)->Long.compare(projects.path(b).lastModified(),projects.path(a).lastModified()));
        for(int i=0;i<Math.min(3,names.size());i++){String n=names.get(i);p.item("folder",n,n.equals(activeProject)?"Aktif":null,ui.secondary,()->discardThen(()->openProject(n)));}
        p.item("trash","Kelola proyek tersimpan",null,ui.secondary,()->pickProject(true));
        p.section("Tampilan");p.item("layers",rlLabels?"Sembunyikan label RL":"Tampilkan label RL",null,ui.secondary,()->{rlLabels=!rlLabels;plan.setStyles(colors,rlLabels);changed();refresh();});p.show();
    }
    void discardThen(Runnable action){
        if(!dirty||!hasProjectData()&&activeProject.isEmpty()){action.run();return;}
        new AlertDialog.Builder(this).setTitle("Perubahan belum disimpan").setMessage("Simpan proyek dahulu jika ingin mempertahankan pengaturan dan desain saat ini.")
            .setNegativeButton("Batal",null).setPositiveButton("Lanjut tanpa simpan",(d,w)->action.run()).show();
    }
    void newProject(){
        resetMeasurements();datasets.clear();design=routes=null;resetSurfaces();raster=null;rasterOn=true;rasterOpacity=75;visible.clear();colors.clear();crs=null;source=SourceCoordinates.DEFAULT;sample=false;window=Geometry.Window.ALL;orbit=false;panMode=false;name=routeName=activeProject="";dirty=false;remember("");showPlan();
    }
    void saveAs(){
        if(crs==null||!hasProjectData()){toast("Impor desain, raster, rute atau buat pengukuran dahulu");return;}
        EditText e=new EditText(this);e.setSingleLine(true);e.setHint("Nama proyek");if(!activeProject.isEmpty())e.setText(activeProject);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Simpan proyek offline").setMessage("Geometri yang telah dibaca, zona UTM, preview raster, mesh, filter, warna, layer dan hasil digitasi disimpan dalam perangkat.").setView(e).setNegativeButton("Batal",null).setPositiveButton("Simpan",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{String n=ProjectCodec.projectName(e.getText().toString());d.dismiss();
                if(projects.exists(n)&&!n.equals(activeProject))new AlertDialog.Builder(this).setTitle("Ganti proyek "+n+"?").setMessage("Snapshot proyek sebelumnya akan diganti. File asli tidak berubah.").setNegativeButton("Batal",null).setPositiveButton("Ganti",(a,b)->saveProject(n)).show();
                else saveProject(n);
            }catch(IllegalArgumentException ex){e.setError(ex.getMessage());}
        }));d.show();
    }
    void saveProject(String title){
        if(busy||crs==null||!hasProjectData()&&activeProject.isEmpty()){toast("Tidak ada proyek untuk disimpan");return;}
        final ProjectCodec.Snapshot snapshot;
        try{snapshot=new ProjectCodec.Snapshot(title,crs,datasets,sample?design:null,routes,routeName,visible,colors,window,orbit,rlLabels,raster,rasterOn,rasterOpacity,tin,dem,surfaceMode,texture,measurements,source);}
        catch(IllegalArgumentException e){report("Proyek tidak dapat disimpan",e.getMessage());return;}
        beginWork("Menyimpan snapshot proyek…");executor.execute(()->{
            try{projects.save(snapshot);runOnUiThread(()->{if(isDestroyed())return;busy=false;activeProject=title;dirty=false;remember(title);refresh();toast("Proyek tersimpan di perangkat");});}
            catch(Exception e){runOnUiThread(()->{if(isDestroyed())return;busy=false;refresh();report("Gagal menyimpan proyek",e.getMessage());});}
        });
    }
    void pickProject(boolean deleting){
        List<String> names=projects.names();if(names.isEmpty()){report("Proyek tersimpan","Belum ada proyek offline.");return;}
        TaskPanel p=new TaskPanel(deleting?"Hapus snapshot proyek":"Buka proyek offline",names.size()+" proyek · tersimpan di perangkat");
        EditText search=new EditText(this);search.setTextSize(14);search.setSingleLine(true);search.setHint("Cari proyek");search.setContentDescription("Cari proyek");search.setTextColor(ui.text);search.setHintTextColor(ui.secondary);search.setPadding(dp(12),0,dp(12),0);search.setBackground(ui.shape(this,ui.elevated,16));
        p.body.addView(search,new LinearLayout.LayoutParams(-1,dp(48)));LinearLayout list=column();p.body.addView(list);
        Runnable filter=()->{list.removeAllViews();String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);int count=0;
            for(String n:names)if(n.toLowerCase(Locale.ROOT).contains(q)){count++;panelRow(list,deleting?"trash":"folder",n,n.equals(activeProject)?"Aktif":null,deleting?ui.warning:ui.secondary,()->{p.dialog.dismiss();
                if(deleting)new AlertDialog.Builder(this).setTitle("Hapus "+n+"?").setMessage("Hanya snapshot di Mining.AR yang dihapus. File sumber tidak berubah.").setNegativeButton("Batal",null).setPositiveButton("Hapus",(x,y)->{
                    projects.delete(n);if(n.equals(activeProject)){activeProject="";dirty=hasProjectData();remember("");refresh();}toast("Snapshot dihapus");
                }).show();else discardThen(()->openProject(n));});
            }if(count==0){TextView t=txt("Tidak ada proyek cocok",13,ui.secondary,false);t.setPadding(dp(8),dp(16),dp(8),dp(16));list.addView(t);}
        };watch(search,filter);filter.run();p.outer.setFocusableInTouchMode(true);p.outer.requestFocus();p.show();
    }
    void openProject(String title){
        if(busy)return;beginWork("Membaca snapshot proyek…");executor.execute(()->{
            try{
                ProjectCodec.Snapshot s=projects.load(title);
                runOnUiThread(()->{
                    if(isDestroyed())return;busy=false;resetMeasurements();measurements.addAll(s.measurements);datasets.clear();datasets.putAll(s.files);design=s.design;routes=s.routes;raster=s.raster;rasterOn=s.rasterOn;rasterOpacity=s.rasterOpacity;tin=s.tin;dem=s.dem;surfaceMode=s.surfaceMode;texture=s.texture;surfaceAr=false;crs=s.crs;source=s.source;sample=s.sample;visible=new HashSet<>(s.visible);colors.clear();colors.putAll(s.colors);
                    name=sample?"Pit sintetis":datasets.size()+" file desain";routeName=s.routeName;window=s.window;orbit=s.orbit;rlLabels=s.labels;panMode=false;activeProject=title;dirty=false;remember(title);showPlan();
                });
            }catch(Exception e){runOnUiThread(()->{if(isDestroyed())return;busy=false;remember("");refresh();report("Proyek gagal dibuka",e.getMessage());});}
        });
    }
    void showDevice(){
        String core;
        try{com.google.ar.core.ArCoreApk.Availability a=com.google.ar.core.ArCoreApk.getInstance().checkAvailability(this);core=a.isSupported()?"didukung (instalasi/izin diperiksa saat dibuka)":a.isTransient()?"sedang diperiksa":"belum terkonfirmasi ("+a.name()+")";}
        catch(Exception|LinkageError e){core="tidak tersedia";}
        String coreStatus=core;
        // Run the small native check outside the main thread. Keep compatibility dialog responsive.
        executor.execute(()->{
            String vision=VisionQuality.selfTest();
            runOnUiThread(()->{if(!isDestroyed()&&foreground)report("Kompatibilitas perangkat",vision+"\n"+new DeviceProfile(this).report()+"\nARCore: "+coreStatus);});
        });
    }
    void refresh(){
        crsLabel.setText(crs==null?"Zona UTM belum dipilih":("UTM "+crs.zone+(crs.south?"S":"N")+" · EPSG:"+crs.epsg()));
        String m=design==null?"Belum ada desain":(sample?"CONTOH SINTETIS":name)+" · "+design.lines.size()+" string · "+design.vertices+" vertex\n"+
            String.format(Locale.US,"RL %.2f – %.2f m · %d/%d layer",design.minZ,design.maxZ,visible.size(),design.layers().size())+(design.skipped>0?" · "+design.skipped+" entitas dilewati":"");
        if(design!=null&&!window.all())m+=String.format(Locale.US,"\nFilter %.2f–%.2f m · %d segmen",window.min,window.max,plan.geometry.visibleCount(visible));
        if(raster!=null)m+="\nGeoTIFF · "+raster.sourceWidth+" × "+raster.sourceHeight+" · "+(orbit?(activeSurface()!=null&&texture&&rasterOn?"tekstur "+rasterOpacity+"%":"2D saja"):rasterOn?rasterOpacity+"%":"disembunyikan")+(raster.overlaps(design)?"":" · tanpa irisan");
        if(tin!=null||dem!=null)m+="\n"+(tin!=null?"TIN "+tin.count()+" face":"")+(tin!=null&&dem!=null?" · ":"")+(dem!=null?"DEM "+dem.count()+" face":"");
        if(routes!=null)m+="\nRute: "+routes.lines.size()+" garis (2D)"+(routes.skipped>0?" · "+routes.skipped+" dilewati":"");
        if(!activeProject.isEmpty())m=activeProject+(dirty?" · belum disimpan":" · tersimpan")+"\n"+m;else if(hasProjectData()&&dirty)m="Proyek belum disimpan\n"+m;
        if(!measurements.isEmpty())m+="\nDigitasi: "+measurements.size()+" hasil";meta.setText(m);projectTitle.setText(activeProject.isEmpty()?(sample?"Pit contoh":"Workspace lokal"):activeProject);
        projectBtn.setEnabled(!busy&&!drawing);dataBtn.setEnabled(!busy&&!drawing);settingsBtn.setEnabled(!busy&&!drawing);analysisBtn.setEnabled(!busy&&!drawing);
        ar.setEnabled(!busy&&!drawing&&design!=null&&!sample&&crs!=null&&design.utmBounds()&&design.skipped==0&&plan.geometry.visibleCount(visible)>0);
        surfaceBtn.setEnabled(!busy&&!drawing);rasterBtn.setEnabled(!busy&&!drawing);filterBtn.setEnabled(!busy&&!drawing&&design!=null);layers.setEnabled(!busy&&!drawing&&design!=null);
        mapBtn.setEnabled(!busy&&!drawing);modeBtn.setEnabled(!busy&&!drawing&&(design!=null||activeSurface()!=null));panBtn.setEnabled(orbit&&!busy);panBtn.setText(panMode?"Orbit":"Geser");
        ui.nav(mapBtn,!orbit);ui.nav(modeBtn,orbit);ui.nav(projectBtn,false);ui.nav(dataBtn,false);ui.nav(ar,false);ui.nav(analysisBtn,false);
        ui.button(layers,false,false,true);ui.button(filterBtn,!window.all(),false,true);ui.button(rasterBtn,raster!=null&&rasterOn,false,true);ui.button(surfaceBtn,activeSurface()!=null&&orbit,false,true);
        measureBtn.setVisibility(orbit?View.GONE:View.VISIBLE);resultsBtn.setVisibility(orbit?View.GONE:View.VISIBLE);panBtn.setVisibility(orbit?View.VISIBLE:View.GONE);measureBtn.setEnabled(!busy&&!drawing&&canMeasure());resultsBtn.setEnabled(!busy&&!drawing);ui.button(measureBtn,drawing,!drawing,false);ui.button(resultsBtn,false,false,true);updateMeasureUi();progress.setVisibility(busy?View.VISIBLE:View.GONE);if(plan.selected!=null&&!visible.contains(plan.selected.layer))plan.select(null);updateSelectionUi();renderSidebar();
        syncLocation();
        message.setText(busy?workLabel:activeSurface()!=null&&orbit?(activeSurface().dem?"DEM sampel · bukan survei.":"TIN interpolasi · bukan breakline terikat.")+(sample?" · sintetis":""):sample?"Data sintetis · AR lapangan mati.":design==null?(raster==null?"DXF ASCII / STR biner. DWG belum didukung.":"Raster 2D · impor DXF / STR untuk overlay."):design.skipped>0?"Impor sebagian · AR mati.":!design.utmBounds()?"Koordinat di luar rentang UTM.":orbit?"Model string 3D · tanpa permukaan TIN.": raster!=null&&!raster.overlaps(design)?"Raster tidak beririsan dengan desain. Periksa CRS/cakupan.": "Denah lokal · AR bukan survei.");
    }
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);showPlan();}
    EditText number(String hint,Double initial){
        EditText e=new EditText(this);e.setTextSize(14);e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);e.setSingleLine(true);e.setHint(hint);
        if(initial!=null)e.setText(Double.toString(initial));return e;
    }
    double value(EditText e){return Double.parseDouble(e.getText().toString().trim());}
    void watch(EditText e,Runnable r){e.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){r.run();}public void afterTextChanged(Editable x){}});}
    boolean validRl(EditText low,EditText high){try{Geometry.Window.finite(value(low),value(high));return true;}catch(IllegalArgumentException e){return false;}}
    boolean validZone(EditText z){try{int n=Integer.parseInt(z.getText().toString().trim());return n>=1&&n<=60;}catch(IllegalArgumentException e){return false;}}

    void chooseElevation(){
        if(design==null||busy)return;
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(20),0,dp(20),0);
        EditText low=number("RL minimum (m)",window.all()?design.minZ:window.min),high=number("RL maksimum (m)",window.all()?design.maxZ:window.max);
        content.addView(low);content.addView(high);
        content.addView(button("Pilih RL garis desain",()->{
            List<DesignLevels.Level> levels=DesignLevels.find(design,visible);if(levels.isEmpty()){toast("Tidak ada garis horizontal pada layer aktif");return;}
            String[] options=new String[levels.size()];for(int i=0;i<options.length;i++){DesignLevels.Level l=levels.get(i);options[i]=String.format(Locale.US,"RL %.2f m · %d segmen",l.rl,l.count);}
            new AlertDialog.Builder(this).setTitle("Elevasi garis horizontal (±0,25 m)").setItems(options,(d,i)->{
                double z=levels.get(i).rl;low.setText(Double.toString(z-.25));high.setText(Double.toString(z+.25));
            }).setNegativeButton("Batal",null).show();
        }),new LinearLayout.LayoutParams(-1,dp(48)));
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Filter elevasi RL").setMessage("Segmen yang melintasi batas dipotong pada nilai RL; file asli tidak berubah. GeoJSON 2D tidak difilter.").setView(content)
            .setNegativeButton("Batal",null).setNeutralButton("Semua RL",(x,y)->{window=Geometry.Window.ALL;plan.setWindow(window);changed();refresh();}).setPositiveButton("Terapkan",null).create();
        d.setOnShowListener(x->{Button apply=d.getButton(AlertDialog.BUTTON_POSITIVE);Runnable validation=()->{boolean ok=validRl(low,high);apply.setEnabled(ok);high.setError(ok?null:"RL minimum ≤ maksimum, angka valid");};watch(low,validation);watch(high,validation);validation.run();apply.setOnClickListener(v->{
            try{window=Geometry.Window.finite(value(low),value(high));plan.setWindow(window);changed();refresh();d.dismiss();}catch(IllegalArgumentException err){high.setError("RL minimum ≤ maksimum, angka valid");}
        });});d.show();
    }
    void chooseCrs(){
        if(busy||drawing)return;
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(24),dp(8),dp(24),0);
        EditText z=new EditText(this);z.setInputType(InputType.TYPE_CLASS_NUMBER);z.setHint("Zona 1–60");if(crs!=null)z.setText(""+crs.zone);content.addView(z);
        RadioGroup rg=new RadioGroup(this);rg.setOrientation(RadioGroup.VERTICAL);RadioButton n=new RadioButton(this);n.setId(View.generateViewId());n.setText("Utara (N)");rg.addView(n);RadioButton s=new RadioButton(this);s.setId(View.generateViewId());s.setText("Selatan (S)");rg.addView(s);if(crs!=null)rg.check(crs.south?s.getId():n.getId());content.addView(rg);
        CheckBox ack=new CheckBox(this);ack.setText("Datum horizontal WGS84, satuan meter. Z mengikuti datum vertikal desain.");content.addView(ack);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Sistem koordinat desain").setView(content).setNegativeButton("Batal",null).setPositiveButton("Gunakan",null).create();
        dialog.setOnShowListener(x->{Button applyButton=dialog.getButton(AlertDialog.BUTTON_POSITIVE);Runnable validation=()->{boolean ok=validZone(z);applyButton.setEnabled(ok&&ack.isChecked()&&rg.getCheckedRadioButtonId()!=-1);z.setError(ok||z.getText().length()==0?null:"Zona UTM 1–60");};watch(z,validation);ack.setOnCheckedChangeListener((v,on)->validation.run());rg.setOnCheckedChangeListener((v,id)->validation.run());validation.run();applyButton.setOnClickListener(v->{
            try{
                if(!ack.isChecked()||rg.getCheckedRadioButtonId()==-1)throw new IllegalArgumentException("Konfirmasi datum dan hemisfer");
                Utm.Crs next=new Utm.Crs(Integer.parseInt(z.getText().toString().trim()),rg.getCheckedRadioButtonId()==s.getId());
                boolean reset=sample||crs==null||next.epsg()!=crs.epsg();
                Runnable apply=()->{
                    if(reset){resetMeasurements();datasets.clear();design=null;routes=null;resetSurfaces();raster=null;rasterOn=true;rasterOpacity=75;orbit=false;panMode=false;visible.clear();colors.clear();name=routeName="";sample=false;window=Geometry.Window.ALL;activeProject="";remember("");}
                    crs=next;if(reset)source=SourceCoordinates.DEFAULT;plan.setData(design,routes,visible,window);plan.setRaster(raster,rasterOn,rasterOpacity);plan.setSurface(activeSurface(),texture);plan.setOrbit(orbit);plan.setStyles(colors,rlLabels);changed();refresh();dialog.dismiss();
                };
                if(reset&&hasProjectData())new AlertDialog.Builder(this).setTitle("Ganti sistem koordinat?").setMessage("Desain/rute/raster/digitasi aktif dikosongkan untuk mencegah reinterpretasi koordinat. Snapshot tersimpan tidak diubah.").setNegativeButton("Batal",null).setPositiveButton("Ganti",(a,b)->apply.run()).show();
                else apply.run();
            }catch(IllegalArgumentException e){z.setError("Masukkan zona 1–60, hemisfer dan konfirmasi datum");}
        });});dialog.show();
    }
    void chooseSource(){
        if(busy||drawing)return;
        if(crs==null||sample){toast("Tentukan UTM target proyek terlebih dahulu");chooseCrs();return;}
        new AlertDialog.Builder(this).setTitle("CRS sumber desain (DXF / STR)")
            .setItems(new String[]{"Global · UTM proyek","Global · WGS84 lat/lon (EPSG:4326)","Global · Web Mercator (EPSG:3857)","Lokal tambang · kalibrasi A/B/C"},(d,i)->{if(i==SourceCoordinates.LOCAL)localCrsDialog();else confirmSource(new SourceCoordinates(i,null));})
            .setNegativeButton("Batal",null).show();
    }
    void confirmSource(SourceCoordinates next){
        String detail=next.kind==SourceCoordinates.GEOGRAPHIC?"X = longitude, Y = latitude dalam derajat; Z tetap meter.":next.kind==SourceCoordinates.LOCAL?String.format(Locale.US,"Titik cek C: residual %.3f m. Hanya valid untuk area kontrol; datum vertikal tidak diubah.",next.residual):"Koordinat horizontal sumber dalam meter.";
        new AlertDialog.Builder(this).setTitle(next.title()).setMessage(detail+"\nPastikan CRS dan unit dari dokumen survei, bukan perkiraan angka. Impor baru saja; data lama tidak berubah.").setNegativeButton("Batal",null).setPositiveButton("Gunakan",(a,b)->{source=next;changed();refresh();}).show();
    }
    void localCrsDialog(){
        ScrollView scroll=new ScrollView(this);LinearLayout content=column();content.setPadding(dp(18),dp(5),dp(18),0);scroll.addView(content);
        EditText[] fields=new EditText[12];String[] labels={"Lokal X (m)","Lokal Y (m)","UTM E (m)","UTM N (m)"};
        for(int point=0;point<3;point++){labelLine(content,point==2?"C · titik cek independen":point==0?"A · kontrol":"B · kontrol");
            for(int j=0;j<4;j++){int k=point*4+j;fields[k]=number(labels[j],source.kind==SourceCoordinates.LOCAL?source.controls[k]:null);content.addView(fields[k]);}}
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Kalibrasi grid lokal tambang").setMessage("Target: "+crs.title()+". A/B menentukan translasi, rotasi dan skala. C memeriksa residual (maks 1 m). Gunakan titik survei yang diketahui.").setView(scroll).setNegativeButton("Batal",null).setPositiveButton("Periksa",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{double[] controls=new double[12];for(int i=0;i<12;i++)controls[i]=value(fields[i]);SourceCoordinates next=new SourceCoordinates(SourceCoordinates.LOCAL,controls);dialog.dismiss();confirmSource(next);}catch(IllegalArgumentException ex){fields[11].setError(ex.getMessage());toast(ex.getMessage());}}));dialog.show();
    }
    boolean locationView(){return plan!=null&&preview==null&&corePreview==null&&!orbit&&!sample&&crs!=null&&hasProjectData();}
    void syncLocation(){
        if(locationTracker==null||locateBtn==null)return;
        boolean show=locationView();locateBtn.setVisibility(show&&!drawing?View.VISIBLE:View.GONE);locStatus.setVisibility(show?View.VISIBLE:View.GONE);
        if(show&&foreground&&locationTracker.allowed())locationTracker.start();else{locationTracker.stop();locatePending=false;}
        updateLocation();
    }
    void locateUser(){
        if(!locationView())return;
        if(!locationTracker.allowed()){requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},26);return;}
        locatePending=true;syncLocation();
        if(!locationTracker.enabled()){locatePending=false;toast("Aktifkan lokasi perangkat; lokasi GPS / jaringan mungkin tidak tersedia");}
    }
    void updateLocation(){
        if(plan==null||locationTracker==null||locStatus==null)return;
        MapFix.Plotted plotted=null;String status="";
        if(locationView()){
            MapFix fix=locationTracker.validFix();
            if(!locationTracker.allowed())status="Lokasi belum diizinkan";
            else if(!locationTracker.enabled())status="Lokasi perangkat tidak tersedia";
            else if(fix==null)status="Menunggu lokasi aktual";
            else try{plotted=fix.project(crs,locationTracker.heading());status=(fix.mock?"Lokasi uji":fix.accuracy>30||!locationTracker.precise()?"Perkiraan":"Lokasi")+" ±"+Math.round(fix.accuracy)+" m";if(locatePending){plan.centerUser(plotted);locatePending=false;}if(!plan.userOnScreen(plotted))status+=" · di luar layar";}catch(IllegalArgumentException ex){status="Lokasi di luar zona UTM";locatePending=false;}
        }
        plan.setUserLocation(plotted);locStatus.setText(status);
    }
    void pick(int request){
        if(busy||drawing)return;if(crs==null||sample){toast("Pilih zona UTM desain terlebih dahulu");chooseCrs();return;}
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
        new AlertDialog.Builder(this).setTitle("Hapus semua desain?").setMessage(sample?"Contoh sintetis dan digitasi contoh dihapus. Snapshot tersimpan tetap ada.":"File asli tidak dihapus. Pengukuran tetap tersimpan.").setNegativeButton("Batal",null).setPositiveButton("Hapus",(d,w)->{
            datasets.clear();design=null;invalidateTin();orbit=dem!=null&&surfaceMode==2;panMode=false;visible.clear();colors.clear();name="";window=Geometry.Window.ALL;if(sample){resetMeasurements();crs=null;source=SourceCoordinates.DEFAULT;}sample=false;plan.setData(null,routes,visible,window);plan.setSurface(activeSurface(),texture);plan.setOrbit(orbit);plan.setStyles(colors,rlLabels);changed();refresh();
        }).show();
    }
    @Override public void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||busy)return;
        if(request==RASTER){if(data.getData()!=null)importRaster(data.getData());return;}
        if(request==DEM){if(data.getData()!=null)importDem(data.getData());return;}
        if(request!=DXF&&request!=ROUTE)return;
        List<Uri> uris=new ArrayList<>();
        if(request==DXF&&data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount();i++)uris.add(data.getClipData().getItemAt(i).getUri());}
        else if(data.getData()!=null)uris.add(data.getData());
        if(uris.isEmpty())return;
        if(uris.size()>32){toast("Maksimum 32 file per impor");return;}
        Utm.Crs selected=crs;SourceCoordinates selectedSource=source;
        Map<String,Design> previous=new LinkedHashMap<>(datasets);
        Set<String> oldLayers=design==null?Collections.emptySet():design.layers();
        beginWork(request==ROUTE?"Membaca GeoJSON…":"Membaca file desain…");executor.execute(()->{
            if(request==ROUTE){
                try{Uri u=uris.get(0);String file=filename(u);Design loaded=GeoRoutes.read(new String(readBytes(u),StandardCharsets.UTF_8),selected);
                    runOnUiThread(()->{if(isDestroyed())return;busy=false;routes=loaded;routeName=file;plan.setData(design,routes,visible,window);changed();refresh();});
                }catch(Exception ex){runOnUiThread(()->{if(isDestroyed())return;busy=false;refresh();report("Impor gagal",ex.getMessage());});}
                return;
            }
            List<String> errors=new ArrayList<>();int accepted=0;
            int index=0;for(Uri u:uris){
                workerStage("Membaca desain "+(++index)+" / "+uris.size()+"…");String file=filename(u);String ext=file.toLowerCase(Locale.ROOT);
                try{
                    if(!ext.endsWith(".str")&&!ext.endsWith(".dxf"))throw new IOException("Pilih DXF ASCII atau STR biner; DWG perlu konversi");
                    byte[] bytes=readBytes(u);
                    Design loaded=ext.endsWith(".str")?StrReader.read(bytes):DxfReader.read(new StringReader(new String(bytes,StandardCharsets.UTF_8)));
                    loaded=selectedSource.normalize(loaded,selected);
                    if(previous.containsKey(file))throw new IOException("Nama file sudah dimuat; hapus desain dahulu untuk mengganti");
                    if(previous.size()>=ProjectCodec.MAX_FILES)throw new IOException("Maksimum 128 file per proyek");
                    Map<String,Design> candidate=new LinkedHashMap<>(previous);candidate.put(file,loaded);
                    ProjectDesign.merge(candidate);previous.put(file,loaded);accepted++;
                }catch(Exception ex){errors.add(file+": "+ex.getMessage());}
            }
            final Design combined=previous.isEmpty()?null:ProjectDesign.merge(previous);
            final int ok=accepted;
            runOnUiThread(()->{
                if(isDestroyed())return;busy=false;
                if(ok>0){invalidateTin();datasets.clear();datasets.putAll(previous);design=combined;sample=false;name=datasets.size()+" file desain";
                    visible.retainAll(design.layers());for(String layer:design.layers())if(!oldLayers.contains(layer))visible.add(layer);
                    plan.setData(design,routes,visible,window);plan.setSurface(activeSurface(),texture);changed();
                }
                refresh();if(!errors.isEmpty())report(ok+" file ditambahkan · "+errors.size()+" gagal",android.text.TextUtils.join("\n",errors));
            });
        });
    }
    void report(String title,String text){new AlertDialog.Builder(this).setTitle(title).setMessage(text==null?"Format file tidak didukung":text).setPositiveButton("Tutup",null).show();}
    void loadExample(){if(busy)return;discardThen(this::example);}
    void example(){
        if(busy)return;resetMeasurements();activeProject="";remember("");colors.clear();datasets.clear();resetSurfaces();plan.setSurface(null,texture);raster=null;rasterOn=true;rasterOpacity=75;plan.setRaster(null,true,75);crs=new Utm.Crs(50,true);source=SourceCoordinates.DEFAULT;sample=true;routes=null;window=Geometry.Window.ALL;name="Pit sintetis";List<Design.StringLine> d=new ArrayList<>();
        for(int j=0;j<5;j++){
            List<Design.Vertex> p=new ArrayList<>();double r=110-j*16;
            for(int i=0;i<18;i++){double a=2*Math.PI*i/18;double f=1+.12*Math.sin(a*3);p.add(new Design.Vertex(500000+r*f*Math.cos(a),9100000+.72*r*f*Math.sin(a),130-j*10));}
            d.add(new Design.StringLine(j%2==0?"CREST":"TOE",p,true));
        }design=new Design(d,0,6);visible=new HashSet<>(design.layers());colors.put("CREST",0xff94a5b5);colors.put("TOE",0xffd2b779);plan.setData(design,null,visible,window);plan.setStyles(colors,rlLabels);changed();refresh();
    }
    SurfaceMesh activeSurface(){return surfaceMode==1?tin:surfaceMode==2?dem:null;}
    void resetSurfaces(){tin=dem=null;surfaceMode=0;texture=true;surfaceAr=false;}
    void invalidateTin(){tin=null;if(surfaceMode==1)surfaceMode=dem!=null?2:0;surfaceAr=false;}
    void chooseSurface(int mode){
        if(mode==1&&tin==null||mode==2&&dem==null){toast("Buat atau impor permukaan terlebih dahulu");return;}
        surfaceMode=mode;surfaceAr=false;orbit=mode!=0||design!=null&&orbit;panMode=false;
        plan.setSurface(activeSurface(),texture);plan.setOrbit(orbit);changed();refresh();
    }
    void surfaceMenu(){
        if(busy)return;
        String[] entries={"Buat TIN dari layer aktif","Impor DEM aktual","Tampilkan TIN desain","Tampilkan DEM aktual","Model string saja",texture?"Matikan tekstur GeoTIFF":"Aktifkan tekstur GeoTIFF",
            surfaceAr?"Matikan wireframe AR":"Aktifkan wireframe AR","Hitung cut & fill","Info permukaan","Hapus permukaan"};
        new AlertDialog.Builder(this).setTitle("Permukaan 3D").setItems(entries,(d,i)->{
            switch(i){
                case 0:buildTinDialog();break;
                case 1:demDialog();break;
                case 2:chooseSurface(1);break;
                case 3:chooseSurface(2);break;
                case 4:chooseSurface(0);break;
                case 5:texture=!texture;plan.setSurface(activeSurface(),texture);changed();refresh();break;
                case 6:
                    if(surfaceAr){surfaceAr=false;toast("Wireframe AR nonaktif");}
                    else if(activeSurface()==null||sample||design==null){toast("Pilih permukaan dan desain asli dahulu");}
                    else new AlertDialog.Builder(this).setTitle("Mesh AR perkiraan").setMessage("Tampilkan edge triangulasi berwarna amber melalui mode AR yang sudah dikalibrasi. Bukan permukaan terukur, tanpa occlusion atau tekstur kamera. Jangan digunakan untuk navigasi atau pekerjaan penggalian.")
                        .setNegativeButton("Batal",null).setPositiveButton("Aktifkan",(a,b)->{surfaceAr=true;toast("Wireframe AR aktif untuk sesi berikutnya");}).show();break;
                case 7:volumeDialog();break;
                case 8:report("Info permukaan",meshInfo(tin)+"\n\n"+meshInfo(dem));break;
                case 9:
                    new AlertDialog.Builder(this).setTitle("Hapus permukaan").setItems(new String[]{"TIN desain","DEM aktual"},(a,b)->{
                        if(b==0)invalidateTin();else{dem=null;if(surfaceMode==2)surfaceMode=tin!=null?1:0;surfaceAr=false;}
                        if(design==null&&activeSurface()==null)orbit=false;plan.setSurface(activeSurface(),texture);plan.setOrbit(orbit);changed();refresh();
                    }).setNegativeButton("Batal",null).show();break;
            }
        }).setNegativeButton("Tutup",null).show();
    }
    String meshInfo(SurfaceMesh m){
        if(m==null)return "Permukaan belum tersedia";
        return m.name+String.format(Locale.US,"\n%d face · %d vertex\nRL %.2f – %.2f m\nLuas XY %.2f m² · edge %.2f m\n%d face dilewati",m.count(),m.points.length,m.minZ,m.maxZ,m.area,m.maxEdge,m.skipped)+
            (m.dem?"\nDEM disampel; NoData pada node mengosongkan sel.":"\nDelaunay tanpa breakline paksa; max edge membatasi jembatan tetapi tidak menjamin batas pit.");
    }
    void buildTinDialog(){
        if(design==null||visible.isEmpty()){toast("Impor desain dan pilih layer dahulu");return;}
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(20),dp(8),dp(20),0);
        EditText edge=number("Maksimum edge horizontal (m)",tin==null?50d:tin.maxEdge);body.addView(edge);
        CheckBox ack=new CheckBox(this);ack.setText("Layer aktif berasal dari satu permukaan. TIN ini interpolasi, bukan triangulasi breakline terikat.");body.addView(ack);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Buat TIN desain").setMessage("Delaunay menggunakan vertex asli pada "+visible.size()+" layer aktif, semua RL. Face dengan edge melebihi batas dihapus; tidak mengisi lubang secara paksa.").setView(body).setNegativeButton("Batal",null).setPositiveButton("Buat",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{double max=value(edge);if(!Double.isFinite(max)||max<.1||max>5000||!ack.isChecked())throw new IllegalArgumentException();d.dismiss();buildTin(max);}
            catch(IllegalArgumentException e){edge.setError("Edge 0,1–5000 m dan konfirmasi diperlukan");}
        }));d.show();
    }
    void buildTin(double edge){
        Design source=design;Set<String> selected=new HashSet<>(visible);beginWork("Membangun TIN dari vertex aktif…");
        executor.execute(()->{try{SurfaceMesh result=SurfaceMesh.triangulate(source,selected,edge);runOnUiThread(()->{
            if(isDestroyed())return;busy=false;tin=result;chooseSurface(1);toast(result.count()+" face TIN · perkiraan");
        });}catch(Exception e){runOnUiThread(()->{if(isDestroyed())return;busy=false;refresh();report("TIN gagal dibangun",e.getMessage());});}});
    }
    void demDialog(){
        if(crs==null||sample){toast("Pilih zona UTM proyek terlebih dahulu");chooseCrs();return;}
        new AlertDialog.Builder(this).setTitle("Impor DEM aktual").setMessage("Pilih GeoTIFF Int16/UInt16 atau Float32 satu band, CRS UTM proyek. Nilai harus sudah berupa RL dalam meter pada datum vertikal yang sama dengan desain (bukan DN, geoid berbeda atau scale/offset). DEM disampel hingga 150 px per sisi; hasil volume hanya perkiraan.")
            .setNegativeButton("Batal",null).setPositiveButton("Konfirmasi & pilih",(d,w)->pick(DEM)).show();
    }
    void importDem(Uri uri){
        if(crs==null||sample||busy)return;int epsg=crs.epsg();DeviceProfile profile=new DeviceProfile(this);int side=profile.lowRam||profile.memory<128?96:150;
        beginWork("Menyalin file DEM…");executor.execute(()->{
            File temp=null;try{String name=filename(uri);String ext=name.toLowerCase(Locale.ROOT);
                if(!ext.endsWith(".tif")&&!ext.endsWith(".tiff"))throw new IOException("Pilih GeoTIFF DEM .tif / .tiff");
                temp=File.createTempFile("dem-", ".tif",getCacheDir());
                try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(temp)){
                    if(in==null)throw new IOException("File tidak dapat dibuka");byte[] buf=new byte[65536];long total=0;int n;
                    while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("Impor dibatalkan");if((total+=n)>GeoTiffReader.MAX_FILE)throw new IOException("Batas GeoTIFF 512 MiB");out.write(buf,0,n);}
                }
                workerStage("Membaca DEM dan membentuk mesh…");SurfaceMesh m=GeoTiffReader.readDem(temp,name,epsg,side);
                runOnUiThread(()->{if(isDestroyed())return;busy=false;dem=m;chooseSurface(2);toast(m.count()+" face DEM sampel");});
            }catch(Exception ex){runOnUiThread(()->{if(isDestroyed())return;busy=false;refresh();report("Impor DEM gagal",ex.getMessage());});}
            finally{if(temp!=null)temp.delete();}
        });
    }
    void volumeDialog(){
        if(busy)return;
        if(tin==null||dem==null){report("Cut & fill","Buat TIN desain dan impor DEM aktual terlebih dahulu.");return;}
        new AlertDialog.Builder(this).setTitle("Estimasi cut & fill").setMessage("Hitung pada irisan XY kedua mesh (semua RL, mengabaikan filter tampilan). Cut = aktual di atas desain, fill = aktual di bawah desain. TIN tidak mengikat breakline, DEM disampel; hasil bukan volume survei. Pastikan datum vertikal sama dan pilih hanya satu permukaan desain.")
            .setNegativeButton("Batal",null).setPositiveButton("Hitung",(d,w)->{
                SurfaceMesh a=tin,b=dem;beginWork("Menghitung irisan mesh cut & fill…");executor.execute(()->{try{
                    SurfaceVolume r=SurfaceVolume.compare(a,b);runOnUiThread(()->{if(isDestroyed())return;busy=false;refresh();report("Estimasi cut & fill",
                        String.format(Locale.US,"CUT    %,.2f m³\nFILL   %,.2f m³\nNET CUT  %,.2f m³\n\nIrisan valid %,.2f m²\n%.1f%% area TIN desain / %.1f%% area DEM\n%d pasangan face beririsan\n\nHanya area irisan, tanpa ekstrapolasi. Hasil dari mesh sampel/interpolasi, bukan volume survei.",r.cut,r.fill,r.cut-r.fill,r.area,r.area/r.designArea*100,r.area/r.actualArea*100,r.pairs));});
                }catch(Exception e){runOnUiThread(()->{if(isDestroyed())return;busy=false;refresh();report("Volume tidak tersedia",e.getMessage());});}});
            }).show();
    }
    void sectionProfile(DigitizedShape line){
        SurfaceMesh t=tin,d=dem;if(t==null&&d==null){toast("Buat TIN atau impor DEM dahulu");return;}
        beginWork("Menghitung penampang sepanjang garis…");executor.execute(()->{
            try{
                SurfaceSection a=t==null?null:SurfaceSection.from(line,t),b=d==null?null:SurfaceSection.from(line,d);
                runOnUiThread(()->{if(isDestroyed())return;busy=false;refresh();
                    if((a==null||a.spans.isEmpty())&&(b==null||b.spans.isEmpty())){report("Profil elevasi","Garis tidak beririsan dengan permukaan.");return;}
                    LinearLayout content=column();content.setPadding(dp(16),dp(8),dp(16),dp(12));
                    SectionChart plot=new SectionChart(this,a,b,ui);content.addView(plot,new LinearLayout.LayoutParams(-1,dp(220)));
                    if(a!=null)content.addView(txt(sectionInfo("TIN desain",a),13,ui.accent,false));
                    if(b!=null)content.addView(txt(sectionInfo("DEM aktual",b),13,ui.light?0xff4c732e:0xffb7e18e,false));
                    content.addView(txt("Sumbu X: jarak grid horizontal (m) · Y: RL (m). Celah = tanpa data. Permukaan sampel/interpolasi; bukan profil survei.",12,ui.secondary,false));
                    new AlertDialog.Builder(this).setTitle("Profil elevasi · "+line.name).setView(content).setPositiveButton("Tutup",null).show();
                });
            }catch(Exception e){runOnUiThread(()->{if(isDestroyed())return;busy=false;refresh();report("Profil gagal",e.getMessage());});}
        });
    }
    String sectionInfo(String label,SurfaceSection s){
        return s.spans.isEmpty()?label+" · tidak beririsan":String.format(Locale.US,"%s · RL %.2f – %.2f m · cakupan %.1f%%",label,s.min,s.max,Math.min(100,100*s.covered/s.length));
    }
    void rasterMenu(){
        if(busy)return;
        if(raster==null){new AlertDialog.Builder(this).setTitle("Layer GeoTIFF").setMessage("Raster georeferensi tampil di bawah desain DXF / STR pada denah 2D. Pilih WGS84 UTM yang sama dengan desain. BigTIFF dan reproyeksi otomatis belum tersedia.")
            .setNegativeButton("Tutup",null).setPositiveButton("Impor GeoTIFF",(d,w)->pick(RASTER)).show();return;}
        new AlertDialog.Builder(this).setTitle("Layer GeoTIFF").setItems(new String[]{"Info raster",rasterOn?"Sembunyikan raster":"Tampilkan raster","Opasitas raster","Fit raster","Ganti GeoTIFF","Hapus raster"},(d,w)->{
            if(w==0)report("GeoTIFF",infoRaster());
            else if(w==1){rasterOn=!rasterOn;plan.setRaster(raster,rasterOn,rasterOpacity);changed();refresh();}
            else if(w==2)rasterOpacityDialog();
            else if(w==3){orbit=false;panMode=false;rasterOn=true;plan.setRaster(raster,true,rasterOpacity);plan.fitRaster();changed();refresh();}
            else if(w==4)pick(RASTER);
            else new AlertDialog.Builder(this).setTitle("Hapus raster dari proyek?").setMessage("File GeoTIFF asli tidak dihapus.").setNegativeButton("Batal",null).setPositiveButton("Hapus",(a,b)->{raster=null;plan.setRaster(null,false,rasterOpacity);changed();refresh();}).show();
        }).setNegativeButton("Tutup",null).show();
    }
    String infoRaster(){
        return raster.name+"\nEPSG:"+raster.epsg+String.format(Locale.US," · %.3f × %.3f m/pixel\nPreview %d × %d dari %d × %d pixel\nE %.2f – %.2f m\nN %.2f – %.2f m",raster.pixelE(),raster.pixelN(),raster.width,raster.height,raster.sourceWidth,raster.sourceHeight,raster.minE,raster.maxE,raster.minN,raster.maxN)+
            (raster.overlaps(design)?"":"\nCakupan tidak beririsan dengan desain.")+"\nLayer 2D. Tidak digunakan sebagai elevasi AR.";
    }
    void rasterOpacityDialog(){
        int before=rasterOpacity;LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(20),dp(8),dp(20),0);
        TextView amount=txt(before+"%",16,ui.accent,true);body.addView(amount);SeekBar bar=new SeekBar(this);bar.setMax(100);bar.setProgress(before);body.addView(bar);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int v,boolean user){amount.setText(v+"%");plan.setRaster(raster,rasterOn,v);}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Opasitas raster").setView(body).setNegativeButton("Batal",(a,b)->plan.setRaster(raster,rasterOn,before)).setPositiveButton("Terapkan",(a,b)->{rasterOpacity=bar.getProgress();plan.setRaster(raster,rasterOn,rasterOpacity);changed();refresh();}).create();
        d.setOnCancelListener(x->plan.setRaster(raster,rasterOn,before));d.show();
    }
    static int[] decodeJpeg(byte[] data,int width,int height)throws IOException{
        android.graphics.BitmapFactory.Options opts=new android.graphics.BitmapFactory.Options();opts.inJustDecodeBounds=true;
        android.graphics.BitmapFactory.decodeByteArray(data,0,data.length,opts);
        if(opts.outWidth!=width||opts.outHeight!=height)throw new IOException("Dimensi JPEG tile tidak sesuai");
        opts.inJustDecodeBounds=false;opts.inPreferredConfig=android.graphics.Bitmap.Config.ARGB_8888;
        android.graphics.Bitmap bmp=android.graphics.BitmapFactory.decodeByteArray(data,0,data.length,opts);
        if(bmp==null)throw new IOException("JPEG tile gagal didecode");
        try{int[] pixels=new int[width*height];bmp.getPixels(pixels,0,width,0,0,width,height);return pixels;}
        finally{bmp.recycle();}
    }
    void importRaster(Uri uri){
        if(crs==null||sample||busy)return;
        int epsg=crs.epsg();DeviceProfile profile=new DeviceProfile(this);int side=profile.importSide();
        beginWork("Menyalin file GeoTIFF…");executor.execute(()->{
            File temp=null;
            try{
                String file=filename(uri);String ext=file.toLowerCase(Locale.ROOT);
                if(!ext.endsWith(".tif")&&!ext.endsWith(".tiff"))throw new IOException("Pilih file .tif / .tiff yang memiliki GeoKeys");
                temp=File.createTempFile("geo-", ".tif",getCacheDir());
                try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(temp)){
                    if(in==null)throw new IOException("File tidak dapat dibuka");byte[] buf=new byte[65536];int n;long total=0;
                    while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("Impor dibatalkan");if((total+=n)>GeoTiffReader.MAX_FILE)throw new IOException("Maksimum GeoTIFF 512 MiB");out.write(buf,0,n);}
                }
                workerStage("Memvalidasi CRS dan membaca preview GeoTIFF…");GeoRaster loaded=GeoTiffReader.read(temp,file,epsg,side,MainActivity::decodeJpeg);
                runOnUiThread(()->{if(isDestroyed())return;busy=false;raster=loaded;rasterOn=true;orbit=false;panMode=false;plan.setRaster(raster,true,rasterOpacity);plan.setOrbit(false);if(design==null&&routes==null)plan.fitRaster();changed();refresh();
                    if(!raster.overlaps(design))report("GeoTIFF tidak beririsan","CRS sama, tetapi cakupan raster dan desain tidak beririsan. Periksa area/cakupan. Gunakan Fit raster pada menu GeoTIFF.");else toast("GeoTIFF dimuat pada koordinat asli");});
            }catch(Exception ex){runOnUiThread(()->{if(isDestroyed())return;busy=false;refresh();report("Impor GeoTIFF gagal",ex.getMessage());});}
            finally{if(temp!=null)temp.delete();}
        });
    }
    void chooseLayers(){
        if(design==null||busy)return;
        Set<String> all=design.layers();Set<String> draft=new HashSet<>(visible);Map<String,Integer> draftColors=new HashMap<>(colors);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(4),dp(16),0);
        EditText search=new EditText(this);search.setSingleLine(true);search.setHint("Cari file / layer");search.setTextSize(14);body.addView(search);
        LinearLayout buttons=row();body.addView(buttons);
        ScrollView scroll=new ScrollView(this);LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);scroll.addView(list);body.addView(scroll,new LinearLayout.LayoutParams(-1,dp(Math.max(90,Math.min(300,getResources().getConfiguration().screenHeightDp/2-70)))));
        Runnable build=()->{
            list.removeAllViews();String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);
            Map<String,List<String>> groups=new LinkedHashMap<>();
            for(String l:all)if(l.toLowerCase(Locale.ROOT).contains(q)){
                int slash=l.indexOf(" / ");String file=slash>=0?l.substring(0,slash):"Desain";
                groups.computeIfAbsent(file,k->new ArrayList<>()).add(l);
            }
            for(Map.Entry<String,List<String>> g:groups.entrySet()){
                CheckBox head=new CheckBox(this);head.setText(g.getKey());head.setTextColor(ui.accent);head.setTextSize(13);head.setChecked(draft.containsAll(g.getValue()));list.addView(head);
                List<CheckBox> checks=new ArrayList<>();
                for(String l:g.getValue()){
                    CheckBox box=new CheckBox(this);int slash=l.indexOf(" / ");box.setText(slash<0?l:l.substring(slash+3));box.setPadding(dp(16),0,0,0);box.setTextSize(13);box.setChecked(draft.contains(l));
                    box.setOnCheckedChangeListener((v,on)->{if(on)draft.add(l);else draft.remove(l);head.setChecked(draft.containsAll(g.getValue()));});
                    checks.add(box);LinearLayout lr=row();lr.setGravity(Gravity.CENTER_VERTICAL);lr.addView(box,new LinearLayout.LayoutParams(0,-2,1));
                    Button swatch=button("●",()->{});swatch.setTextColor(LayerStyle.color(l,draftColors));swatch.setContentDescription("Warna "+l);
                    swatch.setOnClickListener(v->{String[] palette=new String[LayerStyle.NAMES.length+1];palette[0]="Otomatis";System.arraycopy(LayerStyle.NAMES,0,palette,1,LayerStyle.NAMES.length);
                        new AlertDialog.Builder(this).setTitle("Warna layer").setItems(palette,(dlg,which)->{
                            if(which==0)draftColors.remove(l);else draftColors.put(l,LayerStyle.PALETTE[which-1]);swatch.setTextColor(LayerStyle.color(l,draftColors));
                        }).show();});
                    lr.addView(swatch,new LinearLayout.LayoutParams(dp(48),dp(48)));list.addView(lr);
                }
                head.setOnClickListener(w->{boolean enable=head.isChecked();for(CheckBox box:checks)box.setChecked(enable);});
            }
            if(groups.isEmpty())list.addView(txt("Tidak ada layer yang cocok",13,ui.text,false));
        };
        addButton(buttons,button("Pilih semua",()->{draft.addAll(all);build.run();}));addButton(buttons,button("Sembunyikan",()->{draft.clear();build.run();}));
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){build.run();}public void afterTextChanged(Editable e){}});
        build.run();
        AlertDialog sheet=new AlertDialog.Builder(this).setTitle("Layer desain").setView(body).setNegativeButton("Batal",null).setPositiveButton("Terapkan",(d,w)->{
            if(!visible.equals(draft)&&tin!=null){invalidateTin();plan.setSurface(activeSurface(),texture);toast("Layer berubah; buat ulang TIN desain.");}
            visible.clear();visible.addAll(draft);colors.clear();colors.putAll(draftColors);plan.setStyles(colors,rlLabels);changed();refresh();
        }).create();sheet.show();if(!wide&&sheet.getWindow()!=null){sheet.getWindow().setGravity(Gravity.BOTTOM);sheet.getWindow().setLayout(-1,-2);if(reduceMotion)sheet.getWindow().setWindowAnimations(0);}
    }
    boolean visualJoins;
    void requestAr(){
        if(!ar.isEnabled())return;
        DeviceProfile profile=new DeviceProfile(this);
        if(!profile.rear){report("Kamera tidak tersedia","Gunakan 2D/3D tanpa kamera.");return;}
        CheckBox join=new CheckBox(this);
        join.setText("Sambungan visual XYZ ≤5 cm • hanya satu kandidat dalam file yang sama. Data asli tetap.");
        join.setChecked(visualJoins);
        join.setOnCheckedChangeListener((v,on)->visualJoins=on);
        new AlertDialog.Builder(this).setTitle("Mode tampilan kamera").setView(join)
            .setItems(new String[]{"ARCore · A dan B, verifikasi C opsional","GNSS + orientasi · pratinjau sensor","Simulasi manual · tanpa GPS / kompas"},(d,w)->{if(w==0)controlDialog();else if(w==1)sensorDialog();else manualDialog();})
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
        CheckBox checkC=new CheckBox(this);checkC.setText("Verifikasi dengan titik C independen");panel.addView(checkC);
        LinearLayout extra=new LinearLayout(this);extra.setOrientation(LinearLayout.VERTICAL);
        EditText ce=number("C — Easting",null),cn=number("C — Northing",null),cz=number("C — RL",null);
        TextView hint=new TextView(this);hint.setText("C minimal 1 m dari garis AB, maksimal 8 m horizontal dari A. Selisih 3D maksimum 25 cm untuk pratinjau.");
        extra.addView(hint);extra.addView(ce);extra.addView(cn);extra.addView(cz);panel.addView(extra);
        extra.setVisibility(View.GONE);checkC.setOnCheckedChangeListener((button,on)->extra.setVisibility(on?View.VISIBLE:View.GONE));
        CheckBox ack=new CheckBox(this);ack.setText("Semua kontrol adalah titik fisik yang diketahui pada CRS/RL desain. Saya berada di area aman. Pratinjau bukan survei.");panel.addView(ack);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Kalibrasi ARCore")
            .setMessage("Masukkan dua koordinat kontrol pada permukaan yang terlihat. Jarak horizontal 2–8 m. Setelah kamera terbuka tekan titik fisik A, B, lalu C jika dipilih.").setView(scroll)
            .setNegativeButton("Batal",null).setPositiveButton("Buka",null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                Design.Vertex a=new Design.Vertex(value(ae),value(an),value(az)),b=new Design.Vertex(value(be),value(bn),value(bz));
                if(a.e<100000||a.e>900000||b.e<100000||b.e>900000||a.n<0||a.n>10000000||b.n<0||b.n>10000000||Math.abs(a.z)>10000||Math.abs(b.z)>10000)throw new IllegalArgumentException("Periksa koordinat UTM dan RL");
                Design.Vertex third=checkC.isChecked()?new Design.Vertex(value(ce),value(cn),value(cz)):null;
                ControlAlignment c=new ControlAlignment(a,b,third);if(!c.near(design))throw new IllegalArgumentException("Titik A harus dekat desain");
                if(!ack.isChecked())throw new IllegalArgumentException("Konfirmasi kontrol diperlukan");
                pendingControl=c;d.dismiss();askPermission();
            }catch(IllegalArgumentException e){toast(e instanceof NumberFormatException?"Lengkapi koordinat setiap titik dengan angka":e.getMessage());}
        }));d.show();
    }
    void openCore(boolean userRequested){
        if(pendingControl==null||design==null||sample||corePreview!=null)return;
        com.google.ar.core.Session session=null;
        try{
            com.google.ar.core.ArCoreApk.InstallStatus status=com.google.ar.core.ArCoreApk.getInstance().requestInstall(this,userRequested);
            if(status==com.google.ar.core.ArCoreApk.InstallStatus.INSTALL_REQUESTED){installPending=true;return;}
            installPending=false;session=new com.google.ar.core.Session(this);
            com.google.ar.core.Config cfg=session.getConfig();cfg.setPlaneFindingMode(com.google.ar.core.Config.PlaneFindingMode.HORIZONTAL);cfg.setFocusMode(com.google.ar.core.Config.FocusMode.AUTO);
            boolean depth=session.isDepthModeSupported(com.google.ar.core.Config.DepthMode.AUTOMATIC);
            if(depth)cfg.setDepthMode(com.google.ar.core.Config.DepthMode.AUTOMATIC);
            try{session.configure(cfg);}catch(RuntimeException failure){if(!depth)throw failure;depth=false;cfg.setDepthMode(com.google.ar.core.Config.DepthMode.DISABLED);session.configure(cfg);}
            locationTracker.stop();locatePending=false;corePreview=new CorePreview(this,session,pendingControl,design,visible,window,colors,rlLabels,surfaceAr?activeSurface():null,depth,visualJoins,this::showPlan);setContentView(corePreview);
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
        super.onRequestPermissionsResult(r,p,g);if(r==26){if(locationTracker.allowed())locateUser();else syncLocation();return;}if(r==PERMISSIONS){if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED&&(pendingManual!=null||pendingControl!=null||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED))openAr();else toast("Izin kamera / lokasi yang diperlukan belum diberikan");}
    }
    void openAr(){if(design==null||sample||crs==null||preview!=null||corePreview!=null)return;if(pendingControl!=null){openCore(true);return;}locationTracker.stop();locatePending=false;preview=new ArPreview(this,design,visible,crs,pendingRl,window,pendingManual,colors,rlLabels,surfaceAr?activeSurface():null,visualJoins,this::showPlan);setContentView(preview);preview.start();}
    void toast(String t){Toast.makeText(this,t,Toast.LENGTH_LONG).show();}
    @Override public void onBackPressed(){if(preview!=null||corePreview!=null)showPlan();else if(busy)toast("Tunggu proses selesai");else if(drawing)cancelMeasureDialog();else if(dirty&&(hasProjectData()||!activeProject.isEmpty()))discardThen(()->finish());else super.onBackPressed();}
    @Override protected void onPause(){foreground=false;if(locationTracker!=null)locationTracker.stop();if(preview!=null)preview.stop();if(corePreview!=null)corePreview.stop();super.onPause();}
    @Override protected void onResume(){super.onResume();foreground=true;if(installPending){installPending=false;openCore(false);}else if((preview!=null&&!preview.running)||(corePreview!=null&&!corePreview.running))showPlan();else syncLocation();}
    @Override protected void onDestroy(){if(locationTracker!=null)locationTracker.stop();if(preview!=null)preview.stop();if(corePreview!=null)corePreview.stop();executor.shutdownNow();super.onDestroy();}
}
