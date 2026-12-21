package com.habilabdillah.geoar;

import java.util.List;

/** Local tangent plane projection for approximate, sensor-based pedestrian AR. */
final class ArMath {
    static final double METRES_PER_DEGREE=111195.0;
    static final class Projection {
        final double x,y,depth;
        Projection(double x,double y,double depth){this.x=x;this.y=y;this.depth=depth;}
        boolean inFrame(){return depth>1&&Math.abs(x)<.94&&Math.abs(y)<.94;}
    }
    static double wrap(double degrees){
        double a=(degrees+180)%360;
        return (a<0?a+360:a)-180;
    }
    static double east(RouteGeometry.Point from,RouteGeometry.Point to){
        return wrap(to.lon-from.lon)*METRES_PER_DEGREE*Math.cos(Math.toRadians((from.lat+to.lat)/2));
    }
    static double north(RouteGeometry.Point from,RouteGeometry.Point to){
        return (to.lat-from.lat)*METRES_PER_DEGREE;
    }
    static double bearing(RouteGeometry.Point from,RouteGeometry.Point to){
        return Math.toDegrees(Math.atan2(east(from,to),north(from,to)));
    }
    static RouteGeometry.Point at(List<RouteGeometry.Point> path,double[] distance,double meters){
        if(path.isEmpty()||distance.length!=path.size())throw new IllegalArgumentException("Invalid path");
        if(meters<=0)return path.get(0);
        for(int i=1;i<distance.length;i++){
            if(meters<=distance[i]){
                RouteGeometry.Point a=path.get(i-1),b=path.get(i);
                double span=distance[i]-distance[i-1];
                if(span<=0)return b;
                double t=(meters-distance[i-1])/span;
                return new RouteGeometry.Point(a.lat+(b.lat-a.lat)*t,
                    wrap(a.lon+wrap(b.lon-a.lon)*t));
            }
        }
        return path.get(path.size()-1);
    }
    // Android rotation matrix transforms device axes to magnetic east/north/up.
    // Convert true-north offset to magnetic coordinates, then use R transpose.
    static Projection project(double east,double north,double up,double declination,float[] r,
                              double horizontalFov,double verticalFov){
        double d=Math.toRadians(declination),em=east*Math.cos(d)-north*Math.sin(d),
            nm=east*Math.sin(d)+north*Math.cos(d);
        double x=r[0]*em+r[3]*nm+r[6]*up,y=r[1]*em+r[4]*nm+r[7]*up;
        double depth=-(r[2]*em+r[5]*nm+r[8]*up);
        if(depth<=1)return new Projection(0,0,depth);
        double tx=Math.tan(Math.toRadians(horizontalFov)/2),ty=Math.tan(Math.toRadians(verticalFov)/2);
        return new Projection(x/(depth*tx),-y/(depth*ty),depth);
    }
    static double heading(float[] r,double declination){
        if(Math.hypot(r[2],r[5])<.25)return Double.NaN;
        return wrap(Math.toDegrees(Math.atan2(-r[2],-r[5]))+declination);
    }
}
