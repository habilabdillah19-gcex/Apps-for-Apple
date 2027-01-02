package com.habilabdillah.geoar;

import java.util.List;

/** Pure geometry and experience policy. No navigation confidence is implied by animation. */
final class ArExperience {
    static final double WORLD_INTERVAL=2.5, SENSOR_INTERVAL=6;
    static double clamp(double x){return Math.max(0,Math.min(1,x));}
    static double ease(double x){x=clamp(x);return x*x*(3-2*x);}
    static double first(double progress,double near,double spacing){
        return Math.ceil((Math.max(0,progress)+near)/spacing)*spacing;
    }
    static float opacity(double delta,double near,double far){
        return (float)(ease((delta-near)/1.4)*ease((far-delta)/3));
    }
    static float pulse(double at,double spacing,long time,boolean motion){
        return pulse(at,spacing,time,motion,0);
    }
    static float pulse(double at,double spacing,long time,boolean motion,double speed){
        if(!motion)return .78f;
        return (float)(.76+(.12+.04*clamp(speed/2))*Math.sin(time/430.0-at/spacing*.84));
    }
    static double targetAngle(List<RouteGeometry.Point> path,double[] lengths,RouteGeometry.Point from,double progress,double heading,double accuracy){
        if(!Double.isFinite(heading)||path.size()<2||!Double.isFinite(progress))return Double.NaN;
        double total=lengths[lengths.length-1];
        RouteGeometry.Point target=ArMath.at(path,lengths,Math.min(total,progress+Math.max(12,accuracy+5)));
        if(RouteGeometry.distance(from,target)<3)return Double.NaN;
        return ArMath.wrap(ArMath.bearing(from,target)-heading);
    }
    /** Bearing to a point on the current route, never an asserted ground path. Do not aim across a turn or within the uncertainty radius. */
    static double fallbackBearing(List<RouteGeometry.Point> path,double[] lengths,RouteGeometry.Point from,double progress,double nextAt,double heading,double accuracy,double away){
        if(path.size()<2||lengths.length!=path.size()||!Double.isFinite(progress)||progress<0||!Double.isFinite(nextAt)
            ||!Double.isFinite(heading)||!Double.isFinite(accuracy)||accuracy<=0||accuracy>80
            ||!Double.isFinite(away)||away<0||away>Math.min(30,Math.max(15,accuracy)))return Double.NaN;
        double total=lengths[lengths.length-1],minimum=Math.max(15,2*accuracy);
        double at=Math.min(Math.min(total,nextAt),progress+Math.max(30,2.5*accuracy));
        if(at<=progress||at-progress<minimum)return Double.NaN;
        RouteGeometry.Point target=ArMath.at(path,lengths,at);
        if(RouteGeometry.distance(from,target)<minimum)return Double.NaN;
        return ArMath.wrap(ArMath.bearing(from,target)-heading);
    }
    /** Symbolic next maneuver only. Never use a turn symbol as an absolute compass bearing. */
    static double maneuverAngle(String instruction){
        if(instruction==null)return Double.NaN;
        String s=instruction.trim().toLowerCase(java.util.Locale.ROOT);
        if(s.matches("^(belok|berbelok|turn|bear)\\b.*")){
            boolean left=s.matches(".*\\b(kiri|left)\\b.*"),right=s.matches(".*\\b(kanan|right)\\b.*");
            if(left!=right)return left?-90:90;
        }
        if(s.matches("^(lurus|terus lurus|lanjutkan lurus|jalan lurus|go straight|continue straight)\\b.*"))return 0;
        return Double.NaN;
    }
    /** Hysteresis prevents a rapidly flickering left/right cue near the viewport edge. */
    static int edge(double angle,double threshold,int previous){
        if(!Double.isFinite(angle))return 0;
        double abs=Math.abs(angle);
        if(previous==0)return abs>threshold?(angle<0?-1:1):0;
        if(abs<threshold-10)return 0;
        if(abs>threshold&&(angle<0?-1:1)!=previous)return angle<0?-1:1;
        return previous;
    }
    static int turn(List<RouteGeometry.Point> points,double[] lengths,double at){
        double total=lengths[lengths.length-1];
        if(at<4||total-at<4)return 0;
        RouteGeometry.Point a=ArMath.at(points,lengths,at-8),b=ArMath.at(points,lengths,at),c=ArMath.at(points,lengths,at+8);
        if(RouteGeometry.distance(a,b)<2||RouteGeometry.distance(b,c)<2)return 0;
        double angle=ArMath.wrap(ArMath.bearing(b,c)-ArMath.bearing(a,b));
        return Math.abs(angle)>=30?(angle<0?-1:1):0;
    }
    static String shortName(String name){
        if(name==null)return "";
        String s=name.split(",",2)[0].trim();
        return s.length()>32?s.substring(0,29)+"…":s;
    }
    /** Count independent, fresh, accurate fixes near both route endpoint and selected destination. */
    static final class Arrival {
        private long last=-1;
        private int count;
        void reset(){last=-1;count=0;}
        boolean update(long fixStamp,double accuracy,double remaining,double goalDistance,double endDistance,boolean valid){
            if(!valid||!Double.isFinite(accuracy)||accuracy<0||accuracy>10||remaining<0||remaining>12||goalDistance>12||endDistance>12
                ||!Double.isFinite(goalDistance)||!Double.isFinite(endDistance)||!Double.isFinite(remaining)){reset();return false;}
            if(fixStamp<=0)return false;
            if(fixStamp!=last){
                if(last>0&&(fixStamp<last||fixStamp-last>8_000_000_000L))count=0;
                last=fixStamp;count++;
            }
            return count>=3;
        }
    }
}
