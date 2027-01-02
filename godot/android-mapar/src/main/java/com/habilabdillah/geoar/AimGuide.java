package com.habilabdillah.geoar;

import java.util.List;

/** Tells the traveller whether the camera faces along the route, or which way to turn it. Pure, so it can be checked on a computer. */
final class AimGuide {
    static final int UNKNOWN=0,ALIGNED=1,LEFT=2,RIGHT=3,BACK=4;
    /** What the direction leads to: along the route, back to the route, or straight to the destination. */
    static final int NOWHERE=0,ROUTE=1,RETURN=2,GOAL=3;
    private static final double ENTER=15,LEAVE=23,AROUND=150,AROUND_LEAVE=135;
    private int state=UNKNOWN,side=RIGHT;private double angle=Double.NaN;
    int state(){return state;}
    /** -1 turns left, 1 turns right. For turning back it is the side that was shown first. */
    int side(){return side==LEFT?-1:1;}
    /** Angle from the camera to the route: negative is left. NaN when unknown. Returns true when the camera has just come right. */
    boolean update(double to){
        int before=state;angle=to;
        if(!Double.isFinite(to)){state=UNKNOWN;return false;}
        double size=Math.abs(to);
        if(size<=(before==ALIGNED?LEAVE:ENTER)){state=ALIGNED;return before!=ALIGNED&&before!=UNKNOWN;}
        // Close to a half turn the side would jump between left and right, so the first one stays.
        if(before==BACK&&size>=AROUND_LEAVE){state=BACK;return false;}
        side=to<0?LEFT:RIGHT;state=size>=AROUND?BACK:side;
        return false;
    }
    String text(int kind){
        String turn;
        switch(state){
            case ALIGNED:return kind==RETURN?"Jalur ada di depan":kind==GOAL?"Tujuan ada di arah ini":"Arah kamera sudah tepat";
            case LEFT:turn="Putar ke kiri "+degrees()+"°";break;
            case RIGHT:turn="Putar ke kanan "+degrees()+"°";break;
            case BACK:turn="Berbalik arah";break;
            default:return "";
        }
        return kind==RETURN?"Ke jalur · "+turn.toLowerCase(java.util.Locale.ROOT):kind==GOAL?"Ke tujuan · "+turn.toLowerCase(java.util.Locale.ROOT):turn;
    }
    /**
     * Which direction can be trusted. A weak position still gives a good direction to something that is far away
     * compared with its error, so on a long journey there is always one to show.
     * @param fresh position good and recent enough to compare with the route
     * @param away metres to the nearest part of the route ahead
     * @param goal straight metres to the destination
     */
    static int kind(boolean fresh,double accuracy,boolean onRoute,double away,double goal){
        if(!Double.isFinite(accuracy)||accuracy<0)return NOWHERE;
        if(fresh&&onRoute)return ROUTE;
        if(fresh&&Double.isFinite(away))return away>Math.max(15,1.2*accuracy)?RETURN:ROUTE;
        return Double.isFinite(goal)&&goal>Math.max(30,3*accuracy)?GOAL:NOWHERE;
    }
    /** Nearest point of the route from a little behind the given progress onwards, or null. */
    static RouteGeometry.Point nearest(List<RouteGeometry.Point> path,double[] lengths,RouteGeometry.Point p,double progress){
        RouteGeometry.Point best=null;double least=Double.POSITIVE_INFINITY;
        for(int i=Math.max(0,RouteGeometry.lowerBound(lengths,progress-70)-1);i+1<path.size();i++){
            RouteGeometry.Point a=path.get(i),b=path.get(i+1);
            double x=ArMath.east(a,b),y=ArMath.north(a,b),px=ArMath.east(a,p),py=ArMath.north(a,p),d=x*x+y*y,t=d==0?0:Math.max(0,Math.min(1,(px*x+py*y)/d));
            double away=Math.hypot(px-t*x,py-t*y);
            if(away<least){least=away;best=new RouteGeometry.Point(a.lat+(b.lat-a.lat)*t,ArMath.wrap(a.lon+ArMath.wrap(b.lon-a.lon)*t));}
        }
        return best;
    }
    private int degrees(){return (int)Math.round(Math.abs(angle)/5)*5;}
    /**
     * Compass direction of the route where the traveller is. It follows the line on the map, not the line from the measured
     * position, so a position that is tens of metres off to the side does not turn it.
     */
    static double routeBearing(List<RouteGeometry.Point> path,double[] lengths,double progress,double nextAt,double accuracy){
        if(path.size()<2||lengths.length!=path.size()||!Double.isFinite(progress)||progress<0||!Double.isFinite(accuracy)||accuracy<0)return Double.NaN;
        double total=lengths[lengths.length-1],from=Math.min(progress,total),look=Math.max(12,Math.min(35,accuracy*.6));
        if(Double.isFinite(nextAt)&&nextAt>=from&&total-nextAt>6){
            // At the corner itself the way after the corner counts. Before it, never look around the corner.
            if(nextAt-from<8)from=nextAt;else look=Math.min(look,nextAt-from);
        }
        double to=Math.min(total,from+look);if(to-from<5)from=Math.max(0,to-5);
        RouteGeometry.Point a=ArMath.at(path,lengths,from),b=ArMath.at(path,lengths,to);
        return RouteGeometry.distance(a,b)<2?Double.NaN:ArMath.bearing(a,b);
    }
    /** Direction the device faces, also when it lies flat: the camera when held up, the top edge of the screen when flat. */
    static double facing(float[] r,double declination){
        double east=r[1]-r[2],north=r[4]-r[5];
        return Math.hypot(east,north)<.25?Double.NaN:ArMath.wrap(Math.toDegrees(Math.atan2(east,north))+declination);
    }
}
