package com.habilabdillah.geoar;

import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.SystemClock;
import com.google.ar.core.ArCoreApk;

final class DeviceCapabilities {
    static boolean gps(Context c){return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS);}
    static boolean camera(Context c){return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA);}
    static boolean orientation(Context c){
        SensorManager s=(SensorManager)c.getSystemService(Context.SENSOR_SERVICE);
        return s!=null&&s.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)!=null;
    }
    static String arCore(Context c){
        try {
            ArCoreApk.Availability a=ArCoreApk.getInstance().checkAvailability(c);
            if(a.isSupported())return "Kompatibel (instalasi mungkin diperlukan)";
            if(a.isTransient())return "Sedang diperiksa";
            return a==ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE?"Tidak didukung":"Belum dapat dipastikan";
        }catch(RuntimeException|LinkageError e){return "Belum dapat dipastikan";}
    }
    // Debug CI runs on the Android virtual device only. Physical devices never accept mock fixes.
    private static boolean emulatorTest(){return BuildConfig.DEBUG&&("ranchu".equals(android.os.Build.HARDWARE)||"goldfish".equals(android.os.Build.HARDWARE));}
    static boolean actualFix(Location l,float limit,long maxAge){
        if(l==null||!l.hasAccuracy()||!Double.isFinite(l.getLatitude())||!Double.isFinite(l.getLongitude())
            ||Math.abs(l.getLatitude())>90||Math.abs(l.getLongitude())>180)return false;
        return LocationPolicy.valid(l.getProvider(),l.getAccuracy(),SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos(),
            limit,maxAge,l.isFromMockProvider(),emulatorTest());
    }
    static boolean realFix(Location l,float limit,long maxAge){
        return actualFix(l,limit,maxAge)&&LocationPolicy.arSource(l.getProvider());
    }
    static String sourceName(Location l){
        if(l==null)return "Lokasi";
        return "gps".equals(l.getProvider())?"GPS aktif":"fused".equals(l.getProvider())?"Lokasi gabungan":"Lokasi jaringan";
    }
    static String report(Context c){
        return "GNSS internal: "+(gps(c)?"terdeteksi":"tidak terdeteksi")
            +"\nKamera belakang: "+(camera(c)?"tersedia":"tidak terdeteksi")
            +"\nSensor orientasi: "+(orientation(c)?"tersedia":"tidak terdeteksi")
            +"\nARCore: "+arCore(c)
            +"\n\nLatihan tidak memerlukan GPS, ARCore, atau GNSS eksternal. Kamera latihan bukan pelacakan dunia nyata. Peta menerima lokasi Android (GNSS, gabungan, atau jaringan). Navigasi memerlukan lokasi terbaru dan akurat; AR menggunakan lokasi GNSS/gabungan dengan batas lebih ketat. Penerima eksternal tidak wajib; koneksi Bluetooth/NMEA langsung belum didukung.";
    }
}
