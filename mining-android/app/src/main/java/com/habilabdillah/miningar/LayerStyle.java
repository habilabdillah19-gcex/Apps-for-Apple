package com.habilabdillah.miningar;
import java.util.*;
/** Color is an explicit user style, never inferred geological classification. */
final class LayerStyle {
    static final int[] PALETTE={0xff52ffc0,0xff6cbdfd,0xffffce74,0xffcbabff,0xfffe8fa9,0xffe7ef8c,0xff16d9e8,0xffff9950,0xfff0f5f8,0xff94a5b5,0xff00d9ff,0xffffbd59,0xffda744c,0xff659c40,0xffd2b779};
    static final String[] NAMES={"Hijau mint","Biru","Kuning amber","Ungu","Merah muda","Lime","Cyan","Oranye","Putih","Abu-abu","Spatial cyan","Amber desain","Jingga clay","Hijau daun","Khaki"};
    static int color(String layer,Map<String,Integer> overrides){
        Integer c=overrides.get(layer);return c!=null?c:PALETTE[Math.floorMod(layer.hashCode(),6)];
    }
    static boolean valid(int c){for(int p:PALETTE)if(p==c)return true;return false;}
}
