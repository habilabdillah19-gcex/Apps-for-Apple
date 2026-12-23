package com.habilabdillah.geoar;

import android.content.*;
import java.io.File;

/** Route is private durable data; frequent progress writes are small and separate. */
final class NavCheckpoint {
    static final String PREF="mapar-nav-session";
    static synchronized void save(Context context,Network.Route route,Network.Place dest,boolean walking,double progress,int journey)throws Exception{
        String text=RouteFiles.saved(route,dest,walking).toString();
        if(text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>JourneyStore.LEG_LIMIT)throw new IllegalArgumentException("Segment too large");
        RoadPack.write(new File(context.getFilesDir(),"navigation.geojson"),text);
        SharedPreferences p=prefs(context);
        p.edit().putLong("revision",p.getLong("revision",0)+1).putFloat("progress",(float)progress).putInt("journey",journey).putString("state","active").commit();
    }
    static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,Context.MODE_PRIVATE);}
    static synchronized RouteFiles.Loaded load(Context c)throws Exception{return RouteFiles.parse(RoadPack.load(new File(c.getFilesDir(),"navigation.geojson"),JourneyStore.LEG_LIMIT),true);}
    static synchronized void progress(Context c,double m){prefs(c).edit().putFloat("progress",(float)Math.max(0,m)).apply();}
    static synchronized void state(Context c,String state){prefs(c).edit().putString("state",state).apply();}
    static synchronized void clear(Context c){new File(c.getFilesDir(),"navigation.geojson").delete();prefs(c).edit().clear().apply();}
    static boolean resumable(Context c){String state=prefs(c).getString("state","");return (state.equals("active")||state.equals("paused"))&&new File(c.getFilesDir(),"navigation.geojson").isFile();}
}
