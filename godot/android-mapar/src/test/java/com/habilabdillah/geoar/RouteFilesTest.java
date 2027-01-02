package com.habilabdillah.geoar;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
public class RouteFilesTest {
    @Test public void roundtrip() throws Exception {
        List<RouteGeometry.Point> points=Arrays.asList(new RouteGeometry.Point(-6.595,106.7903),new RouteGeometry.Point(-6.593,106.791));
        Network.Route route=new Network.Route(points,Arrays.asList(new Network.Step(0,"Mulai",0),new Network.Step(1,"Tiba",220)),.22,180,false);
        Network.Place destination=new Network.Place("Sempur",points.get(1).lat,points.get(1).lon);
        String json=RouteFiles.saved(route,destination,true).toString();
        RouteFiles.Loaded loaded=RouteFiles.parse(json,true);
        assertEquals("Sempur",loaded.destination.name);assertEquals(2,loaded.route.steps.size());assertTrue(loaded.walking);assertFalse(loaded.route.imported);
        assertTrue(RouteFiles.parse(json,false).route.imported);
    }
    @Test public void validImport() throws Exception {
        RouteFiles.Loaded loaded=RouteFiles.parse("{\"type\":\"LineString\",\"coordinates\":[[106.79,-6.595],[106.791,-6.594]]}",false);
        assertTrue(loaded.route.imported&&loaded.walking);assertEquals(106.791,loaded.destination.point.lon,1e-6);
    }
    @Test public void rejectsUTM() throws Exception {
        try{RouteFiles.parse("{\"type\":\"LineString\",\"coordinates\":[[746000,9260000],[746001,9260001]]}",false);fail("non-WGS84 accepted");}catch(IllegalArgumentException expected){}
    }
    @Test public void rejectsPolygon() throws Exception {
        try{RouteFiles.parse("{\"type\":\"Polygon\",\"coordinates\":[]}",false);fail("polygon accepted");}catch(java.io.IOException expected){}
    }
    @Test public void routeDecision(){
        assertFalse(NavigationPolicy.reroute(true,false,false,3,7000,31000,40));
        assertTrue(NavigationPolicy.reroute(true,false,false,3,7000,31000,8));
        assertFalse(NavigationPolicy.reroute(true,true,false,3,7000,31000,8));
        assertFalse(NavigationPolicy.reroute(true,false,false,3,7000,22000,8));
        assertTrue(NavigationPolicy.advanceLimit(true,2,5)<NavigationPolicy.advanceLimit(false,2,5));
    }
    @Test public void geospatialQuality(){
        assertTrue(GeoAlignment.usable(6,10));assertFalse(GeoAlignment.usable(13,10));
        assertEquals(0,GeoAlignment.heading(new float[]{0,0,0,1}),.01);
        assertEquals(-90,GeoAlignment.heading(new float[]{0,.7071f,0,.7071f}),.01);
        assertTrue(Double.isNaN(GeoAlignment.heading(new float[]{.7071f,0,0,.7071f})));
    }
}
