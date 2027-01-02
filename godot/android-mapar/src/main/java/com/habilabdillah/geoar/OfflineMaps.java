package com.habilabdillah.geoar;
import android.content.Context;
import org.maplibre.android.geometry.*;
import org.maplibre.android.offline.*;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** OpenFreeMap permits small, user-triggered native offline packs. Other styles need explicit provider permission. */
final class OfflineMaps {
    private final OfflineManager manager;
    private OfflineRegion active;
    private boolean creating;
    private int epoch;
    OfflineMaps(Context context){manager=OfflineManager.getInstance(context.getApplicationContext());}
    static String defaultStyle(boolean dark){return "https://tiles.openfreemap.org/styles/"+(dark?"dark":"liberty");}
    static boolean allowedStyle(String value){
        try{
            java.net.URI uri=new java.net.URI(value);
            String host=uri.getHost();
            return "https".equals(uri.getScheme())&&host!=null&&uri.getUserInfo()==null&&
                !host.equalsIgnoreCase("openstreetmap.org")&&!host.toLowerCase(java.util.Locale.ROOT).endsWith(".openstreetmap.org");
        }catch(Exception e){return false;}
    }
    boolean busy(){return active!=null||creating;}
    void download(String style,LatLng center,Consumer<String> status){
        if(busy()||!allowedStyle(style)){status.accept("Style offline belum diizinkan.");return;}
        // Small bounded viewport area, modest zoom range; no silent prefetch.
        double dlat=.010,dlon=Math.min(.03,dlat/Math.max(.35,Math.cos(Math.toRadians(center.getLatitude()))));
        double south=Math.max(-84,center.getLatitude()-dlat),north=Math.min(84,center.getLatitude()+dlat);
        double west=center.getLongitude()-dlon,east=center.getLongitude()+dlon;
        if(south>=north||west<-180||east>180){status.accept("Area ini tidak didukung.");return;}
        LatLngBounds bounds=new LatLngBounds.Builder().include(new LatLng(south,west)).include(new LatLng(north,east)).build();
        OfflineTilePyramidRegionDefinition definition=new OfflineTilePyramidRegionDefinition(style,bounds,12,16,1f,false);
        int token=++epoch;creating=true;status.accept("Menyiapkan area offline…");
        manager.createOfflineRegion(definition,"Map.AR local region".getBytes(StandardCharsets.UTF_8),new OfflineManager.CreateOfflineRegionCallback(){
            public void onCreate(OfflineRegion region){
                creating=false;
                if(token!=epoch){region.setDownloadState(OfflineRegion.STATE_INACTIVE);return;}
                active=region;
                region.setObserver(new OfflineRegion.OfflineRegionObserver(){
                    public void onStatusChanged(OfflineRegionStatus s){
                        if(token!=epoch)return;
                        status.accept(s.isComplete()?"Area offline tersimpan.":"Mengunduh "+s.getCompletedResourceCount()+"/"+s.getRequiredResourceCount()+" resource");
                        if(s.isComplete()||s.getCompletedResourceCount()>=2500||s.getCompletedResourceSize()>=45L*1024*1024){
                            if(!s.isComplete())status.accept("Batas ukuran tercapai; area belum lengkap.");
                            stop();
                        }
                    }
                    public void onError(OfflineRegionError e){if(token==epoch){status.accept("Unduhan gagal. Periksa penyedia.");stop();}}
                    public void mapboxTileCountLimitExceeded(long limit){if(token==epoch){status.accept("Batas tile tercapai.");stop();}}
                });
                region.setDownloadState(OfflineRegion.STATE_ACTIVE);
            }
            public void onError(String error){creating=false;if(token==epoch)status.accept("Tidak dapat membuat area offline.");}
        });
    }
    void stop(){epoch++;if(active!=null){active.setDownloadState(OfflineRegion.STATE_INACTIVE);active.setObserver(null);active=null;}creating=false;}
    void clear(Consumer<String> status){
        stop();
        manager.listOfflineRegions(new OfflineManager.ListOfflineRegionsCallback(){
            public void onList(OfflineRegion[] regions){
                if(regions==null||regions.length==0){status.accept("Tidak ada area tersimpan.");return;}
                for(OfflineRegion r:regions)r.delete(new OfflineRegion.OfflineRegionDeleteCallback(){
                    public void onDelete(){status.accept("Area offline dihapus.");}
                    public void onError(String error){status.accept("Ada area yang gagal dihapus.");}
                });
            }
            public void onError(String error){status.accept("Gagal membaca area.");}
        });
    }
}
