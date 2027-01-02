package com.habilabdillah.geoar;

/** Independent playback; never creates Android Location objects or writes navigation checkpoints. */
final class PracticeProgress {
    private final double total;
    private double meters;
    PracticeProgress(double total){
        if(!Double.isFinite(total)||total<=0)throw new IllegalArgumentException("Invalid distance");
        this.total=total;
    }
    void seek(double at){if(Double.isFinite(at))meters=Math.max(0,Math.min(total,at));}
    void advance(double delta){if(Double.isFinite(delta)&&delta>=0)seek(meters+delta);}
    double meters(){return meters;}
    double remaining(){return total-meters;}
    boolean done(){return meters>=total;}
    int percent(){return (int)Math.floor(100*(meters/total));}
}
