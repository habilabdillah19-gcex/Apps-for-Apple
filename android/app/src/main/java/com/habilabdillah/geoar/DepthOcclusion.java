package com.habilabdillah.geoar;

import android.media.Image;
import android.opengl.GLES20;
import com.google.ar.core.Frame;
import com.google.ar.core.Coordinates2d;
import java.nio.*;

/** 16-bit ARCore axial depth (millimeters) packed in two normalized GLES2 texture channels.
 * Real-world depth occludes virtual fragments only when a recent depth image is available. */
final class DepthOcclusion {
    static final String UNIFORMS="uniform sampler2D uDepth;uniform float uDepthReady;uniform vec2 uViewport;uniform vec2 uD0;uniform vec2 uDx;uniform vec2 uDy;varying float vDepth;";
    static final String TEST="if(uDepthReady>.5){vec2 p=gl_FragCoord.xy/uViewport;vec2 uv=uD0+uDx*p.x+uDy*p.y;if(all(greaterThanEqual(uv,vec2(0.)))&&all(lessThanEqual(uv,vec2(1.)))){vec4 d=texture2D(uDepth,uv);float real=(d.r*255.+d.a*65280.)*.001;if(real>.15&&real+.20<vDepth)discard;}}";
    private final boolean supported;
    private int texture,textureWidth,textureHeight;
    private boolean ready;
    private ByteBuffer packed;
    private final FloatBuffer ndc=make(-1,-1,1,-1,-1,1),uv=make(0,0,0,0,0,0);
    DepthOcclusion(boolean enabled){supported=enabled;}
    private static FloatBuffer make(float... values){
        FloatBuffer b=ByteBuffer.allocateDirect(values.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();b.put(values).position(0);return b;
    }
    void create(){
        int[] ids=new int[1];GLES20.glGenTextures(1,ids,0);texture=ids[0];textureWidth=textureHeight=0;
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,texture);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
    }
    boolean update(Frame frame){
        ready=false;
        if(!supported||texture==0||frame.getTimestamp()==0)return false;
        try(Image image=frame.acquireDepthImage16Bits()){
            if(Math.abs(frame.getTimestamp()-image.getTimestamp())>200_000_000L)return false;
            int w=image.getWidth(),h=image.getHeight();Image.Plane p=image.getPlanes()[0];
            ByteBuffer depth=p.getBuffer().order(ByteOrder.LITTLE_ENDIAN);int row=p.getRowStride(),pixel=p.getPixelStride();
            if(w<1||h<1||w*h>1024*1024||pixel<2||row<(w-1)*pixel+2)return false;
            int size=w*h*2;if(packed==null||packed.capacity()<size)packed=ByteBuffer.allocateDirect(size);
            packed.clear();
            for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                int i=y*row+x*pixel;if(i+1>=depth.limit())return false;
                packed.put(depth.get(i)).put(depth.get(i+1));
            }
            packed.flip();
            ndc.position(0);uv.position(0);frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,ndc,Coordinates2d.TEXTURE_NORMALIZED,uv);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1);GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,texture);
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT,1);
            if(textureWidth!=w||textureHeight!=h){
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_LUMINANCE_ALPHA,w,h,0,GLES20.GL_LUMINANCE_ALPHA,GLES20.GL_UNSIGNED_BYTE,packed);
                textureWidth=w;textureHeight=h;
            }else GLES20.glTexSubImage2D(GLES20.GL_TEXTURE_2D,0,0,0,w,h,GLES20.GL_LUMINANCE_ALPHA,GLES20.GL_UNSIGNED_BYTE,packed);
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT,4);GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            ready=true;
        }catch(Exception ignored){ready=false;}
        return ready;
    }
    /** True when a real surface stands clearly in front of a point, given in normalized device coordinates. */
    boolean hides(float x,float y,float metres){
        if(!ready||packed==null)return false;
        float a=(x+1)/2,b=(y+1)/2,u=uv.get(0)+(uv.get(2)-uv.get(0))*a+(uv.get(4)-uv.get(0))*b,v=uv.get(1)+(uv.get(3)-uv.get(1))*a+(uv.get(5)-uv.get(1))*b;
        if(u<0||v<0||u>=1||v>=1)return false;
        int i=((int)(v*textureHeight)*textureWidth+(int)(u*textureWidth))*2;if(i+1>=packed.limit())return false;
        float real=((packed.get(i)&255)|(packed.get(i+1)&255)<<8)*.001f;
        return real>.15f&&real+.35f<metres;
    }
    void bind(int program,int w,int h){
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program,"uDepthReady"),ready?1:0);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(program,"uViewport"),w,h);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program,"uDepth"),1);
        if(!ready)return;
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,texture);
        GLES20.glUniform2f(GLES20.glGetUniformLocation(program,"uD0"),uv.get(0),uv.get(1));
        GLES20.glUniform2f(GLES20.glGetUniformLocation(program,"uDx"),uv.get(2)-uv.get(0),uv.get(3)-uv.get(1));
        GLES20.glUniform2f(GLES20.glGetUniformLocation(program,"uDy"),uv.get(4)-uv.get(0),uv.get(5)-uv.get(1));
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
    }
}
