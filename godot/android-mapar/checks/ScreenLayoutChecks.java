package com.habilabdillah.geoar;
public final class ScreenLayoutChecks {
    private static void check(boolean valid,String name){if(!valid)throw new AssertionError(name);}
    private static boolean near(double a,double b,double tolerance){return Math.abs(a-b)<=tolerance;}
    /** Natural-axes matrix (columns are device x, y, z in east/north/up) for a device whose screen axes are right/up. */
    private static float[] device(double[] right,double[] up,int turn){
        double[] back={right[1]*up[2]-right[2]*up[1],right[2]*up[0]-right[0]*up[2],right[0]*up[1]-right[1]*up[0]};
        double[] x=turn==0?right:turn==1?up:turn==2?minus(right):minus(up);
        double[] y=turn==0?up:turn==1?minus(right):turn==2?minus(up):right;
        float[] r=new float[9];
        for(int i=0;i<3;i++){r[3*i]=(float)x[i];r[3*i+1]=(float)y[i];r[3*i+2]=(float)back[i];}
        return r;
    }
    private static double[] minus(double[] v){return new double[]{-v[0],-v[1],-v[2]};}
    public static void main(String[] args){
        check(!ScreenLayout.sidePanel(360,800)&&!ScreenLayout.sidePanel(412,915),"phones use a bottom card");
        check(!ScreenLayout.sidePanel(712,1067)&&ScreenLayout.sidePanel(1067,712),"tablet portrait and landscape");
        check(ScreenLayout.sidePanel(800,360)&&!ScreenLayout.sidePanel(480,320),"landscape phone and small window");
        check(ScreenLayout.cardWidth(360,800)==336&&ScreenLayout.cardWidth(712,1067)==560&&ScreenLayout.cardWidth(1067,712)==344,"card widths");
        check(ScreenLayout.bodyMax(false,800,60,200,48,345)==320,"bottom card leaves the map visible");
        check(ScreenLayout.bodyMax(true,360,70,150,48,345)==140&&ScreenLayout.bodyMax(true,200,70,150,48,345)==48,"side panel fits a short window");
        check(ScreenLayout.bodyMax(false,ScreenLayout.FULL,800,60,200,48,345)==540&&ScreenLayout.bodyMax(false,ScreenLayout.HALF,800,60,200,48,345)==320,"full and half height");
        check(ScreenLayout.settle(1,-80,0,true,true)==2&&ScreenLayout.settle(1,80,0,true,true)==0&&ScreenLayout.settle(1,20,0,true,true)==1,"drag moves one height");
        check(ScreenLayout.settle(1,-15,-900,true,true)==2&&ScreenLayout.settle(2,300,0,true,true)==0,"flick and long pull");
        check(ScreenLayout.settle(1,90,0,false,true)==1&&ScreenLayout.settle(1,-90,0,true,false)==1&&ScreenLayout.settle(1,2,2000,true,true)==1,"limits, and a tap is not a drag");
        // Every rotation must produce the same projection for the same way of looking at the world.
        double[] east={1,0,0},up={0,0,1};
        for(int turn=0;turn<4;turn++){
            float[] screen=new float[9];ScreenLayout.toScreen(device(east,up,turn),turn,screen);
            check(near(ArMath.heading(screen,0),0,.01),"facing north, turn "+turn);
            ArMath.Projection ahead=ArMath.project(0,20,0,0,screen,60,40);
            check(near(ahead.x,0,.001)&&near(ahead.y,0,.001)&&near(ahead.depth,20,.001),"straight ahead, turn "+turn);
            check(ArMath.project(5,20,0,0,screen,60,40).x>.1,"east appears on the right, turn "+turn);
            check(ArMath.project(0,20,-1.5,0,screen,60,40).y>.05,"ground appears below, turn "+turn);
        }
        float[] raw=device(east,up,1);
        check(ArMath.project(5,20,0,0,raw,60,40).x<.1,"unrotated axes would be wrong in landscape");
        // Portrait phone: same crop as the previous portrait-only formula.
        ScreenLayout.CameraFit phone=new ScreenLayout.CameraFit(1080,2340,1280,720,90,0);
        check(near(phone.scaleX,(720/1280.0)/(1080/2340.0),.001)&&near(phone.scaleY,1,.001)&&phone.degrees==0,"portrait crop");
        check(phone.horizontalFov(6,4.5,4.4)<phone.verticalFov(6,4.5,4.4),"portrait field of view");
        for(int turn:new int[]{1,3}){
            ScreenLayout.CameraFit wide=new ScreenLayout.CameraFit(2340,1080,1280,720,90,turn);
            check(wide.longSideHorizontal&&wide.degrees==(turn==1?-90:90),"landscape rotation");
            check(wide.horizontalFov(6,4.5,4.4)>wide.verticalFov(6,4.5,4.4),"landscape field of view");
            check(near(wide.cropX,1,.001)&&wide.cropY>1,"landscape fills the width");
            // After rotation the drawn image keeps the camera aspect ratio.
            double drawnWidth=wide.scaleY*1080,drawnHeight=wide.scaleX*2340;
            check(near(drawnWidth/drawnHeight,1280/720.0,.001),"no stretching in landscape");
        }
        ScreenLayout.CameraFit tablet=new ScreenLayout.CameraFit(1600,1000,1280,720,0,0);
        check(tablet.longSideHorizontal&&tablet.degrees==0,"natural-landscape tablet");
        double[] centre=ScreenLayout.centreFor(-6.6,106.8,15,0,0,-100);
        check(centre[0]<-6.6&&near(centre[1],106.8,1e-9),"point sits above the bottom card");
        double[] side=ScreenLayout.centreFor(-6.6,106.8,15,0,180,0);
        check(side[1]<106.8&&near(side[0],-6.6,1e-9),"point sits right of the side panel");
        double[] turned=ScreenLayout.centreFor(-6.6,106.8,15,90,0,-100);
        check(turned[1]<106.8&&near(turned[0],-6.6,1e-6),"shift follows map bearing");
        System.out.println("Screen size, rotation and camera fit checks passed");
    }
}
