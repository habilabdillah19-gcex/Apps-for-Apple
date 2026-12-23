package com.habilabdillah.geoar;
import java.util.*;
public final class SpatialHudChecks {
    static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
    public static void main(String[] args){
        RouteGeometry.Point origin=new RouteGeometry.Point(0,0),near=new RouteGeometry.Point(.0003,0),goal=new RouteGeometry.Point(.0007,0),far=new RouteGeometry.Point(.002,0);
        List<SpatialHud.Poi> candidates=Arrays.asList(new SpatialHud.Poi("Far",far),new SpatialHud.Poi("Park",near),new SpatialHud.Poi("Park",near),new SpatialHud.Poi("Destination",goal));
        List<SpatialHud.Poi> selected=SpatialHud.select(candidates,origin,goal,8);
        check(selected.size()==1&&selected.get(0).name.equals("Park"),"range, nearest, dedup, destination");
        check(SpatialHud.select(candidates,origin,goal,30).isEmpty(),"poor accuracy hides POIs");
        check(!SpatialHud.eligible(origin,origin,5),"uncertainty radius");
        check(SpatialHud.percent(180,180,false)==99,"no unconfirmed arrival");
        check(SpatialHud.percent(180,180,true)==100,"confirmed arrival");
        check(SpatialHud.percent(-10,180,false)==0,"clamp negative");
        check(SpatialHud.checkpoint(15,17,5)&&!SpatialHud.checkpoint(15,17,18),"upcoming manoeuvre only");
        System.out.println("Spatial HUD checks passed");
    }
}
