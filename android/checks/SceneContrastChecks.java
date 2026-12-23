package com.habilabdillah.geoar;
import java.util.Arrays;
public final class SceneContrastChecks {
    private static void check(boolean yes,String msg){if(!yes)throw new AssertionError(msg);}
    public static void main(String[] args){
        float[] mixed=new float[SceneContrast.COUNT];
        for(int y=0;y<SceneContrast.ROWS;y++)for(int x=0;x<SceneContrast.COLS;x++)mixed[y*SceneContrast.COLS+x]=x<SceneContrast.COLS/2?.08f:.92f;
        SceneContrast a=new SceneContrast(mixed,null,1000);
        check(!a.darkInk(.05f,.1f,.30f,.3f,1050),"dark background light type");
        check(a.darkInk(.65f,.1f,.95f,.3f,1050),"bright region dark type at same time");
        check(!a.darkInk(.65f,.1f,.95f,.3f,3000),"expired sample fallback");
        float[] mid=new float[SceneContrast.COUNT];Arrays.fill(mid,.55f);
        SceneContrast b=new SceneContrast(mid,a,1250);
        check(b.darkInk(.65f,.1f,.95f,.3f,1250),"hysteresis retains bright region");
        check(!b.darkInk(.05f,.1f,.30f,.3f,1250),"hysteresis retains dark region");
        Arrays.fill(mid,.05f);
        SceneContrast c=new SceneContrast(mid,b,1500);
        check(!c.darkInk(.65f,.1f,.95f,.3f,1500),"dark transition");
        check(SceneContrast.cameraY(16)==0&&SceneContrast.cameraY(235)==1,"video luma range");
        check(SceneContrast.rgb(0xff000000)==0&&SceneContrast.rgb(0xffffffff)>.99,"RGB");
        check(SceneContrast.viewPoints().length==SceneContrast.COUNT*2,"screen grid");
        System.out.println("Scene contrast regional sampling and hysteresis passed");
    }
}
