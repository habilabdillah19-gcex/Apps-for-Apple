package com.habilabdillah.geoar;

import android.app.Activity;
import android.content.Context;
import android.hardware.*;
import android.location.Location;
import android.os.SystemClock;

/** Direction the device faces, for the arrow on the map. Listens only while the map is visible; nothing is stored. */
final class HeadingSensor implements SensorEventListener {
    interface Listener {void onHeading(double degrees,boolean reliable);}
    private final Activity activity;private final SensorManager manager;private final Sensor sensor;private final Listener listener;
    private final float[] device=new float[9],screen=new float[9];
    private boolean on,shownReliable;private double declination,shown=Double.NaN;private long at;
    HeadingSensor(Activity a,Listener l){activity=a;listener=l;manager=(SensorManager)a.getSystemService(Context.SENSOR_SERVICE);sensor=manager==null?null:manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);}
    void set(boolean wanted){
        if(sensor==null||wanted==on)return;on=wanted;shown=Double.NaN;
        if(on)on=manager.registerListener(this,sensor,SensorManager.SENSOR_DELAY_UI);else manager.unregisterListener(this);
    }
    /** The compass shows magnetic north; the map shows true north. */
    void place(Location l){
        declination=new GeomagneticField((float)l.getLatitude(),(float)l.getLongitude(),l.hasAltitude()?(float)l.getAltitude():0,System.currentTimeMillis()).getDeclination();
    }
    /** The next reading is always reported, for a map style that was loaded again. */
    void repeat(){shown=Double.NaN;}
    @Override public void onSensorChanged(SensorEvent e){
        long now=SystemClock.uptimeMillis();if(!on||now-at<66)return;at=now;
        SensorManager.getRotationMatrixFromVector(device,e.values);
        ScreenLayout.toScreen(device,activity.getWindowManager().getDefaultDisplay().getRotation(),screen);
        double heading=AimGuide.facing(screen,declination);if(!Double.isFinite(heading))return;
        boolean reliable=e.accuracy>=SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM;
        if(reliable==shownReliable&&Math.abs(ArMath.wrap(heading-shown))<1)return;
        shown=heading;shownReliable=reliable;listener.onHeading(heading,reliable);
    }
    @Override public void onAccuracyChanged(Sensor s,int accuracy){}
}
