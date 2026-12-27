package com.habilabdillah.miningar;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.location.LocationManager;
import android.os.Build;

/** Capability reporting uses actual runtime hardware and providers, not handset brand. */
final class DeviceProfile {
    final boolean rear,gps,rotation,lowRam;final int memory;final boolean gpsEnabled;
    DeviceProfile(Context c){
        PackageManager pm=c.getPackageManager();
        rear=pm.hasSystemFeature(PackageManager.FEATURE_CAMERA);
        LocationManager lm=(LocationManager)c.getSystemService(Context.LOCATION_SERVICE);
        boolean provider=false,enabled=false;
        try{provider=lm!=null&&lm.getAllProviders().contains(LocationManager.GPS_PROVIDER);enabled=provider&&lm.isProviderEnabled(LocationManager.GPS_PROVIDER);}catch(RuntimeException ignored){}
        gps=pm.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS)&&provider;gpsEnabled=gps&&enabled;
        SensorManager sm=(SensorManager)c.getSystemService(Context.SENSOR_SERVICE);
        rotation=sm!=null&&sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)!=null;
        ActivityManager am=(ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);
        lowRam=am!=null&&am.isLowRamDevice();memory=am==null?0:am.getMemoryClass();
    }
    int rasterSide(){return EngineBudget.rasterSide(memory,lowRam);}
    int importSide(){Runtime r=Runtime.getRuntime();long available=r.maxMemory()-(r.totalMemory()-r.freeMemory());return EngineBudget.importSide(memory,lowRam,available);}
    boolean sensorMode(){return rear&&gps&&rotation;}
    String report(){
        return "Android "+Build.VERSION.RELEASE+" (API "+Build.VERSION.SDK_INT+")\n"+
            "Kamera belakang: "+yes(rear)+"\n"+
            "GNSS internal: "+yes(gps)+(gps?(gpsEnabled?" · aktif":" · nonaktif"):"")+"\n"+
            "Rotation vector: "+yes(rotation)+"\n"+
            "Heap aplikasi: "+memory+" MB"+(lowRam?" · perangkat low-RAM":"")+"\n\n"+
            "Batas preview raster: "+rasterSide()+" px per sisi (adaptif)\n"+
            "2D/3D: tersedia tanpa sensor\n"+
            "Simulasi kamera manual: "+(rear?"tersedia":"kamera belakang diperlukan")+"\n"+
            "Pratinjau sensor: "+(sensorMode()?"hardware terdeteksi; fix aktual tetap diperlukan":"hardware belum memenuhi syarat");
    }
    static String yes(boolean x){return x?"terdeteksi":"tidak terdeteksi";}
}
