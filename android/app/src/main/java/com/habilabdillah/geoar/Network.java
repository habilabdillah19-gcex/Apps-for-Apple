package com.habilabdillah.geoar;

import android.net.Uri;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Network {
    static final String AGENT = "Map.AR-Android/1.13.0-rc3 (https://github.com/habilabdillah19-gcex/Apps-for-Apple)";
    static final String DEFAULT_SEARCH = "https://nominatim.openstreetmap.org/search";
    static final String DEFAULT_ROUTE = "https://valhalla1.openstreetmap.de/route";
    static final class Place {
        final String name; final RouteGeometry.Point point; final double heightMeters;
        Place(String name,double lat,double lon){this(name,lat,lon,Double.NaN);}
        Place(String name,double lat,double lon,double height){this.name=name;this.point=new RouteGeometry.Point(lat,lon);this.heightMeters=LandmarkMath.validatedHeight(height);}
        JSONObject json() throws JSONException {
            JSONObject j=new JSONObject().put("name",name).put("lat",point.lat).put("lon",point.lon);
            if(Double.isFinite(heightMeters))j.put("heightMeters",heightMeters);
            return j;
        }
        static Place from(JSONObject j) throws JSONException {return new Place(j.getString("name"),j.getDouble("lat"),j.getDouble("lon"),j.optDouble("heightMeters",Double.NaN));}
        boolean same(Place p) { return p!=null && RouteGeometry.distance(point,p.point)<2; }
    }
    static final class Step {
        final int index; final String instruction; final double length;
        Step(int index, String instruction, double length) { this.index=index;this.instruction=instruction;this.length=length; }
    }
    static final class Route {
        final List<RouteGeometry.Point> points;
        final List<Step> steps;
        final double[] lengths;final int[] stepIndices;
        final double km,seconds;final boolean imported,offline;
        Route(List<RouteGeometry.Point> points,List<Step> steps,double km,double seconds) {
            this(points,steps,km,seconds,false);
        }
        Route(List<RouteGeometry.Point> points,List<Step> steps,double km,double seconds,boolean imported) {
            this(points,steps,km,seconds,imported,false);
        }
        Route(List<RouteGeometry.Point> points,List<Step> steps,double km,double seconds,boolean imported,boolean offline) {
            if(points.size()<2||points.size()>50000||steps.isEmpty()||!Double.isFinite(km)||km<=0||!Double.isFinite(seconds)||seconds<=0)throw new IllegalArgumentException("Invalid route");
            this.points=Collections.unmodifiableList(new ArrayList<>(points));this.steps=Collections.unmodifiableList(new ArrayList<>(steps));this.km=km;this.seconds=seconds;
            this.lengths=RouteGeometry.cumulative(points);this.imported=imported;this.offline=offline;
            stepIndices=new int[steps.size()];int previous=-1;
            for(int i=0;i<steps.size();i++){int index=steps.get(i).index;if(index<previous||index<0||index>=points.size())throw new IllegalArgumentException("Invalid maneuver");stepIndices[i]=index;previous=index;}
        }
        int nextStep(double progress){return JourneyMath.nextStep(lengths,stepIndices,progress);}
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
                .appendQueryParameter("extratags","1").appendQueryParameter("limit","6").appendQueryParameter("accept-language","id,en")
                .appendQueryParameter("q",query).build().toString();
        JSONArray results=new JSONArray(request(url));
        List<Place> places=new ArrayList<>();
        for(int i=0;i<results.length();i++){
            JSONObject p=results.getJSONObject(i);
            JSONObject tags=p.optJSONObject("extratags");
            places.add(new Place(p.getString("display_name"),p.getDouble("lat"),p.getDouble("lon"),tags==null?Double.NaN:LandmarkMath.height(tags.optString("height",""))));
        }
        cache.put(key,places);
        return places;
    }
    static List<Route> alternatives(String endpoint,RouteGeometry.Point from,RouteGeometry.Point to,boolean walking,boolean alternate) throws Exception {
        return alternatives(endpoint,from,to,walking,alternate,false,false);
    }
    static List<Route> alternatives(String endpoint,RouteGeometry.Point from,RouteGeometry.Point to,boolean walking,boolean alternate,boolean avoidTolls,boolean avoidFerries)throws Exception {
        JSONObject query=new JSONObject().put("locations",new JSONArray()
                .put(new JSONObject().put("lat",from.lat).put("lon",from.lon))
                .put(new JSONObject().put("lat",to.lat).put("lon",to.lon)))
                .put("costing",walking?"pedestrian":"auto").put("units","kilometers").put("language","id-ID").put("alternates",alternate?2:0);
        if(!walking){
            JSONObject auto=new JSONObject();
            if(avoidTolls)auto.put("use_tolls",0.0);
            if(avoidFerries)auto.put("use_ferry",0.0);
            if(auto.length()>0)query.put("costing_options",new JSONObject().put("auto",auto));
        }
        JSONObject response=new JSONObject(request(Uri.parse(endpoint).buildUpon()
                .appendQueryParameter("json",query.toString()).build().toString()));
        List<Route> routes=new ArrayList<>();routes.add(parseTrip(response.getJSONObject("trip")));
        JSONArray alternatives=response.optJSONArray("alternates");
        if(alternatives!=null)for(int i=0;i<Math.min(2,alternatives.length());i++){
            try{JSONObject a=alternatives.getJSONObject(i);routes.add(parseTrip(a.optJSONObject("trip")==null?a:a.getJSONObject("trip")));}catch(Exception ignored){}
        }
        return routes;
    }
    private static Route parseTrip(JSONObject trip) throws Exception {
        JSONArray legs=trip.getJSONArray("legs");List<RouteGeometry.Point> points=new ArrayList<>();List<Step> steps=new ArrayList<>();
        for(int k=0;k<legs.length();k++){
            JSONObject leg=legs.getJSONObject(k);
            List<RouteGeometry.Point> part=RouteGeometry.decode(leg.getString("shape"));
            int offset=points.size();
            if(offset>0){
                if(RouteGeometry.distance(points.get(offset-1),part.get(0))>2)throw new IOException("Disconnected route legs");
                offset--;points.addAll(part.subList(1,part.size()));
            }else points.addAll(part);
            if(points.size()>50000)throw new IOException("Too many points; plan smaller segments");
            JSONArray m=leg.getJSONArray("maneuvers");
            for(int i=0;i<m.length();i++){
                JSONObject x=m.getJSONObject(i);int index=x.getInt("begin_shape_index");
                if(index>=0&&index<part.size())steps.add(new Step(offset+index,x.getString("instruction"),x.optDouble("length",0)*1000));
            }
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
