package com.habilabdillah.geoar;

import java.util.*;
public class ArMathChecks {
    static void check(boolean yes,String label){if(!yes)throw new AssertionError(label);}
    public static void main(String[] args){
        float[] north={1,0,0,0,0,-1,0,1,0};
        ArMath.Projection centre=ArMath.project(0,30,-1.5,0,north,50,70);
        check(centre.inFrame()&&Math.abs(centre.x)<1e-8&&centre.y>0,"north below horizon");
        check(ArMath.project(20,30,0,0,north,50,70).x>0,"east appears right");
        check(!ArMath.project(0,-30,0,0,north,50,70).inFrame(),"behind camera");
        check(ArMath.project(0,30,0,10,north,50,70).x<0,"declination sign");
        check(Math.abs(ArMath.heading(north,12)-12)<.01,"true heading");
        ArMath.Projection cardinalNorth=ArMath.projectBearing(0,30,4,0,north,50,70);
        check(cardinalNorth.inFrame()&&Math.abs(cardinalNorth.x)<1e-8&&cardinalNorth.y<0,"north marker projects above horizon");
        check(!ArMath.projectBearing(180,30,4,0,north,50,70).inFrame(),"south marker hidden behind camera");
        check(ArMath.projectBearing(20,30,4,0,north,50,70).x>0,"direction marker responds to bearing");
        float[] east={0,0,-1,-1,0,0,0,1,0};
        check(Math.abs(ArMath.heading(east,0)-90)<.01,"east heading");
        check(ArMath.project(30,0,0,0,east,50,70).inFrame(),"east projection");
        check(Double.isNaN(ArMath.heading(new float[]{1,0,0,0,1,0,0,0,1},0)),"flat phone");
        RouteGeometry.Point a=new RouteGeometry.Point(-6.59,106.79),b=new RouteGeometry.Point(-6.589,106.79);
        List<RouteGeometry.Point> path=Arrays.asList(a,b);
        double[] lengths=RouteGeometry.cumulative(path);
        RouteGeometry.Point half=ArMath.at(path,lengths,lengths[1]/2);
        check(Math.abs(half.lat+6.5895)<1e-8,"interpolation");
        check(Math.abs(ArMath.bearing(a,b))<1e-8,"bearing north");
        double[] tangent=ArMath.tangent(path,lengths,lengths[1]/2);
        check(Math.abs(tangent[0])<1e-8&&Math.abs(tangent[1]-1)<1e-8,"north-facing ribbon tangent");
        RouteGeometry.Point c=new RouteGeometry.Point(-6.589,106.791);
        List<RouteGeometry.Point> turning=Arrays.asList(a,b,c);
        double[] turnLengths=RouteGeometry.cumulative(turning);
        double[] corner=ArMath.tangent(turning,turnLengths,turnLengths[1]);
        check(corner[0]>.4&&corner[1]>.4,"corner tangent");
        check(Math.abs(ArMath.clampProgress(50,100)-.5)<1e-8,"trip progress");
        check(ArMath.clampProgress(130,100)==1&&ArMath.clampProgress(-1,100)==0&&ArMath.clampProgress(3,0)==0,"bounded progress");
        check(ArMath.wrap(179-(-179))==-2,"heading wrap");
        ArCoreAlignment northAnchor=ArCoreAlignment.fromHeading(0,-1,0,1,2);
        float[] local=northAnchor.point(3,4,.025f);
        check(Math.abs(local[0]-4)<1e-6&&Math.abs(local[2]+2)<1e-6,"north anchor east/north mapping");
        ArCoreAlignment eastAnchor=ArCoreAlignment.fromHeading(0,-1,90,0,0);
        local=eastAnchor.point(0,3,0);
        check(Math.abs(local[0]+3)<1e-6&&Math.abs(local[2])<1e-6,"heading aligns true north");
        check(ArCoreAlignment.fromHeading(0,0,0,0,0)==null,"vertical camera rejected");
        for(double turn:new double[]{0,37,90,200}){
            ArCoreAlignment frame=ArCoreAlignment.fromHeading(.3,-.8,turn,1,2);float[] there=frame.point(5,7,.4f),pose={1,0,0,0,0,1,0,0,0,0,1,0,there[0],there[1],there[2],1},enu=frame.enu(pose);
            check(Math.abs(enu[12]-5)<1e-4&&Math.abs(enu[13]-.4)<1e-4&&Math.abs(enu[14]+7)<1e-4,"anchor point back to east, up, south "+turn);
            check(Math.abs(enu[0]*enu[10]-enu[8]*enu[2]-1)<1e-4,"pose stays a rotation "+turn);
        }
        check(ArCoreAlignment.withinAnchor(new float[]{3,0,4})&&!ArCoreAlignment.withinAnchor(new float[]{6,0,6}),"anchor range bound");
        // Regression: route ends straight ahead while the selected landmark is on the right.
        RouteGeometry.Point user=new RouteGeometry.Point(0,0),endpoint=new RouteGeometry.Point(.0003,0),poi=new RouteGeometry.Point(.0003,.00015);
        check(LandmarkMath.near(user,poi,20,5),"nearby POI eligible");
        check(ArMath.project(ArMath.east(user,endpoint),ArMath.north(user,endpoint),0,0,north,70,75).x==0,"endpoint straight");
        ArMath.Projection pin=ArMath.project(ArMath.east(user,poi),ArMath.north(user,poi),7,0,north,70,75);
        check(LandmarkMath.inFrame(pin.x,pin.y,pin.depth)&&pin.x>0&&pin.y<0,"landmark projects right and above endpoint");
        ArMath.Projection turned=ArMath.project(ArMath.east(user,poi),ArMath.north(user,poi),7,0,east,70,75);
        check(!LandmarkMath.inFrame(turned.x,turned.y,turned.depth),"offscreen pin hidden, not clamped");
        check(!LandmarkMath.near(user,poi,20,16),"uncertain GPS hides landmark");
        check(LandmarkMath.anchorHeight(Double.NaN)==0&&LandmarkMath.height("14.5 m")==14.5&&Double.isNaN(LandmarkMath.height("15 ft"))&&Double.isNaN(LandmarkMath.height("3000")),"only valid mapped metric height; absent height stays ground");
        float[] label=LandmarkMath.label(395,150,120,410,70,700,15,17);
        check(label!=null&&label[0]+60<=395&&label[0]<395&&label[1]<150,"edge label moves, pin stays");
        check(LandmarkMath.label(420,150,120,410,70,700,15,17)==null,"outside pin never pinned to edge");
        float[] closeMarker=LandmarkMath.markerSize(5,0,false),farMarker=LandmarkMath.markerSize(65,0,false);
        check(closeMarker[0]>farMarker[0]&&closeMarker[1]>farMarker[1],"marker shrinks with POI distance");
        check(Arrays.equals(LandmarkMath.markerSize(25,0,false),LandmarkMath.markerSize(25,550,false)),"reduced motion marker stable");
        check(LandmarkMath.markerSize(25,550,true)[0]>LandmarkMath.markerSize(25,0,true)[0],"gentle pulse changes body size only");
        check(LandmarkMath.markerFit(391,150,410,70,700,20,25,5)>0,"edge marker shrinks without moving tip");
        check(LandmarkMath.markerFit(409,150,410,70,700,20,25,5)==0,"offscreen marker hidden rather than moved");
        check(LandmarkMath.markerFit(200,78,410,70,700,20,25,5)==0,"marker never overlaps top HUD");
        System.out.println("AR projection, alignment and POI landmark checks passed");
    }
}
