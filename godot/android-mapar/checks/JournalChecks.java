package com.habilabdillah.geoar;
import java.util.*;
public final class JournalChecks {
    private static void check(boolean valid,String name){if(!valid)throw new AssertionError(name);}
    private static final TimeZone WIB=TimeZone.getTimeZone("Asia/Jakarta");
    private static long at(int y,int m,int d,int h){Calendar c=Calendar.getInstance(WIB,Locale.ROOT);c.clear();c.set(y,m-1,d,h,0,0);return c.getTimeInMillis();}
    public static void main(String[] args){
        long wednesday=at(2026,12,23,22),monday=at(2026,12,21,0);
        check(JournalMath.weekStart(wednesday,WIB)==monday&&JournalMath.weekStart(monday,WIB)==monday,"week starts on Monday");
        check(JournalMath.weekStart(at(2026,12,27,23),WIB)==monday,"Sunday belongs to the week before");
        check(JournalMath.weekStart(at(2027,1,1,8),WIB)==at(2026,12,28,0),"week crosses the new year");
        check(JournalMath.monthStart(wednesday,WIB)==at(2026,12,1,0),"month start");
        check(JournalMath.monthStart(at(2026,12,1,3),WIB)==at(2026,12,1,0),"month follows the local date, not UTC");
        check(JournalMath.date(at(2026,12,20,9),wednesday,WIB).equals("20 Desember")&&JournalMath.date(at(2025,2,3,9),wednesday,WIB).equals("3 Februari 2025"),"dates");
        check(JournalMath.date(at(2026,12,23,1),wednesday,WIB).equals("Hari ini")&&JournalMath.date(at(2026,12,22,23),wednesday,WIB).equals("Kemarin"),"recent dates");
        check(JournalMath.km(3240).equals("3,2")&&JournalMath.percent(3240,5000)==64&&JournalMath.percent(9,5)==100&&JournalMath.percent(1,0)==0,"numbers");
        RouteGeometry.Point tugu=new RouteGeometry.Point(-6.60125,106.80535);double m=1/111195.0;
        List<RouteGeometry.Point> known=Arrays.asList(new RouteGeometry.Point(-6.5,106.8),tugu);
        check(JournalMath.same(known,new RouteGeometry.Point(-6.60125+45*m,106.80535))==1,"return visit within 50 m");
        check(JournalMath.same(known,new RouteGeometry.Point(-6.60125+55*m,106.80535))==-1&&JournalMath.same(new ArrayList<>(),tugu)==-1,"new place beyond 50 m");
        JournalMath.Confirm c=new JournalMath.Confirm();long s=1_000_000_000L;
        check(!c.update(s,true)&&!c.update(s,true)&&!c.update(2*s,true)&&c.update(3*s,true),"three separate readings");
        c.reset();check(!c.update(s,true)&&!c.update(2*s,true)&&!c.update(3*s,false)&&!c.update(4*s,true)&&!c.update(5*s,true)&&c.update(6*s,true),"a far reading starts over");
        c.reset();check(!c.update(s,true)&&!c.update(2*s,true)&&!c.update(20*s,true),"old readings do not count");
        JournalMath.WalkMeter w=new JournalMath.WalkMeter();w.start(0,0);
        for(int i=1;i<=100;i++)w.add(i*1.3,8,i*1000);
        check(Math.abs(w.metres()-130)<.01,"steady walk");
        w.add(200,60,101_000);check(Math.abs(w.metres()-130)<.01,"weak position is not counted");
        w.add(132,8,110_000);check(Math.abs(w.metres()-132)<.01,"gap is closed by the next accurate position");
        w.add(1132,8,111_000);check(w.metres()<=136.01,"a jump is not walked");
        double before=w.metres();w.add(1100,8,120_000);check(w.metres()==before,"never counts backwards");
        w.rebase(0,120_000);w.add(10,8,130_000);check(Math.abs(w.metres()-before-10)<.01,"new route keeps the metres walked");
        System.out.println("Journal checks passed");
    }
}
