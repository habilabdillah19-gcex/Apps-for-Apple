package com.habilabdillah.geoar;

import java.util.*;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.layers.*;
import org.maplibre.android.style.sources.*;
import org.maplibre.android.style.expressions.Expression;
import static org.maplibre.android.style.layers.PropertyFactory.*;

/** DEM relief and vector building rendering only. Never fabricate terrain or building heights. */
final class ImmersiveMap {
    static final String DEM="mapar-dem",HILLS="mapar-hillshade",BUILDINGS="mapar-buildings";
    static final String DEM_URL="https://elevation-tiles-prod.s3.amazonaws.com/terrarium/{z}/{x}/{y}.png";
    static final String ATTRIBUTION="https://github.com/tilezen/joerd/blob/master/docs/attribution.md";
    private final ArrayList<String> buildingLayers=new ArrayList<>();
    boolean hasRelief,hasBuildings;
    void install(Style style,boolean dark){
        buildingLayers.clear();hasRelief=false;hasBuildings=false;
        // Place terrain above ground landcover, below the first line/label (or the route on raster fallback).
        String below=null,buildingSource=null,buildingAnchor=null;
        for(Layer layer:style.getLayers()){
            if(below==null&&(layer instanceof LineLayer||layer instanceof SymbolLayer||layer instanceof FillExtrusionLayer))below=layer.getId();
            if(layer instanceof FillExtrusionLayer){
                FillExtrusionLayer old=(FillExtrusionLayer)layer;
                if("building".equals(old.getSourceLayer()))buildingLayers.add(old.getId());
            }else if(layer instanceof FillLayer){
                FillLayer fill=(FillLayer)layer;
                if("building".equals(fill.getSourceLayer())&&buildingSource==null){
                    buildingSource=fill.getSourceId();buildingAnchor=fill.getId();
                }
            }
        }
        try{
            TileSet tiles=new TileSet("2.2.0",DEM_URL);
            tiles.setEncoding("terrarium");tiles.setMaxZoom(15f);
            tiles.setAttribution("Mapzen Terrain Tiles · <a href='"+ATTRIBUTION+"'>DEM data attribution (SRTM and others)</a>");
            style.addSource(new RasterDemSource(DEM,tiles,256));
            HillshadeLayer hill=new HillshadeLayer(HILLS,DEM).withProperties(
                hillshadeExaggeration(dark?.35f:.30f),hillshadeShadowColor(dark?0xff050a11:0xff68786d),
                hillshadeHighlightColor(dark?0xff708a8a:0xfff0f6ea),hillshadeAccentColor(dark?0xff141f26:0xffaebbb0),
                hillshadeIlluminationDirection(315f));
            hill.setMinZoom(3f);
            if(below!=null)style.addLayerBelow(hill,below);else style.addLayer(hill);
            hasRelief=true;
        }catch(RuntimeException|LinkageError ignored){/* missing DEM capability must not break a map */}
        if(!buildingLayers.isEmpty()){hasBuildings=true;return;}
        if(buildingSource==null)return; // raster fallback or an incompatible custom style.
        try{
            Expression height=Expression.raw("[\"max\",0,[\"to-number\",[\"get\",\"render_height\"],0]]");
            Expression base=Expression.raw("[\"min\",[\"max\",0,[\"to-number\",[\"get\",\"render_min_height\"],0]],[\"max\",0,[\"to-number\",[\"get\",\"render_height\"],0]]]");
            FillExtrusionLayer buildings=new FillExtrusionLayer(BUILDINGS,buildingSource).withSourceLayer("building")
                .withProperties(fillExtrusionColor(dark?0xff52636a:0xffbdc9c5),fillExtrusionOpacity(.9f),
                    fillExtrusionHeight(height),fillExtrusionBase(base),fillExtrusionVerticalGradient(true));
            buildings.setFilter(Expression.raw("[\"all\",[\">\",[\"to-number\",[\"get\",\"render_height\"],0],0],[\"!=\",[\"get\",\"hide_3d\"],true]]"));
            buildings.setMinZoom((float)MapPresentation.BUILDING_MIN_ZOOM);
            style.addLayerAbove(buildings,buildingAnchor);
            buildingLayers.add(BUILDINGS);hasBuildings=true;
        }catch(RuntimeException|LinkageError ignored){/* incompatible vector schema: keep footprints */}
    }
    void apply(Style style,int mode){
        if(style==null)return;
        Layer hill=style.getLayer(HILLS);
        if(hill!=null)hill.setProperties(visibility(MapPresentation.relief(mode)?Property.VISIBLE:Property.NONE));
        for(String id:buildingLayers){
            Layer layer=style.getLayer(id);
            if(layer!=null)layer.setProperties(visibility(MapPresentation.buildings(mode)?Property.VISIBLE:Property.NONE));
        }
    }
}
