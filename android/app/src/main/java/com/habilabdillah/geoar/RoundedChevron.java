package com.habilabdillah.geoar;

import java.util.*;

/** Flat chevron with round ends and a round tip, as non-overlapping triangles so transparency stays even. */
final class RoundedChevron {
    /** Outline points {side, forward} in metres, in drawing order. */
    final double[][] outline;
    final int[] triangles;
    /** Points that bound the shape, for ground checks that are too costly to run on every vertex. */
    final int[] bounds;
    RoundedChevron(double halfWidth,double back,double tip,double radius,int steps){
        double length=Math.hypot(halfWidth,tip-back),dx=halfWidth/length,dy=(tip-back)/length;
        // Outer normal of the left leg; the right leg mirrors it.
        double nx=-dy,ny=dx;
        List<double[]> points=new ArrayList<>();List<Integer> mesh=new ArrayList<>();
        double normal=Math.atan2(ny,nx);
        // Left end cap: from the inner side, around the back, to the outer side.
        for(int i=0;i<=steps;i++)points.add(arc(-halfWidth,back,normal+Math.PI-Math.PI*i/steps,radius));
        int outerLeft=steps;
        // Tip: arc from the left outer normal to the right outer normal.
        int tipStart=points.size();double mirrored=Math.PI-normal;
        for(int i=0;i<=steps;i++)points.add(arc(0,tip,normal+(mirrored-normal)*i/steps,radius));
        int tipEnd=points.size()-1;
        int rightStart=points.size();
        for(int i=0;i<=steps;i++)points.add(arc(halfWidth,back,mirrored-Math.PI*i/steps,radius));
        int innerRight=points.size()-1;
        int inner=points.size();points.add(new double[]{0,tip-radius/dx});
        for(int i=1;i<steps;i++)add(mesh,outerLeft,i-1,i);
        add(mesh,0,outerLeft,tipStart);add(mesh,0,tipStart,inner);
        for(int i=tipStart;i<tipEnd;i++)add(mesh,inner,i,i+1);
        add(mesh,inner,tipEnd,rightStart);add(mesh,inner,rightStart,innerRight);
        for(int i=rightStart+1;i<innerRight;i++)add(mesh,rightStart,i,i+1);
        outline=points.toArray(new double[0][]);
        triangles=new int[mesh.size()];for(int i=0;i<triangles.length;i++)triangles[i]=mesh.get(i);
        bounds=new int[]{steps/2,outerLeft,(tipStart+tipEnd)/2,rightStart,rightStart+steps/2,innerRight,0};
    }
    private static double[] arc(double x,double y,double angle,double radius){return new double[]{x+radius*Math.cos(angle),y+radius*Math.sin(angle)};}
    private static void add(List<Integer> mesh,int a,int b,int c){mesh.add(a);mesh.add(b);mesh.add(c);}
}
