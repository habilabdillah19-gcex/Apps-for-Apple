package com.habilabdillah.miningar;

import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.zip.*;

/** Bounded classic GeoTIFF decoder, no SDK or internet dependencies. First full image only.
 * Supports chunky 8-bit gray/RGB/RGBA/palette and 16/32-bit grayscale (display stretch).
 * Unsupported TIFF/CRS features fail explicitly, never guessed. */
final class GeoTiffReader {
    static final long MAX_FILE=512L*1024*1024;
    static final int MAX_BLOCK=16*1024*1024,MAX_TAG_ITEMS=1_000_000;
    final RandomAccessFile file;final long length; final ByteOrder order;
    final Map<Integer,Tag> tags=new HashMap<>();
    static final class Tag {final int type,count;final byte[] raw;Tag(int t,int n,byte[] r){type=t;count=n;raw=r;}}
    static IOException error(String msg){return new IOException(msg);}
    GeoTiffReader(RandomAccessFile f)throws IOException{
        file=f;length=f.length();if(length<8||length>MAX_FILE)throw error("GeoTIFF kosong atau melebihi 512 MiB");
        byte[] h=read(0,8);
        if(h[0]=='I'&&h[1]=='I')order=ByteOrder.LITTLE_ENDIAN;else if(h[0]=='M'&&h[1]=='M')order=ByteOrder.BIG_ENDIAN;else throw error("Header TIFF tidak valid");
        ByteBuffer b=wrap(h);if((b.getShort(2)&65535)!=42)throw error("Hanya TIFF klasik; BigTIFF belum didukung");
        long off=u32(b.getInt(4));int count=wrap(read(off,2)).getShort()&65535;
        if(count<1||count>1024)throw error("IFD TIFF tidak valid");
        b=wrap(read(off+2,count*12+4));
        for(int i=0;i<count;i++){
            int tag=b.getShort()&65535,type=b.getShort()&65535;long num=u32(b.getInt());byte[] value=new byte[4];b.get(value);
            if(!needed(tag))continue;
            int size=type==1||type==2||type==6||type==7?1:type==3||type==8?2:type==4||type==9||type==11?4:type==5||type==10||type==12?8:0;
            if(size==0||num<1||num>MAX_TAG_ITEMS||num*size>MAX_BLOCK)throw error("Atribut TIFF tidak didukung: "+tag);
            int bytes=(int)(num*size);byte[] raw=bytes<=4?Arrays.copyOf(value,bytes):read(u32(wrap(value).getInt()),bytes);
            if(tags.put(tag,new Tag(type,(int)num,raw))!=null)throw error("Atribut TIFF ganda: "+tag);
        }
    }
    static boolean needed(int t){return t==254||t==256||t==257||t==258||t==259||t==262||t==266||t==273||t==274||t==277||t==278||t==279||t==284||t==317||t==320||t==322||t==323||t==324||t==325||t==338||t==339||t==347||t==33550||t==33922||t==34264||t==34735||t==42112||t==42113;}
    ByteBuffer wrap(byte[] bytes){return ByteBuffer.wrap(bytes).order(order);}
    static long u32(int i){return i&0xffffffffL;}
    byte[] read(long off,int n)throws IOException{
        if(off<0||n<0||off>length-n)throw error("Offset TIFF di luar file");
        byte[] b=new byte[n];file.seek(off);file.readFully(b);return b;
    }
    long[] ints(int tag)throws IOException{
        Tag t=tags.get(tag);if(t==null)return new long[0];
        ByteBuffer b=wrap(t.raw);long[] r=new long[t.count];for(int i=0;i<r.length;i++){
            if(t.type==3)r[i]=b.getShort()&65535;else if(t.type==4)r[i]=u32(b.getInt());else if(t.type==1)r[i]=b.get()&255;else throw error("Tipe atribut TIFF tidak valid: "+tag);
        }return r;
    }
    int one(int tag,int fallback)throws IOException{long[] a=ints(tag);if(a.length==0)return fallback;if(a.length!=1||a[0]>Integer.MAX_VALUE)throw error("Atribut TIFF tidak valid: "+tag);return (int)a[0];}
    double[] doubles(int tag)throws IOException{
        Tag t=tags.get(tag);if(t==null)return new double[0];if(t.type!=12)throw error("GeoTransform harus DOUBLE");
        ByteBuffer b=wrap(t.raw);double[] r=new double[t.count];for(int i=0;i<r.length;i++){r[i]=b.getDouble();if(!Double.isFinite(r[i]))throw error("GeoTransform tidak valid");}return r;
    }
    int geoKey(int key,int fallback)throws IOException{
        long[] k=ints(34735);if(k.length<4||k[0]!=1||k.length!=4+4*k[3])throw error("GeoKeyDirectory tidak valid atau tidak ada");
        int value=fallback;boolean found=false;
        for(int i=4;i<k.length;i+=4)if(k[i]==key){
            if(found||k[i+1]!=0||k[i+2]!=1)throw error("GeoKey CRS tidak eksplisit");found=true;value=(int)k[i+3];
        }return value;
    }
    double[] transform(int rasterType)throws IOException{
        double[] m=doubles(34264),scale=doubles(33550),tie=doubles(33922);double e0,n0,a,b,c,d;
        if(m.length!=0){
            if(scale.length!=0||tie.length!=0||m.length!=16||m[2]!=0||m[6]!=0||m[12]!=0||m[13]!=0||m[14]!=0||m[15]!=1)throw error("ModelTransformation ambigu atau bukan affine 2D");
            a=m[0];b=m[1];e0=m[3];c=m[4];d=m[5];n0=m[7];
        }else{
            if(scale.length!=3||scale[0]<=0||scale[1]<=0||tie.length<6||tie.length%6!=0)throw error("GeoTIFF memerlukan PixelScale + Tiepoint atau ModelTransformation");
            a=scale[0];b=0;c=0;d=-scale[1];e0=tie[3]-a*tie[0];n0=tie[4]-d*tie[1];
            for(int i=6;i<tie.length;i+=6)if(Math.abs(e0+a*tie[i]-tie[i+3])>1e-5||Math.abs(n0+d*tie[i+1]-tie[i+4])>1e-5)throw error("Tiepoint tidak konsisten; reproyeksi di GIS dahulu");
        }
        if(rasterType==2){e0-=(a+b)/2;n0-=(c+d)/2;}else if(rasterType!=1)throw error("RasterType tidak didukung");
        return new double[]{e0,n0,a,b,c,d};
    }
    interface JpegDecoder {int[] decode(byte[] jpeg,int width,int height)throws IOException;}
    static GeoRaster read(File path,String name,int epsg,int maxSide)throws IOException{return read(path,name,epsg,maxSide,null);}
    static SurfaceMesh readDem(File path,String name,int epsg,int side)throws IOException{
        try(RandomAccessFile f=new RandomAccessFile(path,"r")){GeoTiffReader r=new GeoTiffReader(f);GeoRaster grid=r.decode(name,epsg,Math.max(2,Math.min(side,150)),null,true);return SurfaceMesh.fromDem(grid,r.demSamples);}
        catch(IllegalArgumentException e){throw error(e.getMessage()==null?"DEM tidak valid":e.getMessage());}
    }
    private float[] demSamples;
    static GeoRaster read(File path,String name,int epsg,int maxSide,JpegDecoder jpeg)throws IOException{
        try(RandomAccessFile f=new RandomAccessFile(path,"r")){return new GeoTiffReader(f).decode(name,epsg,Math.max(1,Math.min(GeoRaster.MAX_SIDE,maxSide)),jpeg,false);}
        catch(IllegalArgumentException e){throw error(e.getMessage()==null?"Metadata GeoTIFF tidak valid":e.getMessage());}
    }
    GeoRaster decode(String name,int expectedEpsg,int maxSide,JpegDecoder jpegDecoder,boolean dem)throws IOException{
        int epsg=geoKey(3072,-1);
        if(geoKey(1024,1)!=1||!GeoRaster.validEpsg(epsg)||geoKey(3076,9001)!=9001)throw error("CRS harus WGS84 / UTM meter (EPSG:326xx/327xx). Reproject di GIS dahulu");
        if(epsg!=expectedEpsg)throw error("CRS berbeda: GeoTIFF EPSG:"+epsg+" / proyek EPSG:"+expectedEpsg+". Reproject raster; koordinat tidak diubah otomatis");
        double[] t=transform(geoKey(1025,1));
        if((one(254,0)&1)!=0)throw error("IFD pertama hanya overview; ekspor GeoTIFF reguler dahulu");
        int sw=one(256,0),sh=one(257,0),samples=one(277,1),photo=one(262,-1),compression=one(259,1),predictor=one(317,1);
        if(sw<1||sh<1||sw>GeoRaster.MAX_SOURCE_SIDE||sh>GeoRaster.MAX_SOURCE_SIDE)throw error("Dimensi raster di luar batas");
        int planar=one(284,1);if(one(274,1)!=1||one(266,1)!=1||(planar!=1&&planar!=2))throw error("Orientasi atau planar configuration TIFF tidak didukung");
        boolean separate=planar==2&&samples>1;
        long[] bs=ints(258),sf=ints(339),extra=ints(338);int bits=bs.length==0?1:(int)bs[0],format=sf.length==0?1:(int)sf[0];
        if(bs.length!=0&&bs.length!=samples||sf.length!=0&&sf.length!=samples)throw error("BitsPerSample/SampleFormat tidak valid");
        for(long q:bs)if(q!=bits)throw error("Bit depth campuran belum didukung");for(long q:sf)if(q!=format)throw error("SampleFormat campuran belum didukung");
        boolean jpeg=compression==7;boolean rgb=(photo==2||jpeg&&photo==6)&&(samples==3||samples==4)&&bits==8&&format==1;
        boolean palette=photo==3&&samples==1&&bits==8&&format==1;
        boolean gray=(photo==0||photo==1)&&samples==1&&(bits==8&&format==1||bits==16&&(format==1||format==2)||bits==32&&format==3);
        if(dem){
            if(geoKey(4099,9001)!=9001)throw error("Satuan vertikal DEM bukan meter; konversi dahulu");
            Tag metadata=tags.get(42112);
            if(metadata!=null){String xml=new String(metadata.raw,java.nio.charset.StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                if(xml.contains("role=\"scale\"")||xml.contains("role=\"offset\"")||xml.contains("role='scale'")||xml.contains("role='offset'"))throw error("DEM mengandung scale/offset band; ubah ke RL meter dahulu");
            }
        }
        if(dem&&(!gray||bits==8||photo!=1))throw error("DEM memerlukan satu band numerik Int16/UInt16 atau Float32, bukan orthophoto.");
        if(!rgb&&!palette&&!gray)throw error("Raster harus RGB/RGBA 8-bit, palet 8-bit, grayscale 8/16-bit atau Float32 1 band");
        if(samples==4&&(extra.length!=1||(extra[0]!=1&&extra[0]!=2)))throw error("Band keempat bukan alpha eksplisit");if(samples!=4&&extra.length!=0)throw error("ExtraSamples tidak didukung");
        if(compression!=1&&compression!=5&&compression!=7&&compression!=8&&compression!=32946&&compression!=32773)throw error("Kompresi TIFF belum didukung: "+compression+" (ekspor LZW/DEFLATE/uncompressed)");
        if(jpeg&&(jpegDecoder==null||samples!=3||!rgb||predictor!=1||separate))throw error("JPEG GeoTIFF memerlukan RGB/YCbCr 8-bit tiga band dan decoder JPEG");
        Tag table=tags.get(347);if(table!=null&&(table.type!=7||table.raw.length>65536))throw error("JPEG tables tidak valid");
        if(predictor!=1&&!(predictor==2&&(bits==8||bits==16)&&format!=3))throw error("TIFF predictor belum didukung; gunakan PREDICTOR=1 atau 2 untuk integer");
        long[] cmap=palette?ints(320):new long[0];if(palette&&cmap.length!=768)throw error("Palet TIFF tidak valid");
        boolean tiled=tags.containsKey(324);int bw=tiled?one(322,0):sw,bh=tiled?one(323,0):one(278,sh);
        if(bw<=0||bh<=0||bw>GeoRaster.MAX_SOURCE_SIDE||bh>Integer.MAX_VALUE/2)throw error("Ukuran block TIFF tidak valid");
        if(!tiled)bh=Math.min(bh,sh);
        int cols=(sw+bw-1)/bw,rows=(sh+bh-1)/bh;long blocks=(long)cols*rows;
        long[] offsets=ints(tiled?324:273),counts=ints(tiled?325:279);
        long entries=blocks*(separate?samples:1);if(entries>MAX_TAG_ITEMS||offsets.length!=entries||counts.length!=entries)throw error("Offset/byte count raster tidak lengkap");
        int pixelBytes=samples*(bits/8);
        if((long)bw*bh*(jpeg?4:pixelBytes)>MAX_BLOCK)throw error("Block raster terlalu besar; ekspor tiled 256/512 px");
        // Downsample in source-pixel coordinates, retaining exact outer footprint.
        double factor=Math.min(1,maxSide/(double)Math.max(sw,sh));int w=Math.max(1,(int)Math.round(sw*factor)),h=Math.max(1,(int)Math.round(sh*factor));
        int[] pixels=new int[w*h];boolean stretch=gray&&bits!=8;float[] values=stretch?new float[w*h]:null;
        double noData=Double.NaN;boolean nodata=false;Tag nt=tags.get(42113);
        if(nt!=null){if(nt.type!=2)throw error("NoData tidak valid");String s=new String(nt.raw,java.nio.charset.StandardCharsets.US_ASCII).replace("\u0000","").trim();try{noData=s.equalsIgnoreCase("nan")?Double.NaN:Double.parseDouble(s);nodata=true;}catch(NumberFormatException e){throw error("NoData tidak didukung");}}
        int[] sx=new int[w],sy=new int[h];for(int x=0;x<w;x++)sx[x]=Math.min(sw-1,(int)((x+.5)*sw/w));for(int y=0;y<h;y++)sy[y]=Math.min(sh-1,(int)((y+.5)*sh/h));
        int decoded=0;long totalRaw=0;double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
        for(int y=0;y<h;){
            if(Thread.currentThread().isInterrupted())throw error("Impor dibatalkan");
            int by=sy[y]/bh,yend=y+1;while(yend<h&&sy[yend]/bh==by)yend++;
            for(int x=0;x<w;){
                int bx=sx[x]/bw,xend=x+1;while(xend<w&&sx[xend]/bw==bx)xend++;
                int index=by*cols+bx,actualH=tiled?bh:Math.min(bh,sh-by*bh),rawSize=bw*actualH*pixelBytes;
                if(++decoded>100000||(totalRaw+=rawSize)>2L*1024*1024*1024)throw error("Raster terlalu besar untuk preview; ekspor overview/downsample di GIS");
                byte[] coded=separate?null:readBlock(offsets,counts,index);
                if(jpeg){
                    int[] decodedPixels=jpegDecoder.decode(joinJpeg(table==null?null:table.raw,coded),bw,actualH);
                    if(decodedPixels==null||decodedPixels.length!=bw*actualH)throw error("Dimensi JPEG tile tidak sesuai");
                    for(int j=y;j<yend;j++)for(int i=x;i<xend;i++){
                        int color=decodedPixels[(sy[j]-by*bh)*bw+sx[i]-bx*bw];
                        pixels[j*w+i]=color|0xff000000;
                    }
                    x=xend;continue;
                }
                byte[] raw=null;byte[][] bands=null;
                if(separate){
                    bands=new byte[samples][];for(int band=0;band<samples;band++){
                        int indexBand=index+band*(int)blocks;
                        bands[band]=decompress(readBlock(offsets,counts,indexBand),rawSize/samples,compression);
                        if(predictor==2)undoPredictor(bands[band],bw,actualH,1,bits/8,order);
                    }
                }else{
                    raw=decompress(coded,rawSize,compression);
                    if(predictor==2)undoPredictor(raw,bw,actualH,samples,bits/8,order);
                }
                ByteBuffer block=raw==null?null:wrap(raw);
                for(int j=y;j<yend;j++)for(int i=x;i<xend;i++){
                    int at=((sy[j]-by*bh)*bw+sx[i]-bx*bw)*pixelBytes,p=j*w+i;
                    if(rgb){int k=at/pixelBytes;
                        int r=(separate?bands[0][k]:raw[at])&255,g=(separate?bands[1][k]:raw[at+1])&255,b=(separate?bands[2][k]:raw[at+2])&255,a=samples==4?(separate?bands[3][k]:raw[at+3])&255:255;
                        if(samples==4&&extra[0]==1&&a>0){r=Math.min(255,(r*255+a/2)/a);g=Math.min(255,(g*255+a/2)/a);b=Math.min(255,(b*255+a/2)/a);}
                        if(nodata&&r==noData&&g==noData&&b==noData)a=0;
                        pixels[p]=(a<<24)|(r<<16)|(g<<8)|b;
                    }else if(palette){int k=raw[at]&255;pixels[p]=nodata&&k==noData?0:0xff000000|((int)(cmap[k]>>>8)<<16)|((int)(cmap[k+256]>>>8)<<8)|(int)(cmap[k+512]>>>8);}
                    else {double v=bits==8?raw[at]&255:bits==16?(format==2?block.getShort(at):block.getShort(at)&65535):block.getFloat(at);
                        boolean valid=Double.isFinite(v)&&(!nodata||v!=(bits==32?(float)noData:noData));
                        if(stretch){values[p]=valid?(float)v:Float.NaN;if(valid){min=Math.min(min,v);max=Math.max(max,v);}}
                        else if(valid){int g=(int)v;if(photo==0)g=255-g;pixels[p]=0xff000000|g*0x010101;}
                    }
                }
                x=xend;
            }y=yend;
        }
        if(stretch){if(!Double.isFinite(min))throw error("Raster tidak memiliki sample valid");for(int i=0;i<values.length;i++)if(Float.isFinite(values[i])){
            int g=min==max?128:(int)Math.round(255*(values[i]-min)/(max-min));if(photo==0)g=255-g;pixels[i]=0xff000000|g*0x010101;
        }}
        if(dem)demSamples=values;
        return new GeoRaster(name,epsg,sw,sh,w,h,t[0],t[1],t[2],t[3],t[4],t[5],pixels);
    }
    byte[] readBlock(long[] offsets,long[] counts,int index)throws IOException{
        if(offsets[index]==0&&counts[index]==0)throw error("Sparse tile belum didukung; ekspor GeoTIFF reguler");
        if(counts[index]<=0||counts[index]>MAX_BLOCK)throw error("ByteCount TIFF tidak valid");
        return read(offsets[index],(int)counts[index]);
    }
    static byte[] joinJpeg(byte[] table,byte[] tile)throws IOException{
        if(tile.length<4||(tile[0]&255)!=255||(tile[1]&255)!=216||(tile[tile.length-2]&255)!=255||(tile[tile.length-1]&255)!=217)
            throw error("JPEG tile tidak lengkap");
        if(table==null)return tile;
        if(table.length<4||(table[0]&255)!=255||(table[1]&255)!=216||(table[table.length-2]&255)!=255||(table[table.length-1]&255)!=217)
            throw error("JPEG tables tidak lengkap");
        byte[] full=new byte[table.length+tile.length-4];System.arraycopy(table,0,full,0,table.length-2);System.arraycopy(tile,2,full,table.length-2,tile.length-2);return full;
    }
    static byte[] decompress(byte[] input,int expected,int type)throws IOException{
        if(type==1){if(input.length!=expected)throw error("Ukuran block TIFF tidak cocok");return input;}
        if(type==5)return lzw(input,expected);
        byte[] out=new byte[expected];int p=0;
        if(type==32773){
            for(int i=0;i<input.length;){int n=input[i++];if(n>=0){int k=n+1;if(i+k>input.length||p+k>expected)throw error("PackBits rusak");System.arraycopy(input,i,out,p,k);i+=k;p+=k;}
                else if(n!=-128){int k=1-n;if(i>=input.length||p+k>expected)throw error("PackBits rusak");Arrays.fill(out,p,p+k,input[i++]);p+=k;}}
        }else{
            Inflater z=new Inflater();try{z.setInput(input);while(p<expected&&!z.finished()){int n=z.inflate(out,p,expected-p);if(n==0)break;p+=n;}
                if(p==expected&&!z.finished()){byte[] one=new byte[1];if(z.inflate(one)!=0)throw error("Deflate terlalu besar");}
                if(!z.finished())throw error("Deflate terpotong atau rusak");
            }catch(DataFormatException e){throw error("Deflate rusak");}finally{z.end();}
        }
        if(p!=expected)throw error("Panjang raster hasil decode tidak cocok");return out;
    }
    // TIFF 6.0 LZW, MSB first, early-change 1. Prefix chains bounded to 4096 entries.
    static byte[] lzw(byte[] in,int expected)throws IOException{
        byte[] out=new byte[expected],suffix=new byte[4096],stack=new byte[4096];int[] prefix=new int[4096];
        int next=258,width=9,old=-1,first=0,bit=0,p=0;boolean ended=false,cleared=false;
        while(bit+width<=in.length*8L){
            int code=0;for(int j=0;j<width;j++,bit++)code=(code<<1)|((in[bit>>>3]>>(7-(bit&7)))&1);
            if(code==256){next=258;width=9;old=-1;cleared=true;continue;}if(!cleared)throw error("LZW tidak diawali clear code");
            if(code==257){ended=true;break;}
            if(code>next||code==next&&old<0||code>=4096)throw error("Kode LZW tidak valid");
            int current=code,len=0;
            if(code==next){stack[len++]=(byte)first;current=old;}
            while(current>=258){if(current>=next||len>=4095)throw error("Rantai LZW tidak valid");stack[len++]=suffix[current];current=prefix[current];}
            if(current>255||current<0||len>=4096)throw error("Kode LZW rusak");first=current;stack[len++]=(byte)first;
            if(p+len>expected)throw error("LZW terlalu besar");while(len>0)out[p++]=stack[--len];
            if(old>=0&&next<4096){prefix[next]=old;suffix[next]=(byte)first;next++;if(width<12&&next==(1<<width)-1)width++;}
            old=code;
        }
        if(!ended||p!=expected)throw error("LZW terpotong atau panjang tidak cocok");return out;
    }
    static void undoPredictor(byte[] raw,int w,int h,int samples,int bytes,ByteOrder order){
        int stride=w*samples*bytes;ByteBuffer b=ByteBuffer.wrap(raw).order(order);
        for(int y=0;y<h;y++)for(int x=samples*bytes;x<stride;x+=bytes){int at=y*stride+x,prev=at-samples*bytes;
            if(bytes==1)raw[at]=(byte)(raw[at]+raw[prev]);else b.putShort(at,(short)(b.getShort(at)+b.getShort(prev)));
        }
    }
}
