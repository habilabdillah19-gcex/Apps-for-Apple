package com.habilabdillah.geoar;

import java.nio.file.*;
import java.util.*;

/** Layout of the AR frame for Godot. With a file name it also writes the frame that uji/uji.gd reads on the other side. */
final class GodotPacketChecks {
    static int count=0;
    static void check(boolean ok,String what){count++;if(!ok)throw new AssertionError(what);}
    public static void main(String[] args)throws Exception{
        RouteGeometry.Point a=new RouteGeometry.Point(0,0),b=new RouteGeometry.Point(30/ArMath.METRES_PER_DEGREE,0),c=new RouteGeometry.Point(30/ArMath.METRES_PER_DEGREE,40/ArMath.METRES_PER_DEGREE);
        List<RouteGeometry.Point> path=Arrays.asList(a,b,c);double[] lengths=RouteGeometry.cumulative(path);
        Ar3dPlan plan=new Ar3dPlan();float[] camera=Ar3dPlan.levelCamera();double[] lens=Ar3dPlan.projection(40,65,Ar3dPlan.NEAR_PLANE,Ar3dPlan.FAR_PLANE);
        plan.flow(path,lengths,a,12,Ar3dPlan.NEAR,Ar3dPlan.NEAR+Ar3dPlan.SPAN,Ar3dPlan.SPACING,3.2,true,null);
        plan.path(path,lengths,a,14,14+Ar3dPlan.SPAN);plan.feet(0,-12,0,false);
        check(plan.turn(b,a,0,-12,18,90,"1.8 km",GodotPacket.ADVANCE,1,3.2,true),"turn sign");
        plan.pin(20,-30,0,-12,true,3.2,true);
        check(plan.words("0123456789 mk,±",GodotPacket.ADVANCE,0,1,-9,0,0,1,Ar3dPlan.AMBER),"every glyph has a width");
        for(Ar3dPlan.Item item:plan.items)check(Arrays.asList(GodotPacket.MESHES).contains(item.mesh),item.mesh+" is known to Godot");
        float[] p=GodotPacket.pack(7,Ar3dPlan.BLUE,plan,camera,lens);
        check(p.length==GodotPacket.HEAD+2+2*Ar3dPlan.RIBBON+GodotPacket.ITEM*plan.items.size(),"length");
        check(p[0]==7&&p[1]==Ar3dPlan.BLUE&&p[15]==Ar3dPlan.EYE,"head");check(Math.abs(p[19]-1/Math.tan(Math.toRadians(32.5)))<1e-5,"projection");
        int at=GodotPacket.HEAD;check(p[at]==Ar3dPlan.RIBBON,"ribbon");at+=1+2*Ar3dPlan.RIBBON;check(p[at++]==plan.items.size(),"items");
        for(Ar3dPlan.Item item:plan.items){
            check(GodotPacket.MESHES[(int)p[at]].equals(item.mesh),"mesh");check(p[at+1]==(item.tint==Ar3dPlan.MINT?Ar3dPlan.BLUE:item.tint),"path colour replaces mint only");
            check(p[at+2]==item.matrix[0]&&p[at+5]==item.matrix[4]&&p[at+10]==item.matrix[10]&&p[at+13]==item.matrix[14],"matrix");at+=GodotPacket.ITEM;
        }
        check(at==p.length,"end");
        float[] none=GodotPacket.empty(3);check(none[0]==3&&none[GodotPacket.HEAD]==0&&none[GodotPacket.HEAD+1]==0,"empty frame");
        if(args.length>0){
            StringBuilder names=new StringBuilder(),numbers=new StringBuilder();
            for(String n:GodotPacket.MESHES)names.append(names.length()==0?"":",").append('"').append(n).append('"');
            for(float v:p)numbers.append(numbers.length()==0?"":",").append(v);
            Files.writeString(Path.of(args[0]),"{\"nama\":["+names+"],\"bingkai\":["+numbers+"]}\n");
        }
        System.out.println(count+" packet checks passed");
    }
}
