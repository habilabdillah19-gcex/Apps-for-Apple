package com.habilabdillah.miningar;

import android.media.Image;
import android.opengl.GLES20;
import com.google.ar.core.Frame;
import com.google.ar.core.exceptions.NotYetAvailableException;
import java.nio.ByteBuffer;

/** A current-frame, stride-safe LUMINANCE_ALPHA depth texture, compatible with GLES 2.
 * No stale depth after tracking loss; invalid/unsupported pixels never mask a design. */
final class DepthTexture {
    int id,width,height;
    boolean ready,disabled;
    ByteBuffer pixels;
    final float[] corners=new float[8];

    void init(){
        ready=false;disabled=false;width=height=0;pixels=null;
        int[] ids=new int[1];GLES20.glGenTextures(1,ids,0);id=ids[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,id);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
        // Always allocate a valid unknown texture so the sampler is complete.
        ByteBuffer unknown=ByteBuffer.allocateDirect(2);unknown.put((byte)0).put((byte)0).flip();
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_LUMINANCE_ALPHA,1,1,0,GLES20.GL_LUMINANCE_ALPHA,GLES20.GL_UNSIGNED_BYTE,unknown);
    }
    boolean update(Frame frame,float[] uv){
        ready=false;
        if(disabled||id==0)return false;
        try(Image image=frame.acquireDepthImage16Bits()){
            long stamp=image.getTimestamp(),frameStamp=frame.getTimestamp();
            if(stamp<=0||frameStamp<stamp||frameStamp-stamp>150_000_000L)return false;
            int w=image.getWidth(),h=image.getHeight();
            if(w<1||h<1||w>1024||h>1024||image.getPlanes().length==0)return false;
            Image.Plane plane=image.getPlanes()[0];ByteBuffer src=plane.getBuffer();int base=src.position();
            if(plane.getPixelStride()<2||plane.getRowStride()<2||(long)base+(long)(h-1)*plane.getRowStride()+(long)(w-1)*plane.getPixelStride()+1>=src.limit())return false;
            if(pixels==null||pixels.capacity()<w*h*2)pixels=ByteBuffer.allocateDirect(w*h*2);
            pixels.clear();
            // Pack little endian low/high bytes. A valid pixel must be inside the available buffer.
            for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                int mm=DepthSamples.millimeters(src,base,plane.getRowStride(),plane.getPixelStride(),x,y);
                pixels.put((byte)mm).put((byte)(mm>>8));
            }
            pixels.flip();
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1);GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,id);
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT,1);
            if(w!=width||h!=height)GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_LUMINANCE_ALPHA,w,h,0,GLES20.GL_LUMINANCE_ALPHA,GLES20.GL_UNSIGNED_BYTE,pixels);
            else GLES20.glTexSubImage2D(GLES20.GL_TEXTURE_2D,0,0,0,w,h,GLES20.GL_LUMINANCE_ALPHA,GLES20.GL_UNSIGNED_BYTE,pixels);
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT,4);GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            if(GLES20.glGetError()!=GLES20.GL_NO_ERROR){disabled=true;return false;}
            width=w;height=h;System.arraycopy(uv,0,corners,0,8);ready=true;return true;
        }catch(NotYetAvailableException e){return false;}
        catch(RuntimeException|LinkageError e){disabled=true;return false;}
    }
    boolean hides(float ndcX,float ndcY,float cameraDepthMeters){
        if(!ready)return false;
        float x=(ndcX+1)*.5f,y=(ndcY+1)*.5f;
        return DepthSamples.occluded(DepthSamples.sample(pixels,width,height,
            DepthSamples.transform(corners,x,y,0),DepthSamples.transform(corners,x,y,1)),cameraDepthMeters*1000d);
    }
}
