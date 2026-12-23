package com.habilabdillah.geoar;
public final class CyberHudChecks {
    private static void check(boolean valid,String name){if(!valid)throw new AssertionError(name);}
    public static void main(String[] args){
        check(CyberHud.margin(360)==16&&CyberHud.margin(640)==24,"responsive margins");
        check(CyberHud.distanceSize(360)==44&&CyberHud.distanceSize(640)==48,"phone/tablet typography");
        check(CyberHud.miniSize(360,450)==112&&CyberHud.miniSize(640,700)==136,"proportionate mini map");
        check(CyberHud.miniSize(360,120)<78,"constrained viewport hides map");
        check(CyberHud.scrimAlpha(0)<CyberHud.scrimAlpha(1)&&CyberHud.scrimAlpha(1)<255,"adaptive fade");
        check(CyberHud.scrimAlpha(Float.NaN)==CyberHud.scrimAlpha(.5f),"invalid brightness fallback");
        check(CyberHud.tickOffset(0,355)==5&&CyberHud.tickOffset(355,0)==-5,"compass wraps north");
        check(CyberHud.cardinal(0).equals("N")&&CyberHud.cardinal(315).equals("NW"),"cardinal naming");
        check(CyberHud.arah(0).equals("U")&&CyberHud.arah(135).equals("TG")&&CyberHud.arah(-45).equals("BL"),"Indonesian compass names");
        check(CyberHud.MINT!=CyberHud.AMBER&&CyberHud.NAVY!=CyberHud.WHITE,"semantic contrast");
        check(!CyberHud.walking(false,false,3)&&!CyberHud.walking(false,true,.6)&&CyberHud.walking(true,true,.6)&&CyberHud.walking(false,true,1.2)&&!CyberHud.walking(true,true,.1),"walking view hysteresis");
        System.out.println("Cyber HUD layout, contrast and compass checks passed");
    }
}
