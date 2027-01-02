package com.habilabdillah.geoar;

import java.util.*;

/** Bounded, directed offline network. It follows only edges present in an explicit road pack.
 * Turn restrictions are represented as forbidden transitions between edge ids. */
final class RoadGraph {
    static final int FOOT=1,CAR=2,MAX_NODES=60000,MAX_EDGES=160000;
    static final class Edge {
        final int from,to,mode;final double seconds;final boolean toll,ferry;
        Edge(int f,int t,int mode,double seconds,boolean toll,boolean ferry){from=f;to=t;this.mode=mode;this.seconds=seconds;this.toll=toll;this.ferry=ferry;}
    }
    static final class Result {
        final List<RouteGeometry.Point> path;final double seconds,originGap,destGap;
        Result(List<RouteGeometry.Point> path,double seconds,double a,double b){this.path=path;this.seconds=seconds;originGap=a;destGap=b;}
    }
    final List<RouteGeometry.Point> nodes;final List<Edge> edges;
    private final List<List<Integer>> outgoing;
    private final Set<Long> forbidden;
    RoadGraph(List<RouteGeometry.Point> n,List<Edge> e,Set<Long> noTurns){
        if(n.size()<2||n.size()>MAX_NODES||e.isEmpty()||e.size()>MAX_EDGES||noTurns.size()>MAX_EDGES)throw new IllegalArgumentException("Pack bounds");
        nodes=Collections.unmodifiableList(new ArrayList<>(n));edges=Collections.unmodifiableList(new ArrayList<>(e));
        forbidden=new HashSet<>(noTurns);outgoing=new ArrayList<>(n.size());
        for(int i=0;i<n.size();i++)outgoing.add(new ArrayList<>());
        for(int i=0;i<e.size();i++){
            Edge x=e.get(i);
            if(x.from<0||x.to<0||x.from>=n.size()||x.to>=n.size()||x.from==x.to||x.mode<1||x.mode>3||!Double.isFinite(x.seconds)||x.seconds<=0||
                RouteGeometry.distance(n.get(x.from),n.get(x.to))<.05||RouteGeometry.distance(n.get(x.from),n.get(x.to))>20000)
                throw new IllegalArgumentException("Invalid directed edge");
            outgoing.get(x.from).add(i);
        }
        for(long k:forbidden){int a=(int)(k>>>32),b=(int)k;if(a<0||a>=e.size()||b<0||b>=e.size()||e.get(a).to!=e.get(b).from)throw new IllegalArgumentException("Invalid turn");}
    }
    static long transition(int a,int b){return ((long)a<<32)|(b&0xffffffffL);}
    private int nearest(RouteGeometry.Point p,int mode,boolean start,boolean avoidTolls,boolean avoidFerries){
        double best=50;int index=-1;boolean[] candidate=new boolean[nodes.size()];
        for(Edge e:edges)if(allowed(e,mode,avoidTolls,avoidFerries))candidate[start?e.from:e.to]=true;
        for(int i=0;i<nodes.size();i++)if(candidate[i]){double d=RouteGeometry.distance(p,nodes.get(i));if(d<best){best=d;index=i;}}
        return index;
    }
    private boolean allowed(Edge e,int mode,boolean avoidTolls,boolean avoidFerries){
        return (e.mode&mode)!=0&&(!avoidTolls||!e.toll)&&(!avoidFerries||!e.ferry);
    }
    private static final class QueueEntry implements Comparable<QueueEntry>{
        final int edge;final double cost;QueueEntry(int edge,double cost){this.edge=edge;this.cost=cost;}
        public int compareTo(QueueEntry o){return Double.compare(cost,o.cost);}
    }
    Result route(RouteGeometry.Point from,RouteGeometry.Point to,boolean walking,boolean avoidTolls,boolean avoidFerries){
        int mode=walking?FOOT:CAR,start=nearest(from,mode,true,avoidTolls,avoidFerries),goal=nearest(to,mode,false,avoidTolls,avoidFerries);
        if(start<0||goal<0||start==goal)throw new IllegalArgumentException("Tidak ada simpul yang cukup dekat pada paket");
        double[] cost=new double[edges.size()];Arrays.fill(cost,Double.POSITIVE_INFINITY);
        int[] parent=new int[edges.size()];Arrays.fill(parent,-2);
        PriorityQueue<QueueEntry> todo=new PriorityQueue<>();
        for(int e:outgoing.get(start)){Edge x=edges.get(e);if(allowed(x,mode,avoidTolls,avoidFerries)){cost[e]=x.seconds;parent[e]=-1;todo.add(new QueueEntry(e,cost[e]));}}
        int last=-1;
        while(!todo.isEmpty()){
            QueueEntry q=todo.remove();if(q.cost!=cost[q.edge])continue;
            Edge edge=edges.get(q.edge);
            if(edge.to==goal){last=q.edge;break;}
            for(int next:outgoing.get(edge.to)){
                Edge n=edges.get(next);if(!allowed(n,mode,avoidTolls,avoidFerries)||forbidden.contains(transition(q.edge,next)))continue;
                double score=q.cost+n.seconds;if(score<cost[next]){cost[next]=score;parent[next]=q.edge;todo.add(new QueueEntry(next,score));}
            }
        }
        if(last<0)throw new IllegalArgumentException("Tidak ada koneksi sesuai moda pada paket");
        List<RouteGeometry.Point> path=new ArrayList<>();for(int e=last;e>=0;e=parent[e]){path.add(nodes.get(edges.get(e).to));if(path.size()>50000)throw new IllegalArgumentException("Rute terlalu besar untuk satu segmen");}
        path.add(nodes.get(start));Collections.reverse(path);
        return new Result(path,cost[last],RouteGeometry.distance(from,nodes.get(start)),RouteGeometry.distance(to,nodes.get(goal)));
    }
}
