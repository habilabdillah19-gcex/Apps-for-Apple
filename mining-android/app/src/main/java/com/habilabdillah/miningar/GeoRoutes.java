package com.habilabdillah.miningar;
import org.json.*;
import java.util.*;

/** RFC 7946 lon/lat lines; not a routing engine. Z is deliberately not interpreted as design RL. */
final class GeoRoutes {
    static Design read(String json,Utm.Crs crs)throws JSONException{
        ArrayList<Design.StringLine> lines=new ArrayList<>();
        int[] count={0,0};
        visit(new JSONObject(json),crs,lines,count,0);
        return new Design(lines,count[1],6);
    }
    static void visit(JSONObject o,Utm.Crs crs,List<Design.StringLine> lines,int[] count,int depth)throws JSONException{
        if(depth>8)throw new JSONException("GeoJSON terlalu dalam");
        if(o.has("crs"))throw new JSONException("Gunakan GeoJSON WGS84 lon/lat tanpa CRS lama");
        String type=o.getString("type");
        switch(type){
            case "FeatureCollection": {
                JSONArray a=o.getJSONArray("features");for(int i=0;i<a.length();i++)visit(a.getJSONObject(i),crs,lines,count,depth+1);break;
            }
            case "Feature": {
                JSONObject g=o.optJSONObject("geometry");if(g!=null)visit(g,crs,lines,count,depth+1);else count[1]++;break;
            }
            case "LineString": add(o.getJSONArray("coordinates"),crs,lines,count);break;
            case "MultiLineString": {
                JSONArray a=o.getJSONArray("coordinates");for(int i=0;i<a.length();i++)add(a.getJSONArray(i),crs,lines,count);break;
            }
            default:count[1]++;
        }
    }
    static void add(JSONArray a,Utm.Crs crs,List<Design.StringLine> lines,int[] count)throws JSONException{
        ArrayList<Design.Vertex> p=new ArrayList<>();
        if(a.length()<2)throw new JSONException("LineString kurang dari 2 titik");
        for(int i=0;i<a.length();i++){
            if(++count[0]>DxfReader.MAX_VERTICES)throw new JSONException("Batas titik GeoJSON terlampaui");
            JSONArray v=a.getJSONArray(i);Utm.Point u=crs.forward(v.getDouble(1),v.getDouble(0));
            p.add(new Design.Vertex(u.e,u.n,0));
        }
        lines.add(new Design.StringLine("RUTE GEOJSON (2D)",p,false));
    }
}
