package com.habilabdillah.miningar;
public final class ControlChecks {
    static void ok(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        Design.Vertex a=new Design.Vertex(500000,9000000,100),b=new Design.Vertex(500003,9000004,101);
        ControlAlignment control=new ControlAlignment(a,b,new Design.Vertex(500004,8999997,99));
        for(int angle=0;angle<360;angle++){
            double x=Math.cos(Math.toRadians(angle)),z=Math.sin(Math.toRadians(angle));
            ControlAlignment.Fit f=control.fit(3*x+4*z,1,3*z-4*x);
            ok(control.residual(f,4*x-3*z,-1,4*z+3*x)<1e-8);
            ok(control.residual(f,4*x-3*z,-.74,4*z+3*x)>ControlAlignment.MAX_C);
            ok(control.residual(f,-4*x+3*z,-1,-4*z-3*x)>ControlAlignment.MAX_C);
        }
        try{new ControlAlignment(a,b,new Design.Vertex(500001.5,9000002,100));throw new AssertionError();}
        catch(IllegalArgumentException expected){}
        ControlAlignment.Stability s=new ControlAlignment.Stability();
        ControlAlignment.Fit f=control.fit(3,1,-4);
        long t=1000000000L;
        for(int i=0;i<50;i++)ok(!s.accept(t,0,0,0,f));
        for(int i=1;i<=7;i++)ok(s.accept(t+i*40000000L,0,0,0,f)==(i==7));
        ok(!s.accept(t+320000000L,.06,0,0,f));
        for(int i=9;i<=16;i++)s.accept(t+i*40000000L,.06,0,0,f);
        ok(!s.accept(t+680000000L,.06,0,0,control.fit(4,1,3)));
        s.reset();ok(!s.accept(t+720000000L,.06,0,0,f));
        System.out.println("PASS: 360 orientations, mirrored C, height, collinearity and tracking gate");
    }
}
