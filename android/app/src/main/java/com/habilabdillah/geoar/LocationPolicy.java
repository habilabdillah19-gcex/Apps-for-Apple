package com.habilabdillah.geoar;

/** Separate map visibility from navigation and AR readiness. Ages are monotonic nanoseconds. */
final class LocationPolicy {
    static boolean known(String source){return "gps".equals(source)||"fused".equals(source)||"network".equals(source);}
    static boolean arSource(String source){return "gps".equals(source)||"fused".equals(source);}
    static boolean valid(String source,float accuracy,long age,float limit,long maxAge,boolean mock,boolean emulator){
        return known(source)&&(!mock||emulator)&&Float.isFinite(accuracy)&&accuracy>0&&accuracy<=limit&&age>=0&&age<=maxAge;
    }
    static boolean prefer(float previous,long delta,float next){
        return delta>=0&&(delta>=5_000_000_000L||next<=previous*2);
    }
    static double zoom(float accuracy){return accuracy<=80?16:accuracy<=300?15:accuracy<=1200?13:11;}
}
