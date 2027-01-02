package com.habilabdillah.geoar;

import java.util.*;

/**
 * What stands where in the 3D view, without any drawing. World axes: x east, y up, z south, in metres;
 * the origin is on the ground at a chosen map point. Pure, so it can be checked and previewed on a computer.
 */
final class Ar3dPlan {
    /** MINT stands for the traveller's path colour; Scene3D replaces it with MAGENTA or BLUE when one is chosen. */
    static final int MINT=0,AMBER=1,MAGENTA=2,BLUE=3;
    static final int[] CORE_RGB={0x52ffc0,0xffc861,0xff6b9d,0x5ab8ff},RIM_RGB={0xa6ffe0,0xffe3a6,0xffc2d6,0xb5dfff};
    static int tint(String name){return "magenta".equals(name)?MAGENTA:"blue".equals(name)?BLUE:MINT;}
    static final float EYE=1.45f;
    /** Walking arrows start in front of the feet and stay within a distance that is easy to follow. */
    static final double NEAR=2,SPACING=2.1,SPAN=16.8;
    static final double TURN_RANGE=45,NEAR_PLANE=.1,FAR_PLANE=120;
    static final class Item {
        final String mesh;final int tint;final float[] matrix;
        Item(String mesh,int tint,float[] matrix){this.mesh=mesh;this.tint=tint;this.matrix=matrix;}
    }
    final List<Item> items=new ArrayList<>();
    /** Centre line of the lit path as x,z pairs, or null. */
    float[] ribbon;

