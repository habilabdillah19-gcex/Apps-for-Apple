package com.habilabdillah.miningar;
import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
import android.view.Gravity;
import com.google.android.gms.ads.*;
public final class AdTestActivity extends Activity {
    private AdView banner;
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);body.setGravity(Gravity.CENTER);
        TextView msg=new TextView(this);msg.setText("AdMob • banner uji Google");msg.setTextSize(19);
        body.addView(msg);
        Button load=new Button(this);load.setText("Muat iklan uji melalui internet");body.addView(load);
        Button back=new Button(this);back.setText("Kembali");back.setOnClickListener(v->finish());body.addView(back);
        FrameLayout slot=new FrameLayout(this);body.addView(slot);
        load.setOnClickListener(v->{
            load.setEnabled(false);msg.setText("Memuat banner uji…");
            MobileAds.initialize(this,result->runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                banner=new AdView(this);banner.setAdSize(AdSize.BANNER);
                banner.setAdUnitId("ca-app-pub-3940256099942544/6300978111");
                banner.setAdListener(new AdListener(){
                    @Override public void onAdLoaded(){msg.setText("AdMob • banner uji dimuat");}
                    @Override public void onAdFailedToLoad(LoadAdError e){
                        msg.setText("Gagal memuat banner uji ("+e.getCode()+")");
                        slot.removeAllViews();banner.destroy();banner=null;load.setEnabled(true);
                    }
                });
                slot.addView(banner);banner.loadAd(new AdRequest.Builder().build());
            }));
        });
        setContentView(body);
    }
    @Override protected void onPause(){if(banner!=null)banner.pause();super.onPause();}
    @Override protected void onResume(){super.onResume();if(banner!=null)banner.resume();}
    @Override protected void onDestroy(){if(banner!=null)banner.destroy();super.onDestroy();}
}
