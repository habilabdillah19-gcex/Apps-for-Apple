package com.habilabdillah.geoar;
public final class PracticeChecks {
    public static void main(String[] args){
        PracticeProgress p=new PracticeProgress(101);
        p.advance(20);assertTrue(p.meters()==20&&p.remaining()==81&&p.percent()==19);
        p.advance(-10);p.advance(Double.NaN);assertTrue(p.meters()==20);
        p.advance(1000);assertTrue(p.done()&&p.remaining()==0&&p.percent()==100);
        p.seek(-5);assertTrue(!p.done()&&p.meters()==0);
        p.seek(Double.POSITIVE_INFINITY);assertTrue(p.meters()==0);
        System.out.println("Practice checks passed");
    }
    static void assertTrue(boolean condition){if(!condition)throw new AssertionError("Practice progress");}
}
