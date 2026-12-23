package com.habilabdillah.geoar;

import java.util.Locale;

/** Draft coordinates never replace the current destination until confirmed. */
final class DestinationPicker {
    private boolean active;
    private RouteGeometry.Point point;
    void begin(RouteGeometry.Point initial){active=true;point=initial;}
    boolean select(double latitude,double longitude){
        if(!active||!Double.isFinite(latitude)||!Double.isFinite(longitude)||Math.abs(latitude)>90)return false;
        // MapLibre can return wrapped longitudes when panning across the antimeridian.
        double lon=((longitude+180)%360+360)%360-180;
        point=new RouteGeometry.Point(latitude,lon);return true;
    }
    RouteGeometry.Point point(){return point;}
    boolean canConfirm(){return active&&point!=null;}
    RouteGeometry.Point finish(){if(!canConfirm())return null;RouteGeometry.Point result=point;cancel();return result;}
    void cancel(){active=false;point=null;}
    static String label(RouteGeometry.Point p){return String.format(Locale.US,"Titik %.5f, %.5f",p.lat,p.lon);}
}
