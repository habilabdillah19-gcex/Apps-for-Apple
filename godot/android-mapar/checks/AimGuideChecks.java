package com.habilabdillah.geoar;
import java.util.*;
public class AimGuideChecks {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static boolean near(double a,double b,double by){return Math.abs(ArMath.wrap(a-b))<=by;}
    /** Rotation matrix (device axes to east, north, up) for a device that faces a heading, pitched from flat (0) to upright (90). */
    private static float[] held(double heading,double pitch){
        double h=Math.toRadians(heading),p=Math.toRadians(pitch),s=Math.sin(h),c=Math.cos(h);
        // x: right, y: top edge, z: out of the screen.
        double[] x={c,-s,0},y={s*Math.cos(p),c*Math.cos(p),Math.sin(p)},z={-s*Math.sin(p),-c*Math.sin(p),Math.cos(p)};
        return new float[]{(float)x[0],(float)y[0],(float)z[0],(float)x[1],(float)y[1],(float)z[1],(float)x[2],(float)y[2],(float)z[2]};
    }
    public static void main(String[] args){
        AimGuide g=new AimGuide();
        check(g.text(AimGuide.ROUTE).isEmpty(),"nothing before the first reading");
        check(!g.update(-47)&&g.state()==AimGuide.LEFT&&g.side()==-1&&g.text(AimGuide.ROUTE).equals("Putar ke kiri 45°"),"left");
        check(!g.update(62)&&g.state()==AimGuide.RIGHT&&g.side()==1&&g.text(AimGuide.ROUTE).equals("Putar ke kanan 60°"),"right");
        check(!g.update(16)&&g.state()==AimGuide.RIGHT,"not yet right");
        check(g.update(12)&&g.state()==AimGuide.ALIGNED&&g.text(AimGuide.ROUTE).equals("Arah kamera sudah tepat"),"comes right once");
        check(!g.update(-20)&&g.state()==AimGuide.ALIGNED,"stays right within the margin");
        check(!g.update(-25)&&g.state()==AimGuide.LEFT,"leaves");
        g.update(170);check(g.state()==AimGuide.BACK&&g.side()==1&&g.text(AimGuide.ROUTE).equals("Berbalik arah"),"half turn");
        g.update(-172);check(g.state()==AimGuide.BACK&&g.side()==1,"side does not jump at a half turn");
        g.update(-130);check(g.state()==AimGuide.LEFT&&g.side()==-1,"then the shorter side");
        check(!g.update(Double.NaN)&&g.state()==AimGuide.UNKNOWN&&g.text(AimGuide.ROUTE).isEmpty(),"unknown compass says nothing");
        check(!g.update(3)&&g.state()==AimGuide.ALIGNED,"no signal when it starts right");
        // 111 m north, then 111 m east.
        List<RouteGeometry.Point> path=Arrays.asList(new RouteGeometry.Point(0,0),new RouteGeometry.Point(.001,0),new RouteGeometry.Point(.001,.001));
        double[] len=RouteGeometry.cumulative(path);double corner=len[1],end=len[2];
        check(near(AimGuide.routeBearing(path,len,0,corner,51),0,1),"north with a position of 51 m");
        check(near(AimGuide.routeBearing(path,len,corner-20,corner,51),0,1),"never looks around the corner");
        check(near(AimGuide.routeBearing(path,len,corner-5,corner,5),90,1),"at the corner the way after it");
        check(near(AimGuide.routeBearing(path,len,corner+30,end,10),90,1)&&near(AimGuide.routeBearing(path,len,end,end,10),90,1),"up to the end");
        check(Double.isNaN(AimGuide.routeBearing(path,len,Double.NaN,corner,10))&&Double.isNaN(AimGuide.routeBearing(path,len,-1,corner,10)),"unknown progress");
        for(int k=0;k<360;k+=15)for(int pitch=0;pitch<=120;pitch+=10)check(near(AimGuide.facing(held(k,pitch),0),k,.1),"facing "+k+" at pitch "+pitch);
        for(int k=0;k<360;k+=15)check(near(AimGuide.facing(held(k,80),0),ArMath.heading(held(k,80),0),.1),"same as the AR compass");
        check(near(AimGuide.facing(held(90,0),.7),90.7,.01),"true north");
        // 50 km route: the length of the journey makes no difference.
        List<RouteGeometry.Point> far=new ArrayList<>();for(int i=0;i<=5000;i++)far.add(new RouteGeometry.Point(0,i*.00009));double[] l=RouteGeometry.cumulative(far);
        for(double at=0;at<l[5000];at+=997)check(near(AimGuide.routeBearing(far,l,at,l[5000],40),90,.5),"long route");
        g.update(-60);check(g.text(AimGuide.RETURN).equals("Ke jalur · putar ke kiri 60°")&&g.text(AimGuide.GOAL).equals("Ke tujuan · putar ke kiri 60°"),"says what it leads to");
        check(AimGuide.kind(true,51,true,Double.NaN,390)==AimGuide.ROUTE,"weak position on the route");
        check(AimGuide.kind(true,10,false,60,9000)==AimGuide.RETURN&&AimGuide.kind(true,50,false,55,9000)==AimGuide.ROUTE,"off the route, beyond the error only");
        check(AimGuide.kind(false,400,false,Double.NaN,6000)==AimGuide.GOAL,"poor position, far destination");
        check(AimGuide.kind(false,400,false,Double.NaN,900)==AimGuide.NOWHERE&&AimGuide.kind(false,Double.NaN,true,0,9000)==AimGuide.NOWHERE,"no direction inside the error");
        RouteGeometry.Point back=AimGuide.nearest(path,len,new RouteGeometry.Point(.0005,.0004),0);
        check(near(ArMath.bearing(new RouteGeometry.Point(.0005,.0004),back),-90,1)&&Math.abs(back.lat-.0005)<1e-6,"nearest point");
        back=AimGuide.nearest(path,len,new RouteGeometry.Point(.0001,.0002),corner+80);check(back.lat>.0009,"not a part already passed");
        System.out.println("Aim guide checks passed");
    }
}
