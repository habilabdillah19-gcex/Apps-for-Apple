package com.habilabdillah.geoar;

import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.*;
import java.util.*;

/** Explicit, locally imported, versioned WGS84 network. Never silently treats a line as a road graph. */
final class RoadPack {
    static final int LIMIT=16*1024*1024;
    final RoadGraph graph;final String name,source,date;
    RoadPack(RoadGraph g,String name,String source,String date){graph=g;this.name=name;this.source=source;this.date=date;}
    static String read(InputStream input,int limit)throws IOException{
        if(input==null)throw new IOException("No input");
        try(InputStream in=input;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>limit)throw new IOException("File too large");out.write(b,0,n);}
            return out.toString("UTF-8");
        }
    }
    static RoadPack parse(String text)throws Exception{
        JSONObject root=new JSONObject(text);
        if(!"mapar-roadpack-1".equals(root.getString("format"))||root.has("crs")||!root.getBoolean("directed"))throw new IOException("Directed Map.AR WGS84 pack required");
        String name=root.getString("name"),source=root.getString("source"),date=root.getString("date");
        if(name.isEmpty()||name.length()>120||source.isEmpty()||source.length()>300||date.length()>40)throw new IOException("Pack provenance required");
        JSONArray ns=root.getJSONArray("nodes"),es=root.getJSONArray("edges"),ts=root.optJSONArray("forbiddenTurns");
        if(ns.length()<2||ns.length()>RoadGraph.MAX_NODES||es.length()<1||es.length()>RoadGraph.MAX_EDGES||ts!=null&&ts.length()>RoadGraph.MAX_EDGES)throw new IOException("Pack bounds");
        List<RouteGeometry.Point> n=new ArrayList<>();List<RoadGraph.Edge> e=new ArrayList<>();
        for(int i=0;i<ns.length();i++){JSONArray p=ns.getJSONArray(i);if(p.length()!=2)throw new IOException("WGS84 only");n.add(new RouteGeometry.Point(p.getDouble(1),p.getDouble(0)));}
        for(int i=0;i<es.length();i++){JSONArray a=es.getJSONArray(i);if(a.length()!=6)throw new IOException("Invalid edge");e.add(new RoadGraph.Edge(a.getInt(0),a.getInt(1),a.getInt(2),a.getDouble(3),a.getBoolean(4),a.getBoolean(5)));}
        Set<Long> turns=new HashSet<>();if(ts!=null)for(int i=0;i<ts.length();i++){JSONArray t=ts.getJSONArray(i);turns.add(RoadGraph.transition(t.getInt(0),t.getInt(1)));}
        return new RoadPack(new RoadGraph(n,e,turns),name,source,date);
    }
    static void write(File f,String s)throws IOException{AtomicFile a=new AtomicFile(f);FileOutputStream o=a.startWrite();try{o.write(s.getBytes(StandardCharsets.UTF_8));a.finishWrite(o);}catch(IOException e){a.failWrite(o);throw e;}}
    static String load(File f,int limit)throws IOException{return read(new AtomicFile(f).openRead(),limit);}
    Network.Route route(RouteGeometry.Point from,RouteGeometry.Point to,boolean walking,boolean avoidTolls,boolean avoidFerries){
        RoadGraph.Result result=graph.route(from,to,walking,avoidTolls,avoidFerries);List<RouteGeometry.Point> p=result.path;double[] d=RouteGeometry.cumulative(p);
        List<Network.Step> steps=new ArrayList<>();steps.add(new Network.Step(0,"Ikuti jaringan offline; pastikan akses",0));int last=0;
        for(int i=1;i<p.size()-1;i++){double angle=ArMath.wrap(ArMath.bearing(p.get(i),p.get(i+1))-ArMath.bearing(p.get(i-1),p.get(i)));if(Math.abs(angle)>35&&d[i]-d[last]>8){steps.add(new Network.Step(i,angle>0?"Ikuti belokan kanan":"Ikuti belokan kiri",d[i]-d[last]));last=i;}}
        steps.add(new Network.Step(p.size()-1,"Akhir jaringan offline; periksa tujuan",d[d.length-1]-d[last]));
        return new Network.Route(p,steps,d[d.length-1]/1000,result.seconds, false,true);
    }
}
