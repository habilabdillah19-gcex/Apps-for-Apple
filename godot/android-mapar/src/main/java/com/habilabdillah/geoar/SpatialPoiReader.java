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
    /** Road geometry from existing visible vector tiles only; no fictitious streets or network request. */
    static List<List<RouteGeometry.Point>> roads(MapLibreMap map,Style style,int width,int height,RouteGeometry.Point origin){
        List<List<RouteGeometry.Point>> result=new ArrayList<>();
        if(map==null||style==null||width<=0||height<=0||origin==null)return result;
        List<String> layers=new ArrayList<>();
        for(Layer l:style.getLayers())if(l instanceof org.maplibre.android.style.layers.LineLayer&&"transportation".equals(((org.maplibre.android.style.layers.LineLayer)l).getSourceLayer()))layers.add(l.getId());
        if(layers.isEmpty())return result;
        Set<String> seen=new HashSet<>();int count=0;
        try{
            for(Feature f:map.queryRenderedFeatures(new RectF(0,0,width,height),layers.toArray(new String[0]))){
                List<List<Point>> parts=new ArrayList<>();
                if(f.geometry() instanceof org.maplibre.geojson.LineString)parts.add(((org.maplibre.geojson.LineString)f.geometry()).coordinates());
                else if(f.geometry() instanceof org.maplibre.geojson.MultiLineString)parts.addAll(((org.maplibre.geojson.MultiLineString)f.geometry()).coordinates());
                for(List<Point> part:parts){
                    if(part.size()<2)continue;
                    if(!seen.add(part.toString()))continue;
                    List<RouteGeometry.Point> points=new ArrayList<>();boolean near=false;
                    for(Point q:part){
                        RouteGeometry.Point pt=new RouteGeometry.Point(q.latitude(),q.longitude());
                        if(!Double.isFinite(pt.lat)||!Double.isFinite(pt.lon))continue;
                        points.add(pt);near|=RouteGeometry.distance(origin,pt)<=200;
                        if(points.size()>=256)break;
                    }
                    if(near&&points.size()>1){result.add(points);count+=points.size();}
                    if(result.size()>=80||count>=1600)return result;
                }
            }
        }catch(RuntimeException ignored){}
        return result;
    }
}
