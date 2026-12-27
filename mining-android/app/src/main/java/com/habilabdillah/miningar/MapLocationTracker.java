package com.habilabdillah.miningar;
import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.*;
import android.location.*;
import android.os.*;
import android.view.Surface;
import java.util.*;

/** Foreground only; accepts available Android providers, does not require ARCore or compass. */
final class MapLocationTracker implements LocationListener,SensorEventListener {
    final Activity activity;final Runnable callback;final LocationManager manager;final SensorManager sensors;
    final Handler handler=new Handler(Looper.getMainLooper());final Set<String> providers=new HashSet<>();
    MapFix fix;boolean running;float magnetic=Float.NaN;long headingTime;int sensorAccuracy;float[] matrix=new float[9],remapped=new float[9],orientation=new float[3];
    final Runnable tick=new Runnable(){public void run(){if(!running)return;callback.run();handler.postDelayed(this,500);}};
    MapLocationTracker(Activity a,Runnable callback){activity=a;this.callback=callback;manager=(LocationManager)a.getSystemService(Context.LOCATION_SERVICE);sensors=(SensorManager)a.getSystemService(Context.SENSOR_SERVICE);}
    boolean allowed(){return activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||activity.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    boolean precise(){return activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    void start(){if(running||!allowed())return;running=true;fix=null;magnetic=Float.NaN;headingTime=0;sensorAccuracy=0;
        if(manager!=null)for(String provider:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER,"fused"}){
            if(provider.equals(LocationManager.GPS_PROVIDER)&&!precise())continue;
            try{if(!manager.getAllProviders().contains(provider))continue;
                manager.requestLocationUpdates(provider,1000,0,this,Looper.getMainLooper());providers.add(provider);Location last=manager.getLastKnownLocation(provider);if(last!=null&&manager.isProviderEnabled(provider))onLocationChanged(last);
            }catch(SecurityException denied){/* Permission may change after the initial check. */}
            catch(IllegalArgumentException unavailable){/* Provider unavailable. */}
        }
        if(sensors!=null){Sensor s=sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);if(s!=null)sensors.registerListener(this,s,SensorManager.SENSOR_DELAY_UI);}
        handler.post(tick);
    }
    void stop(){if(!running)return;running=false;handler.removeCallbacks(tick);if(manager!=null)try{manager.removeUpdates(this);}catch(RuntimeException ignored){}if(sensors!=null)sensors.unregisterListener(this);providers.clear();fix=null;magnetic=Float.NaN;}
    boolean enabled(){if(manager!=null)for(String provider:providers)try{if(manager.isProviderEnabled(provider))return true;}catch(RuntimeException ignored){}return false;}
    MapFix validFix(){return running&&allowed()&&enabled()&&fix!=null&&fix.fresh(SystemClock.elapsedRealtime())?fix:null;}
    double heading(){MapFix f=validFix();if(f==null||!Float.isFinite(magnetic)||sensorAccuracy<SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM||SystemClock.elapsedRealtime()-headingTime>3000)return Double.NaN;
        return magnetic+new GeomagneticField((float)f.lat,(float)f.lon,0,System.currentTimeMillis()).getDeclination();}
    @Override public void onLocationChanged(Location l){if(!running||!l.hasAccuracy())return;MapFix next=new MapFix(l.getLatitude(),l.getLongitude(),l.getAccuracy(),l.getElapsedRealtimeNanos()/1000000L,l.isFromMockProvider());if(next.betterThan(fix,SystemClock.elapsedRealtime())){fix=next;callback.run();}}
    @Override public void onProviderEnabled(String s){callback.run();}
    @Override public void onProviderDisabled(String s){fix=null;callback.run();}
    @Override public void onStatusChanged(String s,int status,Bundle extras){}
    @Override public void onAccuracyChanged(Sensor s,int a){sensorAccuracy=a;if(a<SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM)magnetic=Float.NaN;}
    @Override public void onSensorChanged(SensorEvent event){if(!running)return;sensorAccuracy=event.accuracy;if(sensorAccuracy<SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM){magnetic=Float.NaN;return;}
        SensorManager.getRotationMatrixFromVector(matrix,event.values);int x=SensorManager.AXIS_X,y=SensorManager.AXIS_Y;
        switch(activity.getWindowManager().getDefaultDisplay().getRotation()){case Surface.ROTATION_90:x=SensorManager.AXIS_Y;y=SensorManager.AXIS_MINUS_X;break;case Surface.ROTATION_180:x=SensorManager.AXIS_MINUS_X;y=SensorManager.AXIS_MINUS_Y;break;case Surface.ROTATION_270:x=SensorManager.AXIS_MINUS_Y;y=SensorManager.AXIS_X;break;}
        if(!SensorManager.remapCoordinateSystem(matrix,x,y,remapped))return;SensorManager.getOrientation(remapped,orientation);
        // Vertical device top direction is ill-conditioned; dot remains but triangle is hidden.
        if(Math.abs(orientation[1])>Math.toRadians(75)){magnetic=Float.NaN;return;}
        magnetic=(float)Math.toDegrees(orientation[0]);headingTime=SystemClock.elapsedRealtime();
    }
}
