package com.habilabdillah.geoar;

/** UI-only tokens and geometry. No changes to position, route confidence or world anchors. */
final class CyberHud {
    static final int MINT=0xff52ffc0, WHITE=0xffeaf4f2, NAVY=0xff10151d, GRAPHITE=0xff242d38,
        STEEL=0xff8495a5, AMBER=0xffffcc66, AMBER_TEXT=0xffffd98a, DEEP_EMERALD=0xff147d65,
        ON_MINT=0xff0b1a16, CARD=0xa310151d, CARD_LINE=0x2eeaf4f2, SOFT=0x2652ffc0,
        DESTINATION=0xffff4f8b, DESTINATION_LIGHT=0xffffa3c2;
    static final String[] CARDINALS={"N","NE","E","SE","S","SW","W","NW"};
    private CyberHud(){}
    static int margin(float widthDp){return widthDp>=600?24:16;}
    static int distanceSize(float widthDp){return widthDp>=600?48:44;}
    static int miniSize(float widthDp,float availableDp){
        return (int)Math.max(0,Math.min(widthDp>=600?136:112,Math.min(widthDp*.32f,availableDp*.38f)));
    }
    static int scrimAlpha(float brightness){
        float l=Float.isFinite(brightness)?Math.max(0,Math.min(1,brightness)):.5f;
        return Math.round(130+90*l);
    }
    /** Hysteresis avoids flicker around slow walking. Without a speed reading the detailed view stays. */
    static boolean walking(boolean before,boolean hasSpeed,double metresPerSecond){
        if(!hasSpeed||!Double.isFinite(metresPerSecond))return false;
        return metresPerSecond>(before?.35:.8);
    }
    static double signedDegrees(double angle){
        double a=(angle+180)%360;return (a<0?a+360:a)-180;
    }
    static double tickOffset(double bearing,double heading){return signedDegrees(bearing-heading);}
    private static final String[] ARAH={"U","TL","T","TG","S","BD","B","BL"};
    /** Short Indonesian compass names for the HUD. */
    static String arah(int bearing){return ARAH[((bearing%360+360)%360)/45];}
    static String cardinal(int bearing){return CARDINALS[((bearing%360+360)%360)/45];}
}
