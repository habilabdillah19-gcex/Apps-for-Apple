package com.habilabdillah.geoar;

import java.io.*;
import org.json.*;
import java.util.*;

/** Prepared legs are separate bounded files; an itinerary never implies straight-line routing. */
final class JourneyStore {
    static final int MAX_STOPS=100,LEG_LIMIT=5*1024*1024;static final long QUOTA=100L*1024*1024;
    private final File dir,meta;
    final List<Network.Place> stops=new ArrayList<>();
    boolean walking=false;int active=0;long epoch=0;
    Network.Place origin;
    final double[] km=new double[MAX_STOPS],seconds=new double[MAX_STOPS];
    JourneyStore(File parent){
        dir=new File(parent,"journey-v1");dir.mkdirs();meta=new File(dir,"journey.json");
        try{JSONObject j=new JSONObject(RoadPack.load(meta,256*1024));walking=j.getBoolean("walking");active=j.getInt("active");epoch=j.optLong("epoch",1);
            JSONArray a=j.getJSONArray("stops");if(a.length()>MAX_STOPS||active<0||active>a.length())throw new IOException("Invalid itinerary");
            for(int i=0;i<a.length();i++)stops.add(Network.Place.from(a.getJSONObject(i)));
            if(j.has("origin"))origin=Network.Place.from(j.getJSONObject("origin"));
            JSONArray legs=j.optJSONArray("legs");
            if(legs!=null)for(int i=0;i<Math.min(legs.length(),stops.size());i++){JSONArray v=legs.getJSONArray(i);km[i]=v.optDouble(0,0);seconds[i]=v.optDouble(1,0);if(!file(i).isFile()||km[i]<=0||seconds[i]<=0){km[i]=0;seconds[i]=0;}}
        }catch(Exception e){stops.clear();active=0;origin=null;Arrays.fill(km,0);Arrays.fill(seconds,0);}
    }
    private File file(int i){return new File(dir,"leg-"+i+".geojson");}
    synchronized void commit()throws Exception{
        JSONObject root=new JSONObject().put("format","mapar-journey-1").put("walking",walking).put("active",active).put("epoch",epoch);
        JSONArray a=new JSONArray(),l=new JSONArray();for(int i=0;i<stops.size();i++){a.put(stops.get(i).json());l.put(new JSONArray().put(km[i]).put(seconds[i]));}
        root.put("stops",a).put("legs",l);if(origin!=null)root.put("origin",origin.json());RoadPack.write(meta,root.toString());
    }
    synchronized void append(Network.Place p)throws Exception{
        if(stops.size()>=MAX_STOPS)throw new IOException("Maksimum 100 titik singgah");
        if(!stops.isEmpty()&&stops.get(stops.size()-1).same(p))throw new IOException("Titik sama");
        stops.add(p);epoch++;commit();
    }
    synchronized void removeLast()throws Exception{
        if(stops.isEmpty())return;
        int i=stops.size()-1;file(i).delete();km[i]=seconds[i]=0;stops.remove(i);active=Math.min(active,stops.size());epoch++;commit();
    }
    synchronized void clear()throws Exception{
        for(int i=0;i<MAX_STOPS;i++)file(i).delete();stops.clear();Arrays.fill(km,0);Arrays.fill(seconds,0);active=0;origin=null;epoch++;commit();
    }
    synchronized void mode(boolean value)throws Exception{
        if(value==walking)return;
        for(int i=0;i<MAX_STOPS;i++)file(i).delete();Arrays.fill(km,0);Arrays.fill(seconds,0);active=0;origin=null;walking=value;epoch++;commit();
    }
    synchronized void startAt(Network.Place p)throws Exception{if(origin==null){origin=p;commit();}}
    synchronized boolean ready(int i){return i>=0&&i<stops.size()&&km[i]>0&&file(i).isFile();}
    synchronized int prepared(){int n=0;for(int i=0;i<stops.size();i++)if(ready(i))n++;return n;}
    synchronized double totalKm(){double d=0;for(int i=0;i<stops.size();i++)if(ready(i))d+=km[i];return d;}
    synchronized double coveredKm(){double d=0;for(int i=0;i<active;i++)if(ready(i))d+=km[i];return d;}
    synchronized double totalSeconds(){double s=0;for(int i=0;i<stops.size();i++)if(ready(i))s+=seconds[i];return s;}
    synchronized RouteFiles.Loaded load(int i)throws Exception{
        if(!ready(i))throw new IOException("Segmen belum siap");RouteFiles.Loaded l=RouteFiles.parse(RoadPack.load(file(i),LEG_LIMIT),true);
        if(!l.destination.same(stops.get(i))||l.walking!=walking)throw new IOException("Segment mismatch");return l;
    }
    synchronized void save(int i,Network.Route r,Network.Place p,boolean w,long token)throws Exception{
        if(token!=epoch||i<0||i>=stops.size()||!stops.get(i).same(p)||w!=walking)throw new IOException("Itinerary changed");
        String data=RouteFiles.saved(r,p,w).toString();long bytes=data.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        long used=0;for(int k=0;k<stops.size();k++)if(k!=i)used+=file(k).length();
        if(bytes>LEG_LIMIT||used+bytes>QUOTA)throw new IOException("Paket perjalanan melebihi kuota");
        RoadPack.write(file(i),data);km[i]=r.km;seconds[i]=r.seconds;commit();
    }
    synchronized void complete(int i)throws Exception{if(i==active&&i<stops.size()){active++;commit();}}
    synchronized void setActive(int i)throws Exception{if(i!=active)throw new IOException("Lanjutkan segmen aktif");}
    synchronized void importPlan(String text)throws Exception{
        JSONObject j=new JSONObject(text);if(!"mapar-journey-1".equals(j.getString("format")))throw new IOException("Invalid itinerary format");
        JSONArray a=j.getJSONArray("stops");if(a.length()<1||a.length()>MAX_STOPS)throw new IOException("Invalid itinerary size");
        List<Network.Place> v=new ArrayList<>();for(int i=0;i<a.length();i++){Network.Place p=Network.Place.from(a.getJSONObject(i));if(p.name.length()>200||p.name.isEmpty()||i>0&&v.get(i-1).same(p))throw new IOException("Invalid stop");v.add(p);}
        boolean w=j.optBoolean("walking",false);clear();stops.addAll(v);walking=w;epoch++;commit();
    }
    synchronized String plan()throws Exception{
        JSONArray a=new JSONArray();for(Network.Place p:stops)a.put(p.json());
        return new JSONObject().put("format","mapar-journey-1").put("walking",walking).put("stops",a).toString();
    }
}
