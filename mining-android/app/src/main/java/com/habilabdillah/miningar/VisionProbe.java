package com.habilabdillah.miningar;

import android.media.Image;
import android.os.SystemClock;
import com.google.ar.core.Frame;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Copy a bounded Y sample from the live frame, close Image immediately, process off GL thread.
 * At most one job in flight; stale results are never presented as current camera quality. */
final class VisionProbe {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicBoolean busy=new AtomicBoolean();
    private volatile String result="";
    private volatile long resultTime;
    private long lastRequest;
    void sample(Frame frame,long now){
        if(now-lastRequest<1000||!busy.compareAndSet(false,true))return;
        lastRequest=now;
        VisionQuality.Sample s;
        try(Image im=frame.acquireCameraImage()){s=VisionQuality.sample(im);}
        catch(Exception|LinkageError e){busy.set(false);return;}
        if(s==null){busy.set(false);return;}
        try{
            worker.execute(()->{
                try{VisionQuality.Result quality=VisionQuality.analyse(s.gray,s.w,s.h);
                    result=quality==null?"OpenCV: diagnostik tidak tersedia":quality.text();resultTime=SystemClock.uptimeMillis();}
                catch(RuntimeException|LinkageError e){result="OpenCV: diagnostik tidak tersedia";resultTime=SystemClock.uptimeMillis();}
                finally{busy.set(false);}
            });
        }catch(RejectedExecutionException e){busy.set(false);}
    }
    String status(long now){return resultTime!=0&&now-resultTime<2500?result:"Kamera: menunggu diagnostik";}
    void close(){worker.shutdownNow();}
}
