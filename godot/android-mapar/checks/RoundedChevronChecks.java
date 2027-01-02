package com.habilabdillah.geoar;
public final class RoundedChevronChecks {
    private static void check(boolean valid,String name){if(!valid)throw new AssertionError(name);}
    public static void main(String[] args){
        RoundedChevron c=new RoundedChevron(.43,-.23,.5,.13,8);
        double shoelace=0,parts=0,minX=9,maxX=-9,minY=9,maxY=-9;int n=c.outline.length;
        for(int i=0;i<n;i++){
            double[] a=c.outline[i],b=c.outline[(i+1)%n];shoelace+=a[0]*b[1]-b[0]*a[1];
            minX=Math.min(minX,a[0]);maxX=Math.max(maxX,a[0]);minY=Math.min(minY,a[1]);maxY=Math.max(maxY,a[1]);
        }
        for(int i=0;i<c.triangles.length;i+=3){
            double[] a=c.outline[c.triangles[i]],b=c.outline[c.triangles[i+1]],d=c.outline[c.triangles[i+2]];
            double area=(b[0]-a[0])*(d[1]-a[1])-(d[0]-a[0])*(b[1]-a[1]);
            check(area<0,"consistent winding "+i/3);parts+=area;
        }
        check(Math.abs(shoelace-parts)<1e-9,"triangles cover the outline once "+shoelace+" "+parts);
        check(Math.abs(minX+maxX)<1e-9&&maxX<=.5601&&minY>=-.3601&&maxY<=.7,"stays inside the previous footprint");
        for(int i:c.bounds)check(i>=0&&i<n,"bounds index");
        System.out.println("Rounded chevron mesh checks passed");
    }
}
