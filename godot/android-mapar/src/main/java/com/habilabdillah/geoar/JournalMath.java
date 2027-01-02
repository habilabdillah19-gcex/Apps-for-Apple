package com.habilabdillah.geoar;

import java.util.*;

/** Rules of the personal journal: what counts as walked, as the same place, and as this week or month. No storage here. */
final class JournalMath {
    static final double SAME_PLACE_METRES=50,MIN_TRIP_METRES=20;
    static final int MAX_WEEK_KM=50,MAX_MONTH_PLACES=30;
    private static final String[] MONTHS={"Januari","Februari","Maret","April","Mei","Juni","Juli","Agustus","September","Oktober","November","Desember"};
    private JournalMath(){}
    private static Calendar midnight(long now,TimeZone zone){
        Calendar c=Calendar.getInstance(zone,Locale.ROOT);c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY,0);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);return c;
    }
    /** Weeks start on Monday, whatever the language of the device is. */
    static long weekStart(long now,TimeZone zone){
        Calendar c=midnight(now,zone);c.add(Calendar.DAY_OF_MONTH,-((c.get(Calendar.DAY_OF_WEEK)+5)%7));return c.getTimeInMillis();
    }
    static long monthStart(long now,TimeZone zone){Calendar c=midnight(now,zone);c.set(Calendar.DAY_OF_MONTH,1);return c.getTimeInMillis();}
    static String date(long at,long now,TimeZone zone){
        Calendar day=midnight(at,zone),today=midnight(now,zone);
        if(day.equals(today))return "Hari ini";
        Calendar yesterday=(Calendar)today.clone();yesterday.add(Calendar.DAY_OF_MONTH,-1);
        if(day.equals(yesterday))return "Kemarin";
        String text=day.get(Calendar.DAY_OF_MONTH)+" "+MONTHS[day.get(Calendar.MONTH)];
        return day.get(Calendar.YEAR)==today.get(Calendar.YEAR)?text:text+" "+day.get(Calendar.YEAR);
    }
    static String km(double metres){return String.format(new Locale("id","ID"),"%.1f",Math.max(0,metres)/1000);}
    static int percent(double value,double goal){return goal<=0?0:(int)Math.max(0,Math.min(100,Math.floor(100*value/goal+1e-9)));}
    /** Closest known place within the radius, or -1 for a new one. */
    static int same(List<RouteGeometry.Point> known,RouteGeometry.Point p){
        int best=-1;double least=SAME_PLACE_METRES;
        for(int i=0;i<known.size();i++){double d=RouteGeometry.distance(known.get(i),p);if(d<=least){least=d;best=i;}}
        return best;
    }
    /** Three separate accurate readings near the destination. One stray reading is not an arrival. */
    static final class Confirm {
        private long last=0;private int count=0;
        void reset(){last=0;count=0;}
        boolean update(long stamp,boolean near){
            if(!near||stamp<=0){reset();return false;}
            if(stamp!=last){if(last>0&&(stamp<last||stamp-last>8_000_000_000L))count=0;last=stamp;count++;}
            return count>=3;
        }
    }
    /** Metres walked: progress on the route between accurate positions, at a pace a person can walk or run. */
    static final class WalkMeter {
        static final double ACCURACY=25,PACE=4;
        private double from=Double.NaN,metres=0;private long since=0;
        void start(double progress,long now){from=progress;since=now;metres=0;}
        /** A new route starts at zero again; what was walked stays. */
        void rebase(double progress,long now){from=progress;since=now;}
        void add(double progress,double accuracy,long now){
            if(!Double.isFinite(from)||!Double.isFinite(progress)||!(accuracy>=0&&accuracy<=ACCURACY)||now<since||progress<=from)return;
            // Progress that is too fast is credited only for what could be walked in the time.
            metres+=Math.min(progress-from,(now-since)/1000.0*PACE);from=progress;since=now;
        }
        double metres(){return metres;}
    }
}
