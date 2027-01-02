package com.habilabdillah.geoar;

import java.util.*;
import org.godotengine.godot.Godot;
import org.godotengine.godot.plugin.*;

/** Engine singleton "MapAR" for GDScript. Methods run on Godot's thread, so they only touch volatile state or post to the main thread. */
public final class MapArPlugin extends GodotPlugin {
    static final String WALK="jalan_berubah",ARRIVED="sudah_tiba",CLOSED="perjalanan_ditutup";
    MapArPlugin(Godot godot){super(godot);}
    @Override public String getPluginName(){return "MapAR";}
    @Override public Set<SignalInfo> getPluginSignals(){
        return new HashSet<>(Arrays.asList(new SignalInfo(WALK,Boolean.class),new SignalInfo(ARRIVED),new SignalInfo(CLOSED)));
    }
    @Override public void onGodotMainLoopStarted(){GodotLink.mainLoop();}
    void tell(String signal,Object... values){emitSignal(signal,values);}
    /** Latest AR frame in the layout of GodotPacket. Empty while AR is closed. */
    @UsedByGodot public float[] bingkai(){float[] p=GodotLink.packet;GodotLink.takenAt=System.nanoTime();return p==null?new float[0]:p;}
    @UsedByGodot public String[] daftar_mesh(){return GodotPacket.MESHES.clone();}
    /** The first picture with objects of this AR layer is on screen. */
    @UsedByGodot public void gambar_siap(int layer){GodotLink.drew(layer);}
    @UsedByGodot public boolean sedang_navigasi(){return GodotLink.navigating;}
    /** Free space for a banner at the bottom of every screen of the app, in dp. */
    @UsedByGodot public void ruang_bawah(float dp){GodotLink.room(dp);}
}
