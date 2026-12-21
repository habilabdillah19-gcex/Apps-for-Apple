package com.habilabdillah.geoar;

import android.net.Uri;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Network {
    static final String AGENT = "Map.AR-Android/1.3.1-beta1 (https://github.com/habilabdillah19-gcex/Apps-for-Apple)";
    static final String DEFAULT_SEARCH = "https://nominatim.openstreetmap.org/search";
    static final String DEFAULT_ROUTE = "https://valhalla1.openstreetmap.de/route";
    static final class Place {
        final String name; final RouteGeometry.Point point;
        Place(String name, double lat, double lon) { this.name=name; this.point=new RouteGeometry.Point(lat,lon); }
        JSONObject json() throws JSONException { return new JSONObject().put("name",name).put("lat",point.lat).put("lon",point.lon); }
        static Place from(JSONObject j) throws JSONException { return new Place(j.getString("name"),j.getDouble("lat"),j.getDouble("lon")); }
        boolean same(Place p) { return p!=null && RouteGeometry.distance(point,p.point)<2; }
    }
    static final class Step {
        final int index; final String instruction; final double length;
        Step(int index, String instruction, double length) { this.index=index;this.instruction=instruction;this.length=length; }
    }
    static final class Route {
        final List<RouteGeometry.Point> points;
        final List<Step> steps;
        final double[] lengths;
        final double km,seconds;
        Route(List<RouteGeometry.Point> points,List<Step> steps,double km,double seconds) {
            this.points=points;this.steps=steps;this.km=km;this.seconds=seconds;this.lengths=RouteGeometry.cumulative(points);
        }
    }
    private static long lastGeocode;
    private static final Map<String,List<Place>> cache=new LinkedHashMap<String,List<Place>>(32,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,List<Place>> e){return size()>40;}
    };
    static synchronized List<Place> search(String endpoint,String query) throws Exception {
        String key=endpoint+"|"+query.toLowerCase(Locale.ROOT);
        if(cache.containsKey(key)) return cache.get(key);
        long delay=1100-(android.os.SystemClock.elapsedRealtime()-lastGeocode);
        if(delay>0) Thread.sleep(delay);
        lastGeocode=android.os.SystemClock.elapsedRealtime();
        String url=Uri.parse(endpoint).buildUpon().appendQueryParameter("format","jsonv2")
                .appendQueryParameter("limit","6").appendQueryParameter("accept-language","id,en")
                .appendQueryParameter("q",query).build().toString();
        JSONArray results=new JSONArray(request(url));
        List<Place> places=new ArrayList<>();
        for(int i=0;i<results.length();i++){
            JSONObject p=results.getJSONObject(i);
            places.add(new Place(p.getString("display_name"),p.getDouble("lat"),p.getDouble("lon")));
        }
        cache.put(key,places);
        return places;
    }
    static Route route(String endpoint,RouteGeometry.Point from,RouteGeometry.Point to,boolean walking) throws Exception {
        JSONObject query=new JSONObject().put("locations",new JSONArray()
                .put(new JSONObject().put("lat",from.lat).put("lon",from.lon))
                .put(new JSONObject().put("lat",to.lat).put("lon",to.lon)))
                .put("costing",walking?"pedestrian":"auto").put("units","kilometers").put("language","id-ID");
        JSONObject trip=new JSONObject(request(Uri.parse(endpoint).buildUpon()
                .appendQueryParameter("json",query.toString()).build().toString())).getJSONObject("trip");
        JSONObject leg=trip.getJSONArray("legs").getJSONObject(0);
        List<RouteGeometry.Point> points=RouteGeometry.decode(leg.getString("shape"));
        List<Step> steps=new ArrayList<>();
        JSONArray m=leg.getJSONArray("maneuvers");
        for(int i=0;i<m.length();i++){
            JSONObject s=m.getJSONObject(i);
            int index=s.getInt("begin_shape_index");
            if(index>=0 && index<points.size()) steps.add(new Step(index,s.getString("instruction"),s.optDouble("length",0)*1000));
        }
        if(steps.isEmpty()) throw new IOException("No route instructions");
        JSONObject summary=trip.getJSONObject("summary");
        return new Route(points,steps,summary.getDouble("length"),summary.getDouble("time"));
    }
    private static String request(String address) throws Exception {
        URL url=new URL(address);
        if(!"https".equals(url.getProtocol())) throw new IOException("HTTPS required");
        HttpURLConnection c=(HttpURLConnection)url.openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(16000);c.setReadTimeout(25000);
            c.setRequestProperty("User-Agent",AGENT);
            c.setRequestProperty("X-Client-Id","geoar-android-private-beta");
            c.setRequestProperty("Accept","application/json");
            if(c.getResponseCode()!=200) throw new IOException("HTTP "+c.getResponseCode());
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] chunk=new byte[8192];int n;
                while((n=in.read(chunk))!=-1){if(out.size()+n>8*1024*1024)throw new IOException("Response too large");out.write(chunk,0,n);}
                return out.toString("UTF-8");
            }
        }finally{c.disconnect();}
    }
}
