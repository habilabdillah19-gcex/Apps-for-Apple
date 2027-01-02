package com.habilabdillah.geoar;

import android.app.Activity;
import android.view.Choreographer;
import java.util.*;

/** AR layer drawn by the Godot project (adegan/lapisan_ar.tscn). This side only says what stands where, once per screen frame. */
final class GodotScene implements Layer3D,Choreographer.FrameCallback {
    interface Size {int width();int height();}
    private static final long FRAME_NANOS=15_000_000L;
    private static int numbers=0;
    private final int number=++numbers,path;
    private final Activity activity;private final Scene3D.Source source;private final Size size;private final Runnable failure;
    private final float[] camera=new float[16];private final double[] projection=new double[16];
    private boolean running,closed;private long last,startedAt,sent,restUntil;

    GodotScene(Activity activity,Scene3D.Source source,Size size,Runnable failure){
        this.activity=activity;this.source=source;this.size=size;this.failure=failure;
        path=Ar3dPlan.tint(activity.getSharedPreferences("geoar",Activity.MODE_PRIVATE).getString("pathColour","mint"));
    }
    @Override public Map<String,Float> advance(){return GodotPacket.ADVANCE;}
    @Override public boolean ready(){return running&&GodotLink.drawn()==number;}
    @Override public void start(){
        if(running||closed)return;
        if(!GodotLink.start(activity)){closed=true;failure.run();return;}
        running=true;startedAt=System.nanoTime();GodotLink.show(GodotPacket.empty(number));GodotLink.arOpen(true);
        Choreographer.getInstance().postFrameCallback(this);
    }
    @Override public void close(){
        if(closed)return;closed=true;if(!running)return;
        running=false;Choreographer.getInstance().removeFrameCallback(this);GodotLink.show(null);GodotLink.arOpen(false);
    }
    @Override public void doFrame(long now){
        if(!running)return;Choreographer.getInstance().postFrameCallback(this);
        // A device that is far behind gets a rest between pictures. Without it the screen stops answering touches.
        long taken=GodotLink.takenAt-sent;if(taken<0)return;
        if(sent!=0){restUntil=now+Ar3dPlan.rest(taken);sent=0;}
        if(now-last<FRAME_NANOS||now<restUntil)return;last=now;
        Ar3dPlan plan=new Ar3dPlan();
        boolean shown=source.frame(plan,camera,projection,(now-startedAt)/1e9,size.width(),size.height());
        GodotLink.show(shown?GodotPacket.pack(number,path,plan,camera,projection):GodotPacket.empty(number));sent=System.nanoTime();
    }
}
