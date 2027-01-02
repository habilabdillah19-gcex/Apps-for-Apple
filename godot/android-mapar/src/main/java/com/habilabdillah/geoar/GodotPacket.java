package com.habilabdillah.geoar;

import java.util.*;

/**
 * One AR frame as plain numbers for skrip/lapisan_ar.gd. Both sides must agree on this layout:
 * [layer, path tint, 16 camera, p0, p5, p8, p9, ribbon points, x z per point, items, then per item mesh, tint, 12 matrix].
 * The matrix has three axes and the position, in metres: x east, y up, z south. Pure, so it can be checked on a computer.
 */
final class GodotPacket {
    static final int HEAD=22,ITEM=14;
    /** Order is the mesh number in the packet. Letters come after the shapes. */
    static final String[] MESHES={"path_light","path_shadow","path_glass","path_core","path_rim",
        "turn_disc","turn_ring","turn_rim","turn_left","turn_right","turn_up",
        "pin_light","pin_shadow","pin_ring","pin_ring2","arrive_light","arrive_ring","pin_beam","pin_beam2","pin_body","pin_eye",
        "me_light","me_ring","me_weak_light","me_weak_ring","mote",
        "g0_face","g1_face","g2_face","g3_face","g4_face","g5_face","g6_face","g7_face","g8_face","g9_face","gm_face","gk_face","g,_face","g±_face"};
    private static final Map<String,Integer> NUMBER=new HashMap<>();
    /** Widths of the digits in model/angka.glb. */
    static final Map<String,Float> ADVANCE=new HashMap<>();
    static{
        for(int i=0;i<MESHES.length;i++)NUMBER.put(MESHES[i],i);
        String glyphs="0123456789mk,± ";float[] widths={.614f,.364f,.536f,.522f,.708f,.579f,.548f,.569f,.588f,.548f,.922f,.569f,.275f,.578f,.28f};
        for(int i=0;i<widths.length;i++)ADVANCE.put(glyphs.substring(i,i+1),widths[i]);
    }
    static float[] empty(int layer){float[] p=new float[HEAD+2];p[0]=layer;return p;}
    static float[] pack(int layer,int path,Ar3dPlan plan,float[] camera,double[] projection){
        int ribbon=plan.ribbon==null?0:plan.ribbon.length/2,known=0;
        for(Ar3dPlan.Item item:plan.items)if(NUMBER.containsKey(item.mesh))known++;
        float[] p=new float[HEAD+2+2*ribbon+ITEM*known];
        p[0]=layer;p[1]=path;System.arraycopy(camera,0,p,2,16);
        p[18]=(float)projection[0];p[19]=(float)projection[5];p[20]=(float)projection[8];p[21]=(float)projection[9];
        int at=HEAD;p[at++]=ribbon;if(ribbon>0){System.arraycopy(plan.ribbon,0,p,at,2*ribbon);at+=2*ribbon;}
        p[at++]=known;
        for(Ar3dPlan.Item item:plan.items){
            Integer mesh=NUMBER.get(item.mesh);if(mesh==null)continue;
            p[at++]=mesh;p[at++]=item.tint==Ar3dPlan.MINT?path:item.tint;
            for(int column=0;column<4;column++)for(int row=0;row<3;row++)p[at++]=item.matrix[4*column+row];
        }
        return p;
    }
}