    /** Column-major translate, yaw about y, roll about z, scale. */
    static float[] matrix(double x,double y,double z,double yaw,double roll,double sx,double sy,double sz){
        double c=Math.cos(yaw),s=Math.sin(yaw),u=Math.cos(roll),v=Math.sin(roll);
        return new float[]{(float)(c*u*sx),(float)(v*sx),(float)(-s*u*sx),0,(float)(-c*v*sy),(float)(u*sy),(float)(s*v*sy),0,
            (float)(s*sz),0,(float)(c*sz),0,(float)x,(float)y,(float)z,1};
    }
    private void add(String mesh,int tint,double x,double y,double z,double yaw,double roll,double scale){
        items.add(new Item(mesh,tint,matrix(x,y,z,yaw,roll,scale,scale,scale)));
    }
    /** Turns the model's forward direction (-z) to an east/north direction. */
    static double yawTo(double east,double north){return Math.atan2(-east,north);}
    static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}

    void arrow(double x,double y,double z,double yaw,double scale,double lift){
        if(scale<.03)return;
        add("path_light",MINT,x,y,z,yaw,0,scale);add("path_shadow",MINT,x+.03,y,z+.02,yaw,0,scale);
        for(String part:new String[]{"path_glass","path_core","path_rim"})add(part,MINT,x,y+lift*scale,z,yaw,0,scale);
    }
    /** Observed ground height at a distance along the route, or NaN where no arrow may stand. */
    interface Ground {double height(double at);}
    /** Arrows that flow along the route in front of a traveller at the given progress. */
    void flow(List<RouteGeometry.Point> path,double[] lengths,RouteGeometry.Point origin,double progress,double near,double far,double spacing,double seconds,boolean motion,Ground ground){
        double total=lengths[lengths.length-1],phase=motion?(seconds*.5%1)*spacing:0;
        for(double at=Math.ceil((progress+near-phase)/spacing)*spacing+phase;at<Math.min(total-.8,progress+far);at+=spacing){
            double ahead=at-progress,size=clamp((ahead-near)/.95,0,1)*clamp((progress+far-at)/1.3,0,1)*clamp((total-.8-at)/1.2,0,1);
            double floor=ground==null?0:ground.height(at);if(!Double.isFinite(floor))continue;
            RouteGeometry.Point p=ArMath.at(path,lengths,at);double[] t=ArMath.tangent(path,lengths,at);
            double lift=motion?.10+.02*Math.sin(2*Math.PI*(seconds*.5-ahead/7)):.10;
            arrow(ArMath.east(origin,p),floor,-ArMath.north(origin,p),yawTo(t[0],t[1]),size,lift);
        }
    }
    /** Lit path for a traveller who stands still. */
    void path(List<RouteGeometry.Point> path,double[] lengths,RouteGeometry.Point origin,double from,double to){
        double end=Math.min(lengths[lengths.length-1],to);if(end-from<3)return;
        int n=RIBBON;ribbon=new float[2*n];
        for(int i=0;i<n;i++){
            double at=from+(end-from)*i/(n-1),x=0,z=0;
            for(int k=-2;k<=2;k++){RouteGeometry.Point p=ArMath.at(path,lengths,clamp(at+k*.6,from,end));x+=ArMath.east(origin,p)/5;z-=ArMath.north(origin,p)/5;}
            ribbon[2*i]=(float)x;ribbon[2*i+1]=(float)z;
        }
    }
    /** Round turn sign that faces the viewer. Exactly -90, 0 and 90 are kinds of turn; any other
     * angle turns the straight arrow, for an approximate direction relative to the camera (90 is right). */
    void sign(double x,double y,double z,double eyeX,double eyeZ,double angle,double scale,int tint,double seconds,boolean motion){
        double yaw=Math.atan2(eyeX-x,eyeZ-z),beat=motion?.5+.5*Math.sin(2*Math.PI*seconds*.6):0;
        add("turn_disc",tint,x,y,z,yaw,0,scale);add("turn_ring",tint,x,y,z,yaw,0,scale);
        add("turn_rim",tint,x,y,z,yaw,0,scale*(1+.07*beat));
        boolean pointer=angle!=0&&Math.abs(angle)!=90;
        add(pointer||angle==0?"turn_up":angle<0?"turn_left":"turn_right",tint,x,y,z,yaw,pointer?-Math.toRadians(angle):0,scale*(1+.03*beat));
    }
    static final long SLOW_NANOS=250_000_000L;
    /** Pause after a picture that took this long to finish. Zero on every device that keeps up. */
    static long rest(long took){return took<SLOW_NANOS?0:Math.min(2*took,1_000_000_000L);}
    /** Standing digits, centred on x. Anything that has no 3D glyph makes the whole text disappear rather than misread. */
    boolean words(String text,Map<String,Float> advance,double x,double y,double z,double eyeX,double eyeZ,double scale,int tint){
        String value=text.replace('.',',');double width=0;
        for(char c:value.toCharArray()){Float w=advance.get(String.valueOf(c));if(w==null)return false;width+=w;}
        double yaw=Math.atan2(eyeX-x,eyeZ-z),cx=Math.cos(yaw),cz=-Math.sin(yaw),pen=-width/2;
        for(char c:value.toCharArray()){
            double w=advance.get(String.valueOf(c)),centre=(pen+w/2)*scale;pen+=w;
            if(c==' ')continue;
            // Without the dark "_glass" part behind it, because letters and numbers have no outline.
            add("g"+c+"_face",tint,x+cx*centre,y,z+cz*centre,yaw,0,scale);
        }
        return true;
    }
    /** The next turn on the route: sign and distance above the corner, larger when far so it stays readable. */
    boolean turn(RouteGeometry.Point corner,RouteGeometry.Point origin,double eyeX,double eyeZ,double ahead,double angle,String text,Map<String,Float> advance,double fit,double seconds,boolean motion){
        if(!Double.isFinite(angle)||angle==0||ahead<=0||ahead>TURN_RANGE)return false;
        double x=ArMath.east(origin,corner),z=-ArMath.north(origin,corner),dx=x-eyeX,dz=z-eyeZ,d=Math.hypot(dx,dz);
        if(d<.5)return false;
        // Never closer than 4.5 m, so the sign does not fill the screen at the corner itself.
        double shown=Math.max(4.5,d);x=eyeX+dx/d*shown;z=eyeZ+dz/d*shown;
        double scale=fit*(.65+.0425*shown),y=EYE+fit*(.15+.12*shown);
        sign(x,y,z,eyeX,eyeZ,angle,scale,MINT,seconds,motion);
        words(text,advance,x,y-1.42*scale,z,eyeX,eyeZ,.9*scale,MINT);
        return true;
    }
    /** Destination pin on its map point. Returns the height of the pin's top. */
    double pin(double x,double z,double eyeX,double eyeZ,boolean arrived,double seconds,boolean motion){
        double d=Math.hypot(x-eyeX,z-eyeZ),s=arrived?1.35:Math.max(1.1,.85+.07*d),yaw=Math.atan2(eyeX-x,eyeZ-z);
        double y=s*(motion?.42+.05*Math.sin(Math.PI*seconds):.42);
        add("pin_light",MINT,x,0,z,0,0,s);add("pin_shadow",MINT,x,0,z,0,0,s);
        add("pin_ring",MINT,x,0,z,0,0,s);add("pin_ring2",MINT,x,0,z,0,0,s);
        if(arrived){add("arrive_light",MINT,x,0,z,0,0,s);add("arrive_ring",MINT,x,0,z,0,0,s);}
        double tall=arrived?14:30;
        items.add(new Item("pin_beam",MINT,matrix(x-.1*Math.sin(yaw),0,z-.1*Math.cos(yaw),yaw,0,s,tall,s)));
        items.add(new Item("pin_beam2",MINT,matrix(x-.05*Math.sin(yaw),0,z-.05*Math.cos(yaw),yaw,0,s,tall,s)));
        add("pin_body",MINT,x,y,z,0,0,s);
        add("pin_eye",MINT,x+.20*s*Math.sin(yaw),y+.68*s,z+.20*s*Math.cos(yaw),0,0,.15*s);
        return y+.98*s;
    }
    /** Ring at the feet: closed and mint for a good position, dashed, wide and amber for an uncertain one. */
    void feet(double x,double z,double heading,boolean good){
        double yaw=Double.isFinite(heading)?-Math.toRadians(heading):0;String name=good?"me":"me_weak";
        add(name+"_light",good?MINT:AMBER,x,0,z,yaw,0,1);add(name+"_ring",good?MINT:AMBER,x,0,z,yaw,0,1);
    }
    /** Small lights that rise along the route. Decoration only, and only with animation on. */
    void motes(List<RouteGeometry.Point> path,double[] lengths,RouteGeometry.Point origin,double progress,double seconds){
        Random random=new Random(3);double total=lengths[lengths.length-1];
        for(int i=0;i<22;i++){
            double at=(random.nextInt(200))*.1,side=(random.nextDouble()-.5)*1.5,rise=(random.nextDouble()+seconds*.35)%1,size=.007+.012*random.nextDouble();
            at=Math.floor(progress/20)*20+at;if(at<progress+3)at+=20;if(at>=total)continue;
            RouteGeometry.Point p=ArMath.at(path,lengths,at);
            add("mote",MINT,ArMath.east(origin,p)+side,.1+1.6*rise,-ArMath.north(origin,p),0,0,size*Math.sin(Math.PI*rise)+1e-4);
        }
    }
    /** Camera placement for the sensor view: rotation is device axes to magnetic east/north/up. */
    static float[] camera(float[] r,double declination,double eyeX,double eyeZ){
        double d=Math.toRadians(declination),c=Math.cos(d),s=Math.sin(d);float[] m=new float[16];
        for(int axis=0;axis<3;axis++){
            double e=r[axis],n=r[3+axis];
            m[4*axis]=(float)(e*c+n*s);m[4*axis+1]=r[6+axis];m[4*axis+2]=(float)(e*s-n*c);
        }
        m[12]=(float)eyeX;m[13]=EYE;m[14]=(float)eyeZ;m[15]=1;return m;
    }
    /** Level camera looking north, for symbols that belong to the screen and not to the street. */
    static float[] levelCamera(){return new float[]{1,0,0,0, 0,1,0,0, 0,0,1,0, 0,EYE,0,1};}
    static double[] projection(double hfov,double vfov,double near,double far){
        double[] p=new double[16];p[0]=1/Math.tan(Math.toRadians(hfov)/2);p[5]=1/Math.tan(Math.toRadians(vfov)/2);
        p[10]=-(far+near)/(far-near);p[11]=-1;p[14]=-2*far*near/(far-near);return p;
    }
    /** Screen position in 0..1 from the top left, or null when behind the camera. */
    static float[] project(float[] camera,double[] projection,double x,double y,double z){
        double dx=x-camera[12],dy=y-camera[13],dz=z-camera[14];
        double vx=camera[0]*dx+camera[1]*dy+camera[2]*dz,vy=camera[4]*dx+camera[5]*dy+camera[6]*dz,vz=camera[8]*dx+camera[9]*dy+camera[10]*dz;
        if(vz>-.1)return null;
        double cx=projection[0]*vx+projection[8]*vz,cy=projection[5]*vy+projection[9]*vz;
        return new float[]{(float)((cx/-vz+1)/2),(float)((1-cy/-vz)/2)};
    }
    // ---- Materials. Colours are linear light. ----
    static final int SOLID=0,LIGHT=1,GLOW=2;
    static final class Look {
        final int kind,priority;final float roughness,metallic;final float[] base,glow;
        Look(int kind,int priority,float roughness,float metallic,float[] base,float[] glow){this.kind=kind;this.priority=priority;this.roughness=roughness;this.metallic=metallic;this.base=base;this.glow=glow;}
    }
    private static final float[][] CORE=linear(CORE_RGB),RIM=linear(RIM_RGB);
    private static final float[] PIN=linear(0xff4f8b),PIN_RIM=linear(0xff9cc0),PLATE=linear(0x141c28),WHITE=linear(0xf4fbf9);
    private static float[][] linear(int[] rgb){float[][] out=new float[rgb.length][];for(int i=0;i<rgb.length;i++)out[i]=linear(rgb[i]);return out;}
    static float[] linear(int rgb){
        float[] c=new float[3];for(int i=0;i<3;i++){double v=(rgb>>(16-8*i)&255)/255.0;c[i]=(float)(v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4));}return c;
    }
    private static float[] times(float[] c,double k){return new float[]{(float)(c[0]*k),(float)(c[1]*k),(float)(c[2]*k)};}
    private static Look light(float[] c){return new Look(LIGHT,4,1,0,c,null);}
    /** Transparent parts are drawn in a fixed order: contact shadow, light on the ground, beam. */
    static Look look(String mesh,int tint){
        if(mesh.endsWith("_shadow"))return new Look(GLOW,5,1,0,null,null);
        if(mesh.endsWith("_light"))return new Look(GLOW,6,1,0,null,null);
        if(mesh.startsWith("pin_beam")||mesh.equals("ribbon"))return new Look(GLOW,7,1,0,null,null);
        if(mesh.endsWith("_glass")||mesh.equals("turn_disc"))return new Look(SOLID,4,.22f,.5f,times(PLATE,.8),new float[3]);
        if(mesh.equals("pin_body"))return new Look(SOLID,4,.3f,0,times(PIN,.8),times(PIN,.74));
        if(mesh.equals("pin_eye"))return light(WHITE);
        if(mesh.startsWith("pin_ring")||mesh.equals("arrive_ring"))return light(PIN_RIM);
        if(mesh.equals("path_core")||mesh.equals("turn_ring"))return new Look(SOLID,4,.35f,0,times(CORE[tint],.62),times(CORE[tint],tint==AMBER?.62:.5));
        return light(RIM[tint]);
    }
    // ---- Lit path ----
    static final int RIBBON=36;
    private static final double[] SIDE={-.82,-.56,-.42,-.415,-.355,-.35,0,.35,.355,.415,.42,.56,.82},ALPHA={0,.16,.36,1,1,.42,.16,.42,1,1,.36,.16,0};
    static int ribbonColumns(){return SIDE.length;}
    /** Vertex positions (x,y,z) and sRGB colours with straight alpha for the lit path. */
    static void ribbon(float[] path,float[] position,byte[] colour){ribbon(path,position,colour,MINT);}
    static void ribbon(float[] path,float[] position,byte[] colour,int tint){
        int k=0,n=path.length/2;
        for(int i=0;i<n;i++){
            int a=Math.max(0,i-1),b=Math.min(n-1,i+1);double dx=path[2*b]-path[2*a],dz=path[2*b+1]-path[2*a+1],l=Math.max(1e-6,Math.hypot(dx,dz)),t=i/(double)(n-1);
            double fade=clamp(t*10,0,1)*clamp((1-t)*5,0,1)*(1-.5*t);
            for(int j=0;j<SIDE.length;j++,k++){
                boolean edge=ALPHA[j]==1;int rgb=edge?RIM_RGB[tint]:CORE_RGB[tint];
                position[3*k]=(float)(path[2*i]-dz/l*SIDE[j]);position[3*k+1]=edge?.012f:.008f;position[3*k+2]=(float)(path[2*i+1]+dx/l*SIDE[j]);
                colour[4*k]=(byte)(rgb>>16);colour[4*k+1]=(byte)(rgb>>8);colour[4*k+2]=(byte)rgb;colour[4*k+3]=(byte)Math.round(255*ALPHA[j]*fade);
            }
        }
    }
    static short[] ribbonIndices(){
        int w=SIDE.length,k=0;short[] index=new short[(RIBBON-1)*(w-1)*6];
        for(int i=0;i<RIBBON-1;i++)for(int j=0;j<w-1;j++){int a=i*w+j;for(int v:new int[]{a,a+1,a+w,a+1,a+w+1,a+w})index[k++]=(short)v;}
        return index;
    }
}
