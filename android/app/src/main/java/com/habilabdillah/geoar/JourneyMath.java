package com.habilabdillah.geoar;

import java.util.*;
final class JourneyMath {
    /** Local geometry window plus bounded simplified full-route preview. */
    static int[] window(double[] lengths,double progress,double back,double forward){
        int from=Math.max(0,RouteGeometry.lowerBound(lengths,Math.max(0,progress-back))-1);
        int end=Math.min(lengths.length-1,RouteGeometry.lowerBound(lengths,progress+forward));
        return new int[]{from,Math.min(lengths.length-1,Math.max(from+1,end))};
    }
    static List<RouteGeometry.Point> overview(List<RouteGeometry.Point> pts,int max){
        if(pts.size()<=max)return pts;
        ArrayList<RouteGeometry.Point> out=new ArrayList<>();
        for(int i=0;i<max;i++)out.add(pts.get((int)Math.round(i*(pts.size()-1d)/(max-1))));
        return out;
    }
    static String duration(double seconds){
        long min=Math.max(1,(long)Math.ceil(seconds/60.0)),days=min/1440,h=(min%1440)/60,m=min%60;
        if(days>0)return days+" hari "+h+" jam";
        if(h>0)return h+" jam "+m+" menit";
        return m+" menit";
    }
    static int nextStep(double[] lengths,int[] indices,double progress){
        int l=0,h=indices.length;while(l<h){int m=(l+h)>>>1;if(lengths[indices[m]]<=progress+12)l=m+1;else h=m;}
        return Math.min(indices.length-1,Math.max(1,l));
    }
}
