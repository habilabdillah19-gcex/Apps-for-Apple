package com.habilabdillah.miningar;
import java.nio.ByteBuffer;
public final class DepthChecks {
    static void check(boolean b){if(!b)throw new AssertionError("Depth sample mismatch");}
    public static void main(String[] args){
        ByteBuffer padded=ByteBuffer.allocate(18);
        padded.put(2,(byte)0x34);padded.put(3,(byte)0x12);
        padded.put(14,(byte)0x20);padded.put(15,(byte)0x03);
        check(DepthSamples.millimeters(padded,2,8,4,0,0)==4660);
        check(DepthSamples.millimeters(padded,2,8,4,1,1)==800);
        check(DepthSamples.millimeters(padded,2,8,4,2,2)==0);
        check(!DepthSamples.occluded(0,7000));check(!DepthSamples.occluded(9000,15000));
        check(!DepthSamples.occluded(1000,1100));check(DepthSamples.occluded(1000,1200));check(!DepthSamples.occluded(1000,Double.NaN));
        ByteBuffer packed=ByteBuffer.allocate(8);packed.put(6,(byte)0x34);packed.put(7,(byte)0x12);
        check(DepthSamples.sample(packed,2,2,.8f,.8f)==4660);check(DepthSamples.sample(packed,2,2,-.1f,.5f)==0);
        float[] rotate={1,0,1,1,0,0,0,1};
        check(Math.abs(DepthSamples.transform(rotate,.25f,.75f,0)-.25f)<1e-6);
        check(Math.abs(DepthSamples.transform(rotate,.25f,.75f,1)-.25f)<1e-6);
        float[] identity={1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1};
        check(new ClipBounds(new float[]{-3,0,0,3,0,0},6).visible(identity));
        check(!new ClipBounds(new float[]{2,0,0,4,1,0},6).visible(identity));
        check(!new ClipBounds(new float[]{0,0,2,0,0,4},6).visible(identity));
        check(new ClipBounds(new float[]{-.5f,0,0,.5f,0,0},6).visible(identity));
        System.out.println("PASS conservative frustum visibility");
        System.out.println("PASS depth packing (padding/stride), rotated UV, invalid/far depth and tolerance gates");
    }
}
