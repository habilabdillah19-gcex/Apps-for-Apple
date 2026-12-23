package com.habilabdillah.geoar;

/** Tiny immutable, display-oriented brightness grid. No frame pixels are retained. */
final class SceneContrast {
    static final int COLS=16,ROWS=24,COUNT=COLS*ROWS;
    final float[] luma;
    final boolean[] dark;
    final long time;
    SceneContrast(float[] samples,SceneContrast previous,long time){
        if(samples.length!=COUNT)throw new IllegalArgumentException("grid size");
        this.time=time;luma=new float[COUNT];dark=new boolean[COUNT];
        for(int i=0;i<COUNT;i++){
            float fresh=Float.isFinite(samples[i])?Math.max(0,Math.min(1,samples[i])):.35f;
            boolean prior=previous!=null&&time-previous.time<1500;
            luma[i]=prior?previous.luma[i]*.42f+fresh*.58f:fresh;
            dark[i]=prior&&previous.dark[i]?luma[i]>.50f:luma[i]>.62f;
        }
    }
    static float rgb(int color){
        return (.2126f*((color>>>16)&255)+.7152f*((color>>>8)&255)+.0722f*(color&255))/255f;
    }
    static float cameraY(int y){return Math.max(0,Math.min(1,(y-16)/219f));}
    static float[] viewPoints(){
        float[] points=new float[COUNT*2];
        for(int y=0;y<ROWS;y++)for(int x=0;x<COLS;x++){int i=2*(y*COLS+x);points[i]=(x+.5f)/COLS;points[i+1]=(y+.5f)/ROWS;}
        return points;
    }
    private static int cell(float p,int n){return Math.max(0,Math.min(n-1,(int)(p*n)));}
    /** Vote across the actual text region; use cell hysteresis to suppress flicker. */
    boolean darkInk(float left,float top,float right,float bottom,long now){
        if(now-time>1500||now<time)return false;
        int x0=cell(left,COLS),x1=cell(right,COLS),y0=cell(top,ROWS),y1=cell(bottom,ROWS);
        int bright=0,count=0;
        for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++){if(dark[y*COLS+x])bright++;count++;}
        return count>0&&bright*2>=count;
    }
    static int ink(boolean dark,int kind){
        if(kind==2)return dark?0xff834400:0xffffd28c;
        if(kind==1)return dark?0xff07584f:0xff80f5df;
        return dark?0xff102b28:0xfff7fffd;
    }
    static int halo(boolean dark){return dark?0x9ad4ffef:0x99508073;}
}
