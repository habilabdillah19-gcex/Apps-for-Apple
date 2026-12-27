package com.habilabdillah.miningar;

import java.nio.ByteBuffer;

/** Pure depth math. ARCore DEPTH16 is little-endian millimetres, 0 = unknown.
 * Local-estimate visual mask only: not a safety clearance or surveyed surface. */
final class DepthSamples {
    static final int NEAR_MM=200, FAR_MM=8000;
    static int millimeters(ByteBuffer input,int base,int rowStride,int pixelStride,int x,int y){
        long i=(long)base+(long)rowStride*y+(long)pixelStride*x;
        if(x<0||y<0||rowStride<2||pixelStride<2||i<base||i+1>=input.limit())return 0;
        return (input.get((int)i)&255)|((input.get((int)i+1)&255)<<8);
    }
    static boolean occluded(int observed,double virtualMm){
        return observed>=NEAR_MM&&observed<=FAR_MM&&Double.isFinite(virtualMm)&&virtualMm>0
            &&virtualMm>observed+Math.max(150,virtualMm*.03);
    }
    static int sample(ByteBuffer packed,int width,int height,float u,float v){
        if(packed==null||width<=0||height<=0||!Float.isFinite(u)||!Float.isFinite(v)||u<0||u>1||v<0||v>1)return 0;
        int x=Math.min(width-1,(int)(u*width)),y=Math.min(height-1,(int)(v*height));
        return millimeters(packed,0,width*2,2,x,y);
    }
    // NDC quad corner texture UVs (bottom-left, bottom-right, top-left, top-right).
    static float transform(float[] corners,float x,float y,int channel){
        return corners[channel]+x*(corners[2+channel]-corners[channel])+y*(corners[4+channel]-corners[channel]);
    }
}
