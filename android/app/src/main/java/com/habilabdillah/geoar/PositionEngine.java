package com.habilabdillah.geoar;

import java.util.List;

/**
 * Steadier position along the route for a walker. Steps and compass move it between location readings,
 * and each reading pulls it back in proportion to how sure both are. It never widens an accuracy limit:
 * the reading itself still decides whether guidance may be shown.
 */
final class PositionEngine {
    /** Steps alone carry the position this far past the last reading, no further. */
    static final double MAX_ALONE=20;
    private double at=Double.NaN,variance=0,alone=0;private long stamp=0,lastStep=Long.MIN_VALUE/2;private int strayed=0;private double pace=Double.NaN;private long distrust=0;
    boolean ready(){return Double.isFinite(at);}
    double at(){return at;}
    double sigma(){return Math.sqrt(variance);}
    void reset(){at=Double.NaN;variance=0;alone=0;stamp=0;strayed=0;distrust=0;pace=Double.NaN;}
    void start(double progress,double accuracy,long nanos){at=progress;variance=square(Math.max(3,accuracy));alone=0;stamp=nanos;strayed=0;}
    private static double square(double v){return v*v;}
    /** One detected step. The heading may be unknown (NaN), then the walker is taken to follow the route, with less certainty. */
    void step(double stride,double heading,List<RouteGeometry.Point> path,double[] lengths,long nanos){
        if(!ready())return;
        lastStep=nanos;double along=stride,doubt=.35;
        if(Double.isFinite(heading)){
            double[] t=ArMath.tangent(path,lengths,at);double off=Math.abs(ArMath.wrap(heading-Math.toDegrees(Math.atan2(t[0],t[1]))));
            // Looking or walking away from the route: no advance, and the next reading counts for more.
            if(off>60){along=0;doubt=.7;}else along=stride*Math.cos(Math.toRadians(off));
        }else doubt=.5;
        // Steps on the spot: the device itself measures that it does not move.
        if(Double.isFinite(pace)&&pace<.3)along=0;
        along=Math.min(along,Math.max(0,MAX_ALONE-alone));alone+=along;
        at=Math.min(lengths[lengths.length-1],at+along);variance+=square(doubt);
    }
    /** A location reading matched to the route. Speed in m/s, or NaN when the device gives none. */
    void fix(double matched,double accuracy,double speed,long nanos,double total){
        if(!Double.isFinite(matched)||!(accuracy>0))return;
        if(!ready()){start(matched,accuracy,nanos);return;}
        double dt=Math.max(0,Math.min(10,(nanos-stamp)/1e9));if(nanos-stamp<400_000_000L)return;stamp=nanos;pace=speed;
        if(nanos<distrust)speed=Double.NaN;
        boolean stepping=nanos-lastStep<2_000_000_000L;
        if(!stepping){
            // Wheelchair, stroller or smooth steps: the measured speed carries the position. Without one, readings count for more.
            if(!Double.isFinite(speed))variance+=20*dt;
            else if(speed>.6){at=Math.min(total,at+Math.min(speed,4)*dt);variance+=.25*dt;}
            else variance+=.01*dt;
        }
        alone=0;
        double noise=square(Math.max(3,accuracy)),gap=matched-at;
        if(Math.abs(gap)>3*Math.sqrt(variance+noise)){if(++strayed>=3)start(matched,accuracy,nanos);return;}
        strayed=0;double gain=variance/(variance+noise);at=Math.max(0,Math.min(total,at+gain*gap));variance*=1-gain;
        // Some devices report no movement while there is. The estimate may smooth a reading, never leave it behind.
        double leash=Math.max(5,accuracy),held=Math.max(matched-leash,Math.min(matched+leash,at));
        if(held!=at){at=held;if(!stepping)distrust=nanos+10_000_000_000L;}
    }

    /** Finds walking steps in the accelerometer. Works without a permission, unlike the system step sensor. */
    static final class Steps {
        static final int RHYTHM=4;
        private double slow=9.81,fast=0;private boolean armed=false;private long before=0,last=0;private int run=0;private double stride=.7;
        double stride(){return stride;}
        /** Returns how many steps to add now: none, one, or the first ones once a rhythm is clear. */
        int add(long nanos,double x,double y,double z){
            double size=Math.sqrt(x*x+y*y+z*z),dt=before==0?0:(nanos-before)/1e9;before=nanos;
            if(dt<=0||dt>.5){armed=false;run=0;fast=0;slow=size;return 0;}
            slow+=(size-slow)*(1-Math.exp(-dt/.8));fast+=(size-slow-fast)*(1-Math.exp(-dt/.05));
            if(fast<-.35)armed=true;
            if(!armed||fast<.7)return 0;
            armed=false;double pause=(nanos-last)/1e9;
            if(last!=0&&pause<.28)return 0;
            last=nanos;
            if(pause>1.1){run=1;return 0;}
            run++;stride=Math.max(.45,Math.min(.95,.36+.19/pause));
            return run<RHYTHM?0:run==RHYTHM?RHYTHM:1;
        }
    }
}
