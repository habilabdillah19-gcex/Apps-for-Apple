package com.habilabdillah.geoar;
import java.util.*;
public class ArExperienceChecks {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        check(ArExperience.first(1,2,2.5)==5&&ArExperience.first(1.3,2,2.5)==5,"stable world-grid position");
        check(ArExperience.opacity(2,2,14)==0&&ArExperience.opacity(14,2,14)==0,"fade endpoints");
        check(ArExperience.opacity(6,2,14)==1,"solid midrange");
        check(ArExperience.pulse(3,2.5,1000,false)==ArExperience.pulse(20,2.5,2000,false),"reduced motion");
        check(ArExperience.pulse(3,2.5,1000,true)!=ArExperience.pulse(6,2.5,1000,true),"staggered pulse");
        check(ArExperience.edge(-48,35,0)==-1&&ArExperience.edge(-29,35,-1)==-1&&ArExperience.edge(-20,35,-1)==0,"edge hysteresis");
        check(ArExperience.edge(50,35,-1)==1&&ArExperience.edge(Double.NaN,35,1)==0,"edge changes or suppresses");
        List<RouteGeometry.Point> route=Arrays.asList(new RouteGeometry.Point(0,0),new RouteGeometry.Point(.001,0),new RouteGeometry.Point(.001,.001));
        double[] len=RouteGeometry.cumulative(route);
        check(ArExperience.turn(route,len,len[1])==1,"right bend");
        check(ArExperience.turn(route,len,40)==0,"straight path");
        check(Math.abs(ArExperience.targetAngle(route,len,route.get(0),0,0,5))<1,"look forward");
        check(Math.abs(ArExperience.fallbackBearing(route,len,route.get(0),0,len[1],0,35,0))<1,"approximate north with network-quality fix");
        check(Math.abs(ArExperience.fallbackBearing(route,len,route.get(0),0,len[1],90,35,0)+90)<1,"relative heading changes");
        check(Double.isNaN(ArExperience.fallbackBearing(route,len,route.get(0),0,20,0,35,0)),"near maneuver inside uncertainty");
        check(Double.isNaN(ArExperience.fallbackBearing(route,len,route.get(0),0,len[1],Double.NaN,35,0)),"unknown heading");
        check(Double.isNaN(ArExperience.fallbackBearing(route,len,route.get(0),0,len[1],0,81,0)),"location too coarse");
        check(Double.isNaN(ArExperience.fallbackBearing(route,len,route.get(0),0,len[1],0,35,31)),"off route");
        check(ArExperience.maneuverAngle("Belok kanan.")==90&&ArExperience.maneuverAngle("Belok kiri")==-90,"symbolic turns");
        check(Double.isNaN(ArExperience.maneuverAngle("Tujuan berada di kanan")),"destination is not a turn");
        check(ArExperience.shortName("Tugu Kujang, Bogor").equals("Tugu Kujang"),"selected name no filler");
        ArExperience.Arrival arrival=new ArExperience.Arrival();
        check(!arrival.update(1000000000,8,5,6,5,true),"first fix");
        check(!arrival.update(1000000000,8,5,6,5,true),"duplicate timestamp ignored");
        check(!arrival.update(2000000000,8,5,6,5,true),"second fix");
        check(arrival.update(3000000000L,8,5,6,5,true),"third independent fix");
        check(!arrival.update(4000000000L,15,5,6,5,true),"weak GPS resets");
        check(!arrival.update(5000000000L,5,5,30,5,true),"wrong destination rejected");
        check(!arrival.update(6000000000L,5,5,6,30,true),"route endpoint rejected");
        check(!arrival.update(7000000000L,5,5,6,5,false),"unsafe fix rejected");
        System.out.println("AR experience and confidence gates passed");
    }
}
