package com.habilabdillah.miningar;

/** User-entered grid coordinates and camera angles, not a measured device pose. */
final class ManualPose {
    final double e,n,rl,azimuth,pitch,cs,sn,cp,sp;
    ManualPose(double e,double n,double rl,double azimuth,double pitch){
        if(!Double.isFinite(e)||!Double.isFinite(n)||!Double.isFinite(rl)||!Double.isFinite(azimuth)||!Double.isFinite(pitch)||
                e<100000||e>900000||n<0||n>10000000||Math.abs(rl)>10000||azimuth<0||azimuth>=360||pitch<-85||pitch>85)
            throw new IllegalArgumentException("E/N/RL, azimut 0–359,9° dan tilt ±85° harus valid");
        this.e=e;this.n=n;this.rl=rl;this.azimuth=azimuth;this.pitch=pitch;
        cs=Math.cos(Math.toRadians(azimuth));sn=Math.sin(Math.toRadians(azimuth));cp=Math.cos(Math.toRadians(pitch));sp=Math.sin(Math.toRadians(pitch));
    }
    boolean near(Design d){return e>=d.minE-120&&e<=d.maxE+120&&n>=d.minN-120&&n<=d.maxN+120;}
    void camera(double e,double n,double z,double[] out){
        double de=e-this.e,dn=n-this.n,up=z-rl,f=de*sn+dn*cs;
        out[0]=de*cs-dn*sn;out[1]=up*cp-f*sp;out[2]=f*cp+up*sp;
    }
}
