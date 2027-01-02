package com.habilabdillah.geoar;
public final class MapPresentationChecks {
    static void check(boolean pass,String label){if(!pass)throw new AssertionError(label);}
    public static void main(String[] args){
        check(MapPresentation.next(1)==2&&MapPresentation.next(2)==0&&MapPresentation.next(0)==1,"cycle");
        check(MapPresentation.normalize(-4)==1,"default relief");
        check(MapPresentation.relief(1)&&MapPresentation.relief(2)&&!MapPresentation.relief(0),"relief mode");
        check(MapPresentation.buildings(2)&&!MapPresentation.buildings(1),"extrusions only in 3D");
        check(MapPresentation.pitch(0,50)==0&&MapPresentation.pitch(1,50)==0,"top-down modes");
        check(MapPresentation.pitch(2,0)==46&&MapPresentation.pitch(2,38)==38,"pitch preserves user gesture");
        System.out.println("Map presentation mode checks passed");
    }
}
