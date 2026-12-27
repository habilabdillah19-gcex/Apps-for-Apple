package com.habilabdillah.miningar;

/** Conservative homogeneous frustum test for a local line batch. No geometry simplification. */
final class ClipBounds {
    final float minX,minY,minZ,maxX,maxY,maxZ;
    ClipBounds(float[] xyz,int size){
        float x=Float.POSITIVE_INFINITY,y=x,z=x,X=Float.NEGATIVE_INFINITY,Y=X,Z=X;
        for(int i=0;i<size;i+=3){x=Math.min(x,xyz[i]);y=Math.min(y,xyz[i+1]);z=Math.min(z,xyz[i+2]);X=Math.max(X,xyz[i]);Y=Math.max(Y,xyz[i+1]);Z=Math.max(Z,xyz[i+2]);}
        minX=x;minY=y;minZ=z;maxX=X;maxY=Y;maxZ=Z;
    }
    boolean visible(float[] m){
        int outside=63;
        for(int i=0;i<8;i++){
            float x=(i&1)==0?minX:maxX,y=(i&2)==0?minY:maxY,z=(i&4)==0?minZ:maxZ;
            float X=m[0]*x+m[4]*y+m[8]*z+m[12],Y=m[1]*x+m[5]*y+m[9]*z+m[13],
                Z=m[2]*x+m[6]*y+m[10]*z+m[14],W=m[3]*x+m[7]*y+m[11]*z+m[15];
            if(!Float.isFinite(X)||!Float.isFinite(Y)||!Float.isFinite(Z)||!Float.isFinite(W))return true;
            int mask=(X < -W?1:0)|(X>W?2:0)|(Y < -W?4:0)|(Y>W?8:0)|(Z < -W?16:0)|(Z>W?32:0);
            outside&=mask;if(outside==0)return true;
        }
        return false;
    }
}
