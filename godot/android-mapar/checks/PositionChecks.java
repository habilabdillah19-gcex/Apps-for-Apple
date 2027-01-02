package com.habilabdillah.geoar;
import java.util.*;
public final class PositionChecks {
    private static void check(boolean valid,String name){if(!valid)throw new AssertionError(name);}
    private static final double D=1/111195.0;
    private static RouteGeometry.Point p(double east,double north){return new RouteGeometry.Point(north*D,east*D);}
    /** Largest and mean error of the engine and of the plain matched position, for a walker on a 400 m street with noisy readings. */
    private static double[] walk(boolean steps,double speed,double noise,double heading,boolean doppler,long seed){
        List<RouteGeometry.Point> path=Arrays.asList(p(0,0),p(0,400));double[] lengths=RouteGeometry.cumulative(path);
        PositionEngine e=new PositionEngine();Random r=new Random(seed);double truth=0,plain=0,drift=0,sum=0,sumPlain=0,jump=0,jumpPlain=0,before=0,beforePlain=0;int n=0;long next=0;
        for(int t=0;t<240;t++){
            long now=(t+1)*1_000_000_000L;
            // Location noise is correlated in time, as in a street with tall buildings.
            drift=.8*drift+.6*noise*r.nextGaussian();truth=Math.min(400,speed*t);
            RouteGeometry.Match m=RouteGeometry.match(path,lengths,p(0,Math.max(0,truth+drift)),plain,60);plain=m.meters;
            e.fix(m.raw,noise*1.5,doppler?speed:Double.NaN,now,400);
            if(steps&&speed>0)for(int k=0;k<2;k++)e.step(speed/2,heading,path,lengths,now+k*500_000_000L);
            if(t<30)continue;
            double a=Math.abs(e.at()-truth),b=Math.abs(plain-truth);sum+=a;sumPlain+=b;n++;
            if(t>30){jump+=Math.abs(e.at()-before-speed);jumpPlain+=Math.abs(plain-beforePlain-speed);}before=e.at();beforePlain=plain;
        }
        return new double[]{sum/n,sumPlain/n,jump/n,jumpPlain/n,e.sigma()};
    }
    public static void main(String[] args){
        double[] total=new double[4],still=new double[4],smooth=new double[4],blind=new double[4];int runs=40;
        for(int s=0;s<runs;s++){
            double[] a=walk(true,1.3,8,5,true,s),b=walk(false,0,8,Double.NaN,true,s),c=walk(false,1.3,8,Double.NaN,true,s),d=walk(false,1.3,8,Double.NaN,false,s);
            for(int i=0;i<4;i++){total[i]+=a[i]/runs;still[i]+=b[i]/runs;smooth[i]+=c[i]/runs;blind[i]+=d[i]/runs;}
        }
        System.out.printf(Locale.US,"walking: error %.1f m (before %.1f), jitter %.2f m/s (before %.2f)%n",total[0],total[1],total[2],total[3]);
        System.out.printf(Locale.US,"standing: error %.1f m (before %.1f); no steps %.1f (%.1f); no steps or speed %.1f (%.1f)%n",still[0],still[1],smooth[0],smooth[1],blind[0],blind[1]);
        check(total[0]<.75*total[1]&&total[2]<.6*total[3],"steadier and closer while walking");
        check(still[0]<.6*still[1],"stands still when the walker does");
        check(smooth[0]<smooth[1]&&blind[0]<1.3*blind[1],"works without detected steps");
        List<RouteGeometry.Point> path=Arrays.asList(p(0,0),p(0,100),p(100,100));double[] lengths=RouteGeometry.cumulative(path);
        PositionEngine e=new PositionEngine();e.step(.7,0,path,lengths,1);check(!e.ready(),"no position before the first reading");
        e.fix(10,5,Double.NaN,1,200);for(int i=0;i<10;i++)e.step(.7,0,path,lengths,2+i);
        check(Math.abs(e.at()-17)<.01,"ten steps along the street");
        double sure=e.sigma();for(int i=0;i<10;i++)e.step(.7,180,path,lengths,20+i);check(Math.abs(e.at()-17)<.01&&e.sigma()>sure,"walking away does not advance");
        for(int i=0;i<200;i++)e.step(.7,0,path,lengths,40+i);check(e.at()<=30.01,"steps alone stop after 20 m");
        e.start(110,5,1000);e.step(.7,90,path,lengths,1001);check(Math.abs(e.at()-110.7)<.01,"follows the street after the corner");
        e.start(50,5,0);e.fix(140,5,0,1_000_000_000L,200);e.fix(140,5,0,2_000_000_000L,200);check(e.at()<51,"one stray reading is ignored");
        e.fix(141,5,0,3_000_000_000L,200);check(Math.abs(e.at()-141)<.01,"three equal strays are believed");
        double held=e.at();e.fix(Double.NaN,5,0,4_000_000_000L,200);e.fix(100,0,0,5_000_000_000L,200);check(e.at()==held,"invalid readings change nothing");
        for(double pace:new double[]{1.3,3}){
            e.reset();double worst=0,late=0;for(int i=0;i<60;i++){e.fix(pace*i,20,0,(i+1)*1_000_000_000L,200);late=Math.abs(e.at()-pace*i);worst=Math.max(worst,late);}
            check(worst<=20.01&&late<20,"a speed wrongly reported as zero cannot leave the walker behind");
        }
        // 1.8 steps a second, device tilted, 50 readings a second.
        PositionEngine.Steps steps=new PositionEngine.Steps();Random r=new Random(4);int count=0;
        for(int i=0;i<50*20;i++){double t=i/50.0,a=9.81+2.2*Math.sin(2*Math.PI*1.8*t)+.25*r.nextGaussian();count+=steps.add((long)(t*1e9)+1,.5*a,.3*a,.812*a);}
        check(count>=33&&count<=37,"counts steps: "+count);check(steps.stride()>.6&&steps.stride()<.8,"stride "+steps.stride());
        steps=new PositionEngine.Steps();count=0;for(int i=0;i<50*20;i++)count+=steps.add((long)(i*2e7)+1,.2*r.nextGaussian(),.2*r.nextGaussian(),9.81+.2*r.nextGaussian());
        check(count==0,"a resting device has no steps");
        count=0;for(int i=0;i<50*20;i++){double t=i/50.0;count+=steps.add((long)(100e9+t*1e9),0,0,9.81+(t%5<.1?6:t%5<.2?-5:0));}
        check(count==0,"single knocks are not steps");
        System.out.println("Position engine checks passed");
    }
}
