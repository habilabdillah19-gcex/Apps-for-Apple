package com.habilabdillah.geoar;
import java.util.*;
public class JourneyChecks {
  static void check(boolean v){if(!v)throw new AssertionError();}
  static void rejected(Runnable r){try{r.run();throw new AssertionError("Expected rejection");}catch(IllegalArgumentException expected){}}
  public static void main(String[] args){
    List<RouteGeometry.Point> n=Arrays.asList(new RouteGeometry.Point(0,0),new RouteGeometry.Point(0,.001),new RouteGeometry.Point(0,.002),new RouteGeometry.Point(.001,.001));
    List<RoadGraph.Edge> e=Arrays.asList(new RoadGraph.Edge(0,1,3,10,false,false),new RoadGraph.Edge(1,2,3,10,true,false),new RoadGraph.Edge(1,3,3,20,false,false),new RoadGraph.Edge(3,2,3,20,false,false));
    RoadGraph g=new RoadGraph(n,e,Collections.emptySet());check(g.route(n.get(0),n.get(2),false,false,false).seconds==20);check(g.route(n.get(0),n.get(2),false,true,false).seconds==50);
    rejected(()->g.route(n.get(2),n.get(0),false,false,false));
    RoadGraph restricted=new RoadGraph(n,e,Collections.singleton(RoadGraph.transition(0,1)));check(restricted.route(n.get(0),n.get(2),true,false,false).seconds==50);
    double[] lengths=new double[50000];List<RouteGeometry.Point> sample=new ArrayList<>();
    for(int i=0;i<lengths.length;i++){lengths[i]=i*200.;sample.add(new RouteGeometry.Point(0,i*.001));}
    int[] w=JourneyMath.window(lengths,5000000,500,6500);check(w[1]-w[0]<50&&w[0]>24000);
    check(JourneyMath.overview(sample,6000).size()==6000);check(JourneyMath.duration(360000).equals("4 hari 4 jam"));
    check(JourneyMath.nextStep(lengths,new int[]{0,100,1000,49999},20000)==2);
    // A turn stays the next step until the traveller is at the corner itself, not 12 m before it.
    double[] street={0,20,52};int[] turns={0,1,2};
    check(JourneyMath.nextStep(street,turns,0)==1);check(JourneyMath.nextStep(street,turns,9)==1);check(JourneyMath.nextStep(street,turns,16)==1);
    check(JourneyMath.nextStep(street,turns,18)==2);check(JourneyMath.nextStep(street,turns,52)==2);
    JourneyMath.TripClock t=new JourneyMath.TripClock();check(t.elapsed(5000)==0);t.arrive(5000);check(t.elapsed(9000)==0);
    t.start(1000);check(t.elapsed(61000)==60000);t.arrive(61000);t.arrive(90000);check(t.elapsed(1200000)==60000);
    t.leave();check(t.elapsed(121000)==120000);t.start(200000);check(t.elapsed(201000)==1000);
    System.out.println("Journey / directed offline routing checks passed");
  }
}
