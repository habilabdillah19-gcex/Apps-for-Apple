package com.habilabdillah.miningar;

import android.media.Image;
import org.opencv.android.OpenCVLoader;
import org.opencv.core.*;
import org.opencv.imgproc.Imgproc;
import java.nio.ByteBuffer;
import java.util.Locale;

/** Low-rate, bounded camera luminance/texture diagnostic. Does not replace ARCore pose or GNSS.
 * OpenCV loads only on demand; native allocation is explicitly released within each inspection. */
final class VisionQuality {
    static final int MAX_SIDE=320;
    private static Boolean loaded;
    static synchronized boolean available(){
        if(loaded==null)try{loaded=OpenCVLoader.initLocal();}catch(RuntimeException|LinkageError ex){loaded=false;}
        return loaded;
    }
    static final class Result {
        final double light,contrast,sharpness;final int features;
        Result(double l,double c,double s,int f){light=l;contrast=c;sharpness=s;features=f;}
        String text(){
            String note=light<30?"redup":light>230?"terlalu terang":features<15?"tekstur terbatas":sharpness<16?"kurang tajam":"tekstur terdeteksi";
            return String.format(Locale.US,"Kamera: %s · %d titik fitur · luma %.0f",note,features,light);
        }
    }
    static Result analyse(byte[] luminance,int w,int h){
        if(!available()||w<8||h<8||w>MAX_SIDE||h>MAX_SIDE||luminance.length!=w*h)return null;
        Mat gray=new Mat(h,w,CvType.CV_8UC1),lap=new Mat(),mask=new Mat();
        MatOfDouble mean=new MatOfDouble(),sigma=new MatOfDouble();
        MatOfPoint corners=new MatOfPoint();
        try{
            gray.put(0,0,luminance);Core.meanStdDev(gray,mean,sigma);
            double light=mean.toArray()[0],contrast=sigma.toArray()[0];
            Imgproc.Laplacian(gray,lap,CvType.CV_64F);Core.meanStdDev(lap,mean,sigma);
            double s=sigma.toArray()[0];
            Imgproc.goodFeaturesToTrack(gray,corners,200,.01,5,mask,3,false,.04);
            return new Result(light,contrast,s*s,corners.rows());
        }finally{gray.release();lap.release();mask.release();mean.release();sigma.release();corners.release();}
    }
    static final class Sample {
        final byte[] gray;final int w,h;
        Sample(byte[] bytes,int x,int y){gray=bytes;w=x;h=y;}
    }
    static Sample sample(Image image){
        if(image==null||image.getPlanes().length<1)return null;
        int srcW=image.getWidth(),srcH=image.getHeight();
        int step=Math.max(1,(Math.max(srcW,srcH)+MAX_SIDE-1)/MAX_SIDE);
        int w=srcW/step,h=srcH/step;
        if(w<8||h<8)return null;
        Image.Plane plane=image.getPlanes()[0];ByteBuffer buffer=plane.getBuffer();int base=buffer.position();
        int row=plane.getRowStride(),px=plane.getPixelStride();
        if(row<1||px<1||(long)base+(long)(h-1)*step*row+(long)(w-1)*step*px>=buffer.limit())return null;
        byte[] gray=new byte[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)gray[y*w+x]=buffer.get(base+y*step*row+x*step*px);
        return new Sample(gray,w,h);
    }
    /** A real JNI invocation for emulator/device diagnostics; no camera permission required. */
    static String selfTest(){
        if(!available())return "OpenCV: tidak tersedia · ARCore tetap dapat berjalan";
        try{
            byte[] flat=new byte[64*64],checker=new byte[64*64];
            for(int y=0;y<64;y++)for(int x=0;x<64;x++){flat[y*64+x]=100;checker[y*64+x]=(byte)(((x/8+y/8)%2==0)?20:235);}
            Result a=analyse(flat,64,64),b=analyse(checker,64,64);
            boolean pass=a!=null&&b!=null&&a.features==0&&b.features>10&&a.sharpness<1&&b.sharpness>100;
            return pass?"OpenCV: uji native PASS":"OpenCV: uji native gagal";
        }catch(RuntimeException|LinkageError ex){return "OpenCV: uji native gagal";}
    }
}
