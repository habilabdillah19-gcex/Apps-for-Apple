package com.habilabdillah.geoar;
public final class LocationPolicyChecks {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        check(LocationPolicy.valid("network",250,1000,5000,120_000_000_000L,false,false));
        check(!LocationPolicy.valid("network",250,1000,80,30_000_000_000L,false,false));
        check(LocationPolicy.valid("fused",25,1000,80,30_000_000_000L,false,false));
        check(LocationPolicy.arSource("gps")&&LocationPolicy.arSource("fused")&&!LocationPolicy.arSource("network"));
        check(!LocationPolicy.valid("fused",10,31_000_000_000L,80,30_000_000_000L,false,false));
        check(!LocationPolicy.valid("gps",5,0,80,30_000_000_000L,true,false));
        check(LocationPolicy.valid("gps",5,0,80,30_000_000_000L,true,true));
        check(!LocationPolicy.valid("network",Float.NaN,0,5000,120_000_000_000L,false,false));
        check(!LocationPolicy.valid("unknown",5,0,80,30_000_000_000L,false,false));
        check(!LocationPolicy.prefer(8,1_000_000_000L,250));
        check(LocationPolicy.prefer(8,6_000_000_000L,250));
        check(!LocationPolicy.prefer(50,-1,8));
        System.out.println("Location policy checks passed");
    }
}
