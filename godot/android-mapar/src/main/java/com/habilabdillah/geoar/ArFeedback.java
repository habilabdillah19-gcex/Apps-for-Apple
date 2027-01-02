package com.habilabdillah.geoar;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;

/** Short, opt-in stereo directional cue. It is not location-aware 3D audio or obstacle guidance. */
final class ArFeedback {
    private final Handler main=new Handler(Looper.getMainLooper());
    private AudioTrack track;
    void play(int side,boolean arrived){
        stop();
        try{
            int rate=24000,n=arrived?8640:4320;
            short[] pcm=new short[n*2];
            double l=side>0?.25:1,r=side<0?.25:1;
            for(int i=0;i<n;i++){
                double t=i/(double)rate,local=arrived?t%.18:t;
                double env=Math.min(1,local/.018)*Math.max(0,Math.min(1,(.18-local)/.040));
                double f=arrived&&t>.18?740:520;
                double sample=1800*env*Math.sin(2*Math.PI*f*t);
                pcm[2*i]=(short)(sample*l);pcm[2*i+1]=(short)(sample*r);
            }
            AudioTrack a=new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length*2).build();
            track=a;
            if(a.getState()!=AudioTrack.STATE_INITIALIZED||a.write(pcm,0,pcm.length)!=pcm.length){stop();return;}
            a.play();main.postDelayed(()->{if(track==a)stop();},arrived?420:230);
        }catch(RuntimeException ignored){stop();}
    }
    void stop(){
        main.removeCallbacksAndMessages(null);
        AudioTrack a=track;track=null;
        if(a!=null){try{a.stop();}catch(RuntimeException ignored){}a.release();}
    }
}
