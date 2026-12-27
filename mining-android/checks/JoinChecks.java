package com.habilabdillah.miningar;
import java.util.*;
public final class JoinChecks {
    static Design.Vertex p(double x,double y,double z){return new Design.Vertex(x,y,z);}
    static Design.StringLine l(String name,Design.Vertex...v){return new Design.StringLine(name,Arrays.asList(v),false);}
    static void verify(int extra, Design.StringLine... lines){
        Design d=new Design(Arrays.asList(lines),0,6);
        int base=Geometry.build(d,Geometry.Window.ALL).segments;
        if(CameraJoins.build(d,Geometry.Window.ALL,d.layers(),true).segments!=base+extra||
           CameraJoins.build(d,Geometry.Window.ALL,d.layers(),false).segments!=base)throw new AssertionError();
    }
    public static void main(String[] args){
        Design.StringLine a=l("pit / crest",p(-4,0,0),p(-.03,0,0)),b=l("pit / road",p(0,-2,0),p(0,2,0));
        verify(1,a,b);
        verify(0,a,b,l("pit / toe",p(.01,-1,0),p(.01,1,0)));
        verify(0,a,l("other / road",p(0,-2,0),p(0,2,0)));
        verify(0,a,l("pit / road",p(0,-2,.5),p(0,2,.5)));
        verify(0,a,l("pit / road",p(-.03,-2,0),p(-.03,2,0)));
        verify(1,l("ring",p(0,0,0),p(1,0,0),p(0,1,0),p(.02,0,0)));
        verify(1,a,l("pit / link",p(0,0,0),p(2,1,0)));
        Design d=new Design(Arrays.asList(a,b),0,6);
        if(CameraJoins.build(d,Geometry.Window.ALL,Collections.singleton(a.layer),true).segments!=2)throw new AssertionError();
        System.out.println("PASS camera seams, ambiguity, closure, XYZ separation, file and layer isolation");
    }
}
