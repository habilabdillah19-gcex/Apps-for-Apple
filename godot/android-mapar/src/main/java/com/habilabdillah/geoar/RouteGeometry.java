package com.habilabdillah.geoar;

import java.util.ArrayList;
import java.util.List;

final class RouteGeometry {
    static final class Point {
        final double lat, lon;
        Point(double lat, double lon) {
            if (!Double.isFinite(lat) || !Double.isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180)
                throw new IllegalArgumentException("Invalid coordinates");
            this.lat = lat; this.lon = lon;
        }
    }
    static List<Point> decode(String encoded) {
        List<Point> result = new ArrayList<>();
        long lat = 0, lon = 0;
        int[] pos = {0};
        while (pos[0] < encoded.length()) {
            lat += part(encoded, pos);
            lon += part(encoded, pos);
            if(result.size()>=50000)throw new IllegalArgumentException("Too many points; split journey");
            result.add(new Point(lat / 1e6, lon / 1e6));
        }
        if (result.size() < 2) throw new IllegalArgumentException("Route has too few points");
        return result;
    }
    private static long part(String s, int[] pos) {
        long value = 0;
        for (int shift = 0; shift <= 30; shift += 5) {
            if (pos[0] >= s.length()) throw new IllegalArgumentException("Truncated polyline");
            int b = s.charAt(pos[0]++) - 63;
            if (b < 0 || b > 63) throw new IllegalArgumentException("Invalid polyline");
            value |= (long)(b & 31) << shift;
            if (b < 32) return (value & 1) == 0 ? value >> 1 : ~(value >> 1);
        }
        throw new IllegalArgumentException("Invalid polyline");
    }
    private static double dx(Point a, Point b) {
        double delta = b.lon - a.lon;
        if (delta > 180) delta -= 360;
        if (delta < -180) delta += 360;
        return delta * 111195 * Math.cos(Math.toRadians((a.lat + b.lat) / 2));
    }
    static double distance(Point a, Point b) {
        return Math.hypot(dx(a,b), (b.lat-a.lat)*111195);
    }
    static double[] cumulative(List<Point> path) {
        double[] lengths = new double[path.size()];
        for (int i=1;i<path.size();i++) lengths[i] = lengths[i-1] + distance(path.get(i-1),path.get(i));
        return lengths;
    }
    static final class Match {
        final double meters, offRoute;
        /** Matched point before the no-going-back rule; may lie behind the previous progress. */
        final double raw;
        Match(double meters, double offRoute, double raw) { this.meters=meters; this.offRoute=offRoute; this.raw=raw; }
    }
    static int lowerBound(double[] a,double value){int l=0,h=a.length;while(l<h){int m=(l+h)>>>1;if(a[m]<value)l=m+1;else h=m;}return l;}
    static Match match(List<Point> path, double[] lengths, Point p, double previous, double advanceLimit) {
        double best = Double.POSITIVE_INFINITY, bestScore=Double.POSITIVE_INFINITY, at = previous;
        int lo=Math.max(0,lowerBound(lengths,previous-70)-1);
        for (int i=lo;i+1<path.size()&&lengths[i]<=previous+advanceLimit;i++) {
            if (lengths[i+1] < previous-70) continue;
            Point a=path.get(i), b=path.get(i+1);
            double x=dx(a,b), y=(b.lat-a.lat)*111195;
            double px=dx(a,p), py=(p.lat-a.lat)*111195;
            double d=x*x+y*y;
            double t=d==0?0:Math.max(0,Math.min(1,(px*x+py*y)/d));
            double away=Math.hypot(px-t*x,py-t*y);
            double meters=lengths[i]+t*(lengths[i+1]-lengths[i]);
            if (meters > previous+advanceLimit || meters < previous-70) continue;
            // When geometries overlap, favor continuity instead of jumping to a later branch.
            double score=away+Math.max(0,meters-previous)*.018+Math.max(0,previous-meters)*.03;
            if (score < bestScore) { bestScore=score;best=away; at=meters; }
        }
        return new Match(Math.max(previous, at),best,at);
    }
}
