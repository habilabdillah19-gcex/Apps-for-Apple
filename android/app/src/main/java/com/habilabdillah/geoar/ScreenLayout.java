package com.habilabdillah.geoar;

/** Window-size and rotation geometry. Pure, so every Android screen shape can be checked without a device. */
final class ScreenLayout {
    static final int PANEL_DP=344,MAX_SHEET_DP=560,GAP_DP=12;
    private ScreenLayout(){}
    /** Side panel when the window is wide and short: tablets and phones held in landscape, or a wide split screen. */
    static boolean sidePanel(float widthDp,float heightDp){return widthDp>heightDp&&widthDp>=560;}
    /** Width of the floating cards. Never wider than the window. */
    static float cardWidth(float widthDp,float heightDp){
        float available=Math.max(0,widthDp-2*GAP_DP);
        return Math.min(available,sidePanel(widthDp,heightDp)?PANEL_DP:MAX_SHEET_DP);
    }
    /** Scroll area left inside a card once its fixed parts are placed. */
    static int bodyMax(boolean side,int usableHeight,int above,int fixed,int minimum,int cap){
        int room=usableHeight-above-fixed;
        if(!side)room=Math.min(room,Math.min(cap,Math.round(usableHeight*.40f)));
        return Math.max(minimum,room);
    }
    /**
     * Map centre that puts a point in the middle of the uncovered part of the map.
     * right/down is how far, in dp, the uncovered centre lies from the window centre.
     */
    static double[] centreFor(double lat,double lon,double zoom,double bearing,double rightDp,double downDp){
        double metres=78271.516964*Math.cos(Math.toRadians(lat))/Math.pow(2,zoom),b=Math.toRadians(bearing);
        double right=-rightDp*metres,up=downDp*metres;
        double east=right*Math.cos(b)+up*Math.sin(b),north=up*Math.cos(b)-right*Math.sin(b);
        double shiftedLat=Math.max(-85,Math.min(85,lat+north/ArMath.METRES_PER_DEGREE));
        return new double[]{shiftedLat,ArMath.wrap(lon+east/(ArMath.METRES_PER_DEGREE*Math.max(.05,Math.cos(Math.toRadians(lat)))))};
    }
    /**
     * Converts a sensor rotation matrix from the device's natural axes to the axes of the screen as drawn.
     * quarterTurns is Display.getRotation(): ROTATION_90 means the device was turned counter-clockwise.
     */
    static void toScreen(float[] device,int quarterTurns,float[] out){
        int turn=((quarterTurns%4)+4)%4;
        for(int row=0;row<9;row+=3){
            float x=device[row],y=device[row+1];
            out[row]=turn==0?x:turn==1?-y:turn==2?-x:y;
            out[row+1]=turn==0?y:turn==1?x:turn==2?-y:-x;
            out[row+2]=device[row+2];
        }
    }
    /** How a camera buffer is centre-cropped into the view, and the field of view that stays visible. */
    static final class CameraFit {
        final float scaleX,scaleY,degrees;
        final double cropX,cropY;final boolean longSideHorizontal;
        CameraFit(int viewWidth,int viewHeight,int bufferWidth,int bufferHeight,int sensorOrientation,int quarterTurns){
            int turn=((quarterTurns%4)+4)%4;
            boolean sideways=((sensorOrientation%180)+180)%180==90;
            // Camera2 delivers the preview upright for the device's natural orientation.
            double naturalWidth=sideways?bufferHeight:bufferWidth,naturalHeight=sideways?bufferWidth:bufferHeight;
            boolean turned=turn%2==1;
            double shownWidth=turned?naturalHeight:naturalWidth,shownHeight=turned?naturalWidth:naturalHeight;
            double scale=Math.max(viewWidth/shownWidth,viewHeight/shownHeight);
            scaleX=(float)(naturalWidth*scale/viewWidth);scaleY=(float)(naturalHeight*scale/viewHeight);
            degrees=turn==3?90:-90f*turn;
            cropX=shownWidth*scale/viewWidth;cropY=shownHeight*scale/viewHeight;
            longSideHorizontal=shownWidth>=shownHeight;
        }
        double horizontalFov(double sensorLong,double sensorShort,double focal){return fov(longSideHorizontal?sensorLong:sensorShort,focal,cropX);}
        double verticalFov(double sensorLong,double sensorShort,double focal){return fov(longSideHorizontal?sensorShort:sensorLong,focal,cropY);}
        private static double fov(double size,double focal,double crop){return Math.toDegrees(2*Math.atan(size/(2*focal*crop)));}
    }
}
