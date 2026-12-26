package com.habilabdillah.miningar;
import java.util.*;
/** Detect only near-horizontal segment elevations, not geological bench identities. */
final class DesignLevels {
    static final class Level {final double rl,length;final int count;Level(double rl,double length,int count){this.rl=rl;this.length=length;this.count=count;}}
    static List<Level> find(Design d,Set<String> layers){
        Map<Long,double[]> map=new HashMap<>();
        if(d!=null)for(Design.StringLine l:d.lines)if(layers.contains(l.layer))for(int i=0;i<l.segments();i++){
            Design.Vertex a=l.points.get(i),b=l.points.get((i+1)%l.points.size());if(!RlLabels.horizontal(a.z,b.z))continue;
            double len=Math.hypot(b.e-a.e,b.n-a.n);if(len<.001)continue;
            double[] stats=map.computeIfAbsent(Math.round((a.z+b.z)*50),key->new double[2]);stats[0]+=len;stats[1]++;
        }
        List<Level> r=new ArrayList<>();for(Map.Entry<Long,double[]> e:map.entrySet())r.add(new Level(e.getKey()/100d,e.getValue()[0],(int)e.getValue()[1]));
        r.sort(Comparator.comparingDouble((Level l)->-l.length).thenComparingDouble(l->l.rl));
        if(r.size()>60)r=new ArrayList<>(r.subList(0,60));r.sort(Comparator.comparingDouble((Level l)->-l.rl));return r;
    }
}
