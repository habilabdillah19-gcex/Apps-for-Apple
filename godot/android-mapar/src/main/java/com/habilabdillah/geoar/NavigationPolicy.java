package com.habilabdillah.geoar;

/** Motion-aware progress window and throttled off-route decisions; no network or Android dependency. */
final class NavigationPolicy {
    static double advanceLimit(boolean walking,double elapsedSeconds,double accuracy){
        double speed=walking?4.0:45.0;
        return Math.max(35,Math.min(walking?160:800,Math.max(0,elapsedSeconds)*speed+Math.max(25,accuracy*2)));
    }
    static double threshold(boolean walking,double accuracy){
        return Math.max(walking?22:45,accuracy*1.8);
    }
    static boolean reroute(boolean enabled,boolean imported,boolean pending,int fixes,long offMillis,long sinceAttempt,double accuracy){
        return enabled&&!imported&&!pending&&fixes>=3&&offMillis>=6000&&sinceAttempt>=30000&&accuracy>=0&&accuracy<=25;
    }
    static boolean record(double accuracy,long ageMs,double movement,int count){
        return accuracy>=0&&accuracy<=25&&ageMs>=0&&ageMs<=15000&&movement>=4&&count<20000;
    }
}
