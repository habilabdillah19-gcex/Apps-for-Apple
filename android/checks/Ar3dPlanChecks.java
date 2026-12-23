package com.habilabdillah.geoar;

import java.util.*;

/** Placement of the 3D objects. With an argument, also writes the scenes for tools/ar3d/preview.js. */
public final class Ar3dPlanChecks {
    private static int count=0;
    private static void check(boolean ok,String name){count++;if(!ok)throw new AssertionError(name);}
    private static boolean near(double a,double b,double e){return Math.abs(a-b)<=e;}
    static RouteGeometry.Point at(RouteGeometry.Point o,double e,double n){
        double lat=o.lat+n/ArMath.METRES_PER_DEGREE;return new RouteGeometry.Point(lat,o.lon+e/(ArMath.METRES_PER_DEGREE*Math.cos(Math.toRadians((o.lat+lat)/2))));
    }
    static double[] lengths(List<RouteGeometry.Point> p){double[] l=new double[p.size()];for(int i=1;i<l.length;i++)l[i]=l[i-1]+RouteGeometry.distance(p.get(i-1),p.get(i));return l;}
    static Map<String,Float> advance(){Map<String,Float> m=new HashMap<>();for(char c:"0123456789mk,± ".toCharArray())m.put(String.valueOf(c),.6f);return m;}
    static Ar3dPlan.Item find(Ar3dPlan p,String mesh){for(Ar3dPlan.Item i:p.items)if(i.mesh.equals(mesh))return i;return null;}
    static int count(Ar3dPlan p,String mesh){int n=0;for(Ar3dPlan.Item i:p.items)if(i.mesh.equals(mesh))n++;return n;}
    static float[] apply(float[] m,double x,double y,double z){return new float[]{(float)(m[0]*x+m[4]*y+m[8]*z+m[12]),(float)(m[1]*x+m[5]*y+m[9]*z+m[13]),(float)(m[2]*x+m[6]*y+m[10]*z+m[14])};}
    public static void main(String[] args)throws Exception{
        RouteGeometry.Point o=new RouteGeometry.Point(-6.6012,106.8046);
        // 20 m north, then right for 30 m.
        List<RouteGeometry.Point> path=Arrays.asList(o,at(o,0,20),at(o,30,20));double[] len=lengths(path);
        Ar3dPlan p=new Ar3dPlan();p.flow(path,len,o,0,2,16.8,2.1,0,false,null);
        check(count(p,"path_core")>=6,"arrows ahead");
        for(Ar3dPlan.Item i:p.items)if(i.mesh.equals("path_core")){
            check(i.matrix[14]<=-2&&i.matrix[14]>=-16.8,"arrows stay in range");check(near(i.matrix[12],0,.01),"arrows on the route");
            float[] tip=apply(i.matrix,0,0,-1);check(tip[2]<i.matrix[14],"arrow points north");
        }
        p=new Ar3dPlan();p.flow(path,len,o,22,2,16.8,2.1,0,false,null);
        float[] m=find(p,"path_core").matrix,tip=apply(m,0,0,-1);check(tip[0]>m[12]&&near(tip[2],m[14],.02),"arrow points east after the corner");
        for(double t=0;t<4;t+=.13){p=new Ar3dPlan();p.flow(path,len,o,0,2,16.8,2.1,t,true,null);for(Ar3dPlan.Item i:p.items)if(i.mesh.equals("path_core"))check(i.matrix[14]<-1.99,"moving arrow never under the feet");}
        p=new Ar3dPlan();p.flow(path,len,o,len[2]-1.5,2,16.8,2.1,0,false,null);check(p.items.isEmpty(),"no arrow past the destination");
        p=new Ar3dPlan();p.flow(path,len,o,0,2,16.8,2.1,0,false,at->at<8?.2:Double.NaN);check(count(p,"path_core")==3,"arrows only on observed ground");for(Ar3dPlan.Item i:p.items)if(i.mesh.equals("path_shadow"))check(near(i.matrix[13],.2,1e-5),"arrow on the observed height");
        p=new Ar3dPlan();p.sign(0,2,-6,0,0,40,1,1,0,false);float[] tilted=find(p,"turn_up").matrix,point=apply(tilted,0,1,0);check(point[0]-tilted[12]>.6&&point[1]>tilted[13],"approximate direction leans right");
        // The sign shows the right arrow, upright and facing the viewer from every side.
        for(double angle:new double[]{90,-90,0}){
            p=new Ar3dPlan();p.sign(0,2,-6,0,0,angle,1,Ar3dPlan.MINT,0,false);
            check(count(p,"turn_right")==(angle>0?1:0)&&count(p,"turn_left")==(angle<0?1:0)&&count(p,"turn_up")==(angle==0?1:0),"sign arrow "+angle);
        }
        for(int a=0;a<360;a+=30){
            double x=6*Math.sin(Math.toRadians(a)),z=-6*Math.cos(Math.toRadians(a));p=new Ar3dPlan();p.sign(x,2,z,0,0,90,1,Ar3dPlan.MINT,0,false);
            float[] s=find(p,"turn_right").matrix,f=apply(s,0,0,1),r=apply(s,1,0,0),u=apply(s,0,1,0);
            check(Math.hypot(f[0],f[2])<5.01,"sign front to the viewer "+a);check(near(u[1]-s[13],1,1e-4),"sign upright");
            check((r[0]-s[12])*Math.cos(Math.toRadians(a))+(r[2]-s[14])*Math.sin(Math.toRadians(a))>.99,"sign not mirrored "+a);
        }
        p=new Ar3dPlan();check(p.turn(path.get(1),o,0,0,20,90,"20 m",advance(),1,0,false),"turn ahead");
        check(near(find(p,"turn_disc").matrix[14],-20,.05),"sign on the corner");check(find(p,"g2_face").matrix[12]<find(p,"gm_face").matrix[12],"digits left to right");
        check(!new Ar3dPlan().turn(path.get(1),o,0,0,46,90,"46 m",advance(),1,0,false),"far turn waits");
        check(!new Ar3dPlan().turn(path.get(1),o,0,0,20,Double.NaN,"20 m",advance(),1,0,false),"unknown turn has no sign");
        p=new Ar3dPlan();p.turn(at(o,0,2),o,0,0,2,90,"2 m",advance(),1,0,false);check(near(find(p,"turn_disc").matrix[14],-4.5,.05),"near sign keeps its distance");
        check(Ar3dPlan.rest(33_000_000L)==0&&Ar3dPlan.rest(120_000_000L)==0,"no pause while the device keeps up");
        check(Ar3dPlan.rest(300_000_000L)==600_000_000L&&Ar3dPlan.rest(5_000_000_000L)==1_000_000_000L,"pause when the graphics chip is far behind");
        p=new Ar3dPlan();check(!p.words("20 ft",advance(),0,0,-5,0,0,1,0)&&p.items.isEmpty(),"unknown glyph leaves nothing");
        check(p.words("1.2 km",advance(),0,0,-5,0,0,1,0)&&find(p,"g,_face")!=null,"decimal comma");
        for(Ar3dPlan.Item item:p.items)check(!item.mesh.endsWith("_glass"),"digits have no dark outline");
        // The digits run to the viewer's right for every viewing direction.
        for(int a=0;a<360;a+=30){
            double x=6*Math.sin(Math.toRadians(a)),z=-6*Math.cos(Math.toRadians(a));p=new Ar3dPlan();p.words("1m",advance(),x,1,z,0,0,1,0);
            float[] one=find(p,"g1_face").matrix,metre=find(p,"gm_face").matrix;double right=(metre[12]-one[12])*Math.cos(Math.toRadians(a))+(metre[14]-one[14])*Math.sin(Math.toRadians(a));check(right>.5,"reading direction "+a);
        }
        // The 3D camera agrees with the 2D projection that labels use.
        Random random=new Random(7);
        for(int i=0;i<400;i++){
            double yaw=random.nextDouble()*2*Math.PI,pitch=(random.nextDouble()-.5)*1.2,roll=(random.nextDouble()-.5)*.8,dec=random.nextDouble()*20-10;float[] r=rotation(yaw,pitch,roll);
            double e=random.nextDouble()*60-30,n=random.nextDouble()*60-30,up=random.nextDouble()*4;
            ArMath.Projection flat=ArMath.project(e,n,up-Ar3dPlan.EYE,dec,r,50,70);float[] deep=Ar3dPlan.project(Ar3dPlan.camera(r,dec,0,0),Ar3dPlan.projection(50,70,.1,120),e,up,-n);
            if(flat.depth>1.5)check(deep!=null&&near(deep[0],(flat.x+1)/2,2e-3*Math.max(1,Math.abs(flat.x)))&&near(deep[1],(flat.y+1)/2,2e-3*Math.max(1,Math.abs(flat.y))),"projection "+i);
        }
        p=new Ar3dPlan();p.path(path,len,o,2.5,16);check(p.ribbon!=null&&p.ribbon.length==72,"lit path");for(int i=1;i<36;i++)check(p.ribbon[2*i+1]<p.ribbon[2*i-1]+1e-4,"lit path runs forward");
        p=new Ar3dPlan();p.path(path,len,o,len[2]-2,len[2]+9);check(p.ribbon==null,"no lit path at the end");
        p=new Ar3dPlan();double top=p.pin(12,-40,0,0,false,0,false);check(top>4&&find(p,"arrive_ring")==null,"far pin is large");
        p=new Ar3dPlan();p.pin(0,-5,0,0,true,0,false);check(find(p,"arrive_ring")!=null&&find(p,"pin_eye").matrix[14]>-5,"arrival ring, eye to the viewer");
        p=new Ar3dPlan();p.feet(0,0,90,false);check(find(p,"me_weak_ring").tint==Ar3dPlan.AMBER,"uncertain ring is amber");
        for(double t=0;t<9;t+=.37){p=new Ar3dPlan();p.motes(path,len,o,3,t);for(Ar3dPlan.Item i:p.items)for(float v:i.matrix)check(Float.isFinite(v),"motes finite");}
        System.out.println("Ar3dPlan checks: "+count);
        if(args.length>0)preview(args[0],args[1]);
    }
    /** Device axes in east/north/up columns: camera looks along -z. */
    static float[] rotation(double yaw,double pitch,double roll){
        double[] f={Math.sin(yaw)*Math.cos(pitch),Math.cos(yaw)*Math.cos(pitch),Math.sin(pitch)},r={Math.cos(yaw),-Math.sin(yaw),0},u=cross(r,f);
        double c=Math.cos(roll),s=Math.sin(roll);float[] m=new float[9];
        for(int i=0;i<3;i++){m[3*i]=(float)(r[i]*c+u[i]*s);m[3*i+1]=(float)(u[i]*c-r[i]*s);m[3*i+2]=(float)-f[i];}return m;
    }
    private static double[] cross(double[] a,double[] b){return new double[]{a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]};}
    private static void preview(String file,String widths)throws Exception{
        Map<String,Float> advance=new HashMap<>();for(String q:widths.split(";")){int cut=q.lastIndexOf('=');advance.put(q.substring(0,cut),Float.parseFloat(q.substring(cut+1)));}
        RouteGeometry.Point o=new RouteGeometry.Point(-6.6012,106.8046);
        List<RouteGeometry.Point> path=Arrays.asList(at(o,.1,0),at(o,.45,3.2),at(o,.85,8),at(o,1.15,14),at(o,1.15,20),at(o,14,24)),bend=Arrays.asList(at(o,.1,0),at(o,.45,3.2),at(o,.95,9),at(o,1.15,12.2),at(o,8,13));
        Map<String,Ar3dPlan> scenes=new LinkedHashMap<>();
        Ar3dPlan p=new Ar3dPlan();p.feet(0,0,0,true);double[] l=lengths(path);p.flow(path,l,o,0,2,16.8,2.1,.7,true,null);p.motes(path,l,o,0,.7);p.turn(path.get(4),o,0,0,20,90,"20 m",advance,1,.7,true);p.pin(12.6,-46.3,0,0,false,.7,true);scenes.put("jalan",p);
        p=new Ar3dPlan();p.feet(0,0,0,true);l=lengths(bend);p.path(bend,l,o,2.5,16);p.flow(bend,l,o,0,2,16.8,2.1,.7,true,null);p.turn(bend.get(3),o,0,0,12,90,"12 m",advance,1,.7,true);p.pin(12.6,-46.3,0,0,false,.7,true);scenes.put("berhenti",p);
        p=new Ar3dPlan();p.feet(0,0,0,false);p.sign(0,1.72,-4.2,0,0,-90,.6,AMBER_TINT,.7,true);p.words("±34 m",advance,0,.9,-4.2,0,0,.45,AMBER_TINT);scenes.put("lemah",p);
        p=new Ar3dPlan();p.feet(0,0,0,true);p.pin(.62,-5.2,0,0,true,.7,true);scenes.put("tiba",p);
        StringBuilder s=new StringBuilder("{");
        for(Map.Entry<String,Ar3dPlan> e:scenes.entrySet()){
            if(s.length()>1)s.append(',');s.append('"').append(e.getKey()).append("\":{\"items\":[");boolean first=true;
            for(Ar3dPlan.Item i:e.getValue().items){
                Ar3dPlan.Look k=Ar3dPlan.look(i.mesh,i.tint);if(!first)s.append(',');first=false;
                s.append("[\"").append(i.mesh).append("\",").append(Arrays.toString(i.matrix)).append(",[").append(k.kind).append(',').append(k.priority).append(',').append(k.roughness).append(',').append(k.metallic).append("],").append(Arrays.toString(k.base)).append(',').append(Arrays.toString(k.glow)).append(']');
            }
            s.append(']');float[] line=e.getValue().ribbon;
            if(line!=null){int n=Ar3dPlan.RIBBON*Ar3dPlan.ribbonColumns();float[] at=new float[3*n];byte[] c=new byte[4*n];Ar3dPlan.ribbon(line,at,c);s.append(",\"ribbon\":[").append(Arrays.toString(at)).append(',').append(Arrays.toString(c)).append(',').append(Arrays.toString(Ar3dPlan.ribbonIndices())).append(']');}
            s.append('}');
        }
        java.nio.file.Files.write(java.nio.file.Paths.get(file),s.append('}').toString().getBytes("UTF-8"));
    }
    private static final int AMBER_TINT=Ar3dPlan.AMBER;
}
