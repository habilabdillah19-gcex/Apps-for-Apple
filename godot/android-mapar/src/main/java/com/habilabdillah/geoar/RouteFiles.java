package com.habilabdillah.geoar;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Local, size-bounded WGS84 GeoJSON. Imported paths are unverified walking geometry. */
final class RouteFiles {
    static String read(InputStream source) throws IOException {
        if(source==null)throw new IOException("File unavailable");
        try(InputStream in=source;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){
                if(out.size()+n>5*1024*1024)throw new IOException("File too large");out.write(buffer,0,n);
            }
            return out.toString("UTF-8");
        }
    }
    static JSONObject feature(List<RouteGeometry.Point> path,String name) throws JSONException {
        JSONArray coords=new JSONArray();
        for(RouteGeometry.Point p:path)coords.put(new JSONArray().put(p.lon).put(p.lat));
        return new JSONObject().put("type","Feature").put("properties",new JSONObject().put("name",name))
            .put("geometry",new JSONObject().put("type","LineString").put("coordinates",coords));
    }
    static JSONObject saved(Network.Route r,Network.Place destination,boolean walking) throws JSONException {
        JSONObject f=feature(r.points,destination.name),props=f.getJSONObject("properties");
        JSONArray steps=new JSONArray();for(Network.Step s:r.steps)steps.put(new JSONObject().put("index",s.index).put("instruction",s.instruction).put("length",s.length));
        props.put("mapar",1).put("destination",destination.json()).put("walking",walking).put("imported",r.imported).put("offline",r.offline)
            .put("km",r.km).put("seconds",r.seconds).put("steps",steps);
        return f;
    }
    static final class Loaded {
        final Network.Route route;final Network.Place destination;final boolean walking;
        Loaded(Network.Route r,Network.Place d,boolean w){route=r;destination=d;walking=w;}
    }
    static Loaded parse(String json,boolean trustedLocal) throws Exception {
        JSONObject root=new JSONObject(json);
        if(root.has("crs"))throw new IOException("Use WGS84 longitude/latitude");
        JSONObject f=root;
        if("FeatureCollection".equals(root.optString("type"))){
            JSONArray fs=root.getJSONArray("features");if(fs.length()!=1)throw new IOException("Only one LineString");
            f=fs.getJSONObject(0);
        }
        if(f.has("crs"))throw new IOException("Use WGS84");
        JSONObject geom="Feature".equals(f.optString("type"))?f.getJSONObject("geometry"):f;
        if(!"LineString".equals(geom.getString("type"))||geom.has("crs"))throw new IOException("LineString only");
        JSONArray coords=geom.getJSONArray("coordinates");if(coords.length()<2||coords.length()>50000)throw new IOException("Invalid route length");
        List<RouteGeometry.Point> points=new ArrayList<>();
        for(int i=0;i<coords.length();i++){
            JSONArray xy=coords.getJSONArray(i);if(xy.length()<2)throw new IOException("Invalid point");
            RouteGeometry.Point p=new RouteGeometry.Point(xy.getDouble(1),xy.getDouble(0));
            if(trustedLocal||points.isEmpty()||RouteGeometry.distance(points.get(points.size()-1),p)>.05)points.add(p);
        }
        if(points.size()<2)throw new IOException("Duplicate points");
        double[] cum=RouteGeometry.cumulative(points);double distance=cum[cum.length-1];
        if(distance<2||distance>(trustedLocal?12000000:2000000))throw new IOException("Invalid geographic length");
        JSONObject props=f.optJSONObject("properties");if(props==null)props=new JSONObject();
        RouteGeometry.Point last=points.get(points.size()-1);
        String name=props.optString("name","Rute impor");if(name.length()>200)name=name.substring(0,200);
        Network.Place dest=new Network.Place(name,last.lat,last.lon);boolean walking=true;boolean imported=true;boolean offline=false;
        List<Network.Step> steps=new ArrayList<>();
        double km=distance/1000,seconds=distance/1.25;
        if(trustedLocal&&props.optInt("mapar")==1){
            JSONArray arr=props.getJSONArray("steps");
            if(arr.length()>50000)throw new IOException("Invalid steps");
            int prev=-1;for(int i=0;i<arr.length();i++){
                JSONObject step=arr.getJSONObject(i);int index=step.getInt("index");
                if(index<prev||index<0||index>=points.size())throw new IOException("Invalid step");
                prev=index;steps.add(new Network.Step(index,step.getString("instruction"),Math.max(0,step.getDouble("length"))));
            }
            km=props.getDouble("km");seconds=props.getDouble("seconds");
            dest=Network.Place.from(props.getJSONObject("destination"));walking=props.getBoolean("walking");imported=props.optBoolean("imported",true);offline=props.optBoolean("offline",false);
        }else{
            steps.add(new Network.Step(0,"Ikuti jalur impor (perkiraan)",0));int lastStep=0;
            for(int i=1;i<points.size()-1;i++){
                double angle=ArMath.wrap(ArMath.bearing(points.get(i),points.get(i+1))-ArMath.bearing(points.get(i-1),points.get(i)));
                if(Math.abs(angle)>=48&&cum[i]-cum[lastStep]>12){
                    steps.add(new Network.Step(i,angle>0?"Ikuti belokan kanan":"Ikuti belokan kiri",cum[i]-cum[lastStep]));lastStep=i;
                }
            }
            steps.add(new Network.Step(points.size()-1,"Menuju akhir jalur impor",distance-cum[lastStep]));
        }
        return new Loaded(new Network.Route(points,steps,km,seconds,imported,offline),dest,walking);
    }
}
