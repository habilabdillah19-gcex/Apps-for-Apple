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
    /** A step is done this close to its point: the matched position of a walker who cuts the corner stops short of it. */
    static final double STEP_DONE_METRES=3;
    static int nextStep(double[] lengths,int[] indices,double progress){
        int l=0,h=indices.length;while(l<h){int m=(l+h)>>>1;if(lengths[indices[m]]<=progress+STEP_DONE_METRES)l=m+1;else h=m;}
        return Math.min(indices.length-1,Math.max(1,l));
    }
    /** Travel time that stops at the first arrival, and runs on only when the traveller really walks away again. */
    static final class TripClock {
        static final double LEFT_METRES=40;
        private long started=0,arrived=0;
        void start(long now){started=now;arrived=0;}
        void arrive(long now){if(started>0&&arrived==0)arrived=now;}
        void leave(){arrived=0;}
        long elapsed(long now){return started<=0?0:Math.max(0,(arrived>0?arrived:now)-started);}
    }
}
