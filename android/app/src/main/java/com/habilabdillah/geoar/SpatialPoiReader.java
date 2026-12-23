package com.habilabdillah.geoar;

import android.graphics.RectF;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.layers.Layer;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.Point;
import java.util.*;

/** Reads only currently rendered named POI points. No new location query or storage. */
final class SpatialPoiReader {
    static List<SpatialHud.Poi> read(MapLibreMap map,Style style,int width,int height){
        if(map==null||style==null||width<=0||height<=0)return Collections.emptyList();
        List<String> layers=new ArrayList<>();
        for(Layer layer:style.getLayers()){
            if(!(layer instanceof SymbolLayer))continue;
            String id=layer.getId().toLowerCase(Locale.ROOT),source=((SymbolLayer)layer).getSourceLayer();
            if("poi".equals(source)||id.contains("poi")||id.contains("landmark"))layers.add(layer.getId());
        }
        if(layers.isEmpty())return Collections.emptyList();
        List<SpatialHud.Poi> result=new ArrayList<>();
        try{
            for(Feature f:map.queryRenderedFeatures(new RectF(0,0,width,height),layers.toArray(new String[0]))){
                if(!(f.geometry() instanceof Point))continue;
                try{
                    String name=f.getStringProperty("name");
                    if(name==null||name.trim().isEmpty())continue;
                    Point p=(Point)f.geometry();
                    result.add(new SpatialHud.Poi(name,new RouteGeometry.Point(p.latitude(),p.longitude()),SpatialHud.category(f.getStringProperty("class")+" "+f.getStringProperty("subclass"))));
                }catch(RuntimeException ignored){}
                if(result.size()>=250)break;
            }
        }catch(RuntimeException ignored){}
        return result;
    }
    static List<SpatialHud.Area> areas(MapLibreMap map,Style style,int width,int height){
        List<SpatialHud.Area> result=new ArrayList<>();
        if(map==null||style==null||width<=0||height<=0)return result;
        List<String> layers=new ArrayList<>();
        for(Layer l:style.getLayers())if(l instanceof SymbolLayer&&"place".equals(((SymbolLayer)l).getSourceLayer()))layers.add(l.getId());
        if(layers.isEmpty())return result;
        try{
            for(Feature f:map.queryRenderedFeatures(new RectF(0,0,width,height),layers.toArray(new String[0]))){
                if(!(f.geometry() instanceof Point))continue;
                String name=f.getStringProperty("name"),kind=f.getStringProperty("class");
                if(name==null||kind==null)continue;
                Point q=(Point)f.geometry();result.add(new SpatialHud.Area(name,kind,new RouteGeometry.Point(q.latitude(),q.longitude())));
                if(result.size()>=100)break;
            }
        }catch(RuntimeException ignored){}
        return result;
    }
}
