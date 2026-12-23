package com.habilabdillah.geoar;

import java.util.*;

/** Bounded spatial experience policy. POIs are map points, never detected objects. */
final class SpatialHud {
    static final int MAX_POIS=12,MAX_VISIBLE=2;
    static final double POI_RADIUS=120,MAX_ACCURACY=15;
    static final class Poi {
        final String name,category;final RouteGeometry.Point point;
        Poi(String name,RouteGeometry.Point point){this(name,point,"Lainnya");}
        Poi(String name,RouteGeometry.Point point,String category){this.name=ArExperience.shortName(name);this.point=point;this.category=category;}
    }
    static final String[] CATEGORIES={"Semua","Landmark","Kuliner","Transportasi","Fasilitas","Lainnya"};
    static String category(String raw){
        String c=raw==null?"":raw.toLowerCase(Locale.ROOT);
        if(c.matches(".*(park|garden|monument|museum|attraction|historic|tourism|viewpoint|artwork|fort|memorial|zoo).*"))return "Landmark";
        if(c.matches(".*(restaurant|cafe|food|bar|bakery|fast_food).*"))return "Kuliner";
        if(c.matches(".*(station|bus|rail|transport|airport|parking|ferry).*"))return "Transportasi";
        if(c.matches(".*(hospital|clinic|pharmacy|toilet|school|bank|library|police|shop|supermarket|worship).*"))return "Fasilitas";
        return "Lainnya";
    }
    static List<Poi> filter(List<Poi> pois,String category){
        if("Semua".equals(category))return pois;
        List<Poi> result=new ArrayList<>();for(Poi p:pois)if(category.equals(p.category))result.add(p);
        return result;
    }
    static final class Area {
        final String name,kind;final RouteGeometry.Point point;
        Area(String name,String kind,RouteGeometry.Point point){this.name=ArExperience.shortName(name);this.kind=kind;this.point=point;}
    }
    static Area nearestArea(List<Area> areas,RouteGeometry.Point origin){
        Area best=null;double score=Double.POSITIVE_INFINITY;
        if(origin==null)return null;
        for(Area a:areas){
            double limit;
            switch(a.kind==null?"":a.kind){
                case "neighbourhood":case "quarter":limit=350;break;
                case "suburb":case "village":limit=800;break;
                case "town":case "city":limit=1600;break;
                default:continue;
            }
            double d=RouteGeometry.distance(origin,a.point);
            if(!a.name.isEmpty()&&d<=limit&&d/limit<score){best=a;score=d/limit;}
        }return best;
    }
    static boolean refreshDue(RouteGeometry.Point last,RouteGeometry.Point now,long elapsed){
        return now!=null&&(last==null||elapsed>=20_000L&&RouteGeometry.distance(last,now)>=40||elapsed>=60_000L);
    }
    static boolean eligible(RouteGeometry.Point origin,RouteGeometry.Point poi,double accuracy){
        if(origin==null||poi==null||!Double.isFinite(accuracy)||accuracy<0||accuracy>MAX_ACCURACY)return false;
        double d=RouteGeometry.distance(origin,poi);
        return d>Math.max(5,accuracy)&&d<=POI_RADIUS;
    }
    static List<Poi> select(List<Poi> input,RouteGeometry.Point origin,RouteGeometry.Point destination,double accuracy){
        if(origin==null||input==null)return Collections.emptyList();
        List<Poi> nearby=new ArrayList<>();
        for(Poi p:input){
            if(p==null||p.name.isEmpty()||!eligible(origin,p.point,accuracy))continue;
            if(destination!=null&&RouteGeometry.distance(destination,p.point)<18)continue;
            nearby.add(p);
        }
        nearby.sort(Comparator.comparingDouble(p->RouteGeometry.distance(origin,p.point)));
        List<Poi> result=new ArrayList<>();
        for(Poi p:nearby){
            boolean duplicate=false;
            for(Poi old:result)if(RouteGeometry.distance(old.point,p.point)<12||old.name.equalsIgnoreCase(p.name)){duplicate=true;break;}
            if(!duplicate)result.add(p);
            if(result.size()>=MAX_POIS)break;
        }
        return Collections.unmodifiableList(result);
    }
    static int percent(double progress,double total,boolean confirmed){
        if(!Double.isFinite(progress)||!Double.isFinite(total)||total<=0)return 0;
        if(confirmed)return 100;
        return Math.min(99,(int)Math.floor(100*ArExperience.clamp(progress/total)));
    }
    static boolean checkpoint(double at,double manoeuvre,double progress){
        return Double.isFinite(at)&&Double.isFinite(manoeuvre)&&Double.isFinite(progress)&&manoeuvre-progress>0&&manoeuvre-progress<=28&&Math.abs(at-manoeuvre)<=3;
    }
}
