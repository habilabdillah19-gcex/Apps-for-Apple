package com.habilabdillah.geoar;

import java.util.List;

public class RouteGeometryChecks {
    public static void main(String[] args) {
        List<RouteGeometry.Point> path=RouteGeometry.decode("??_pR?_pR?");
        if (path.size()!=3 || Math.abs(path.get(2).lat-0.02)>0.000001) throw new AssertionError("polyline precision");
        double[] cum=RouteGeometry.cumulative(path);
        if (Math.abs(cum[2]-2223.9)>0.1) throw new AssertionError("length");
        RouteGeometry.Match hit=RouteGeometry.match(path,cum,new RouteGeometry.Point(.004,.0001),0,600);
        if (Math.abs(hit.meters-444.78)>1 || hit.offRoute>12) throw new AssertionError("projection");
        RouteGeometry.Match far=RouteGeometry.match(path,cum,new RouteGeometry.Point(.004,.01),0,600);
        if (far.offRoute<1000) throw new AssertionError("off route");
        try { RouteGeometry.decode("?"); throw new AssertionError("bad input accepted"); }
        catch (IllegalArgumentException expected) {}
    }
}
