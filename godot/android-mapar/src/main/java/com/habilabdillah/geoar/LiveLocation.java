package com.habilabdillah.geoar;

import android.content.Context;
import android.location.*;
import android.os.*;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.Priority;

/** Device provider fallback plus Play Services fused location, independently optional. */
final class LiveLocation {
    private final Context context;
    private final LocationManager manager;
    private final LocationListener listener;
    private FusedLocationProviderClient fused;
    private LocationCallback callback;
    private int generation;
    LiveLocation(Context context,LocationListener listener){
        this.context=context;this.listener=listener;
        manager=(LocationManager)context.getSystemService(Context.LOCATION_SERVICE);
    }
    boolean enabled(){
        if(manager==null)return false;
        try{
            if(Build.VERSION.SDK_INT>=28)return manager.isLocationEnabled();
            for(String p:manager.getAllProviders())if(LocationPolicy.known(p)&&manager.isProviderEnabled(p))return true;
        }catch(RuntimeException ignored){}
        return false;
    }
    @android.annotation.SuppressLint("MissingPermission")
    void start(){
        stop();int token=++generation;
        if(manager!=null)for(String provider:new String[]{"gps","network","fused"}){
            try{
                if(!manager.getAllProviders().contains(provider))continue;
                manager.requestLocationUpdates(provider,1000,0,listener,Looper.getMainLooper());
                if(manager.isProviderEnabled(provider)){
                    Location last=manager.getLastKnownLocation(provider);if(last!=null)listener.onLocationChanged(last);
                }
            }catch(RuntimeException ignored){}
        }
        try{
            fused=LocationServices.getFusedLocationProviderClient(context);
            callback=new LocationCallback(){
                @Override public void onLocationResult(LocationResult result){
                    if(token!=generation)return;
                    for(Location fix:result.getLocations())if(fix!=null)listener.onLocationChanged(fix);
                }
            };
            fused.requestLocationUpdates(new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY,1000)
                .setMinUpdateIntervalMillis(1000).build(),callback,Looper.getMainLooper());
            fused.getLastLocation().addOnSuccessListener(last->{if(token==generation&&last!=null)listener.onLocationChanged(last);});
        }catch(RuntimeException|LinkageError ignored){}
    }
    void stop(){
        generation++;
        if(manager!=null)try{manager.removeUpdates(listener);}catch(RuntimeException ignored){}
        if(fused!=null&&callback!=null)try{fused.removeLocationUpdates(callback);}catch(RuntimeException|LinkageError ignored){}
        callback=null;fused=null;
    }
}
