package com.habilabdillah.geoar;

/** Map presentation only; it never alters route geometry or AR geolocation. */
final class MapPresentation {
    static final int FLAT=0, RELIEF=1, BUILDINGS=2;
    static final double BUILDING_MIN_ZOOM=14.5, DEFAULT_PITCH=46;
    static int normalize(int mode){return mode>=0&&mode<=2?mode:RELIEF;}
    static int next(int mode){return (normalize(mode)+1)%3;}
    static String label(int mode){return normalize(mode)==FLAT?"2D":normalize(mode)==RELIEF?"Relief":"3D";}
    static boolean relief(int mode){return normalize(mode)!=FLAT;}
    static boolean buildings(int mode){return normalize(mode)==BUILDINGS;}
    static double pitch(int mode,double current){
        return buildings(mode)?(current>=10&&current<=60?current:DEFAULT_PITCH):0;
    }
}
