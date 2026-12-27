package com.habilabdillah.miningar;
import java.io.File;
public final class StudioActivity extends org.godotengine.godot.GodotActivity {
    public String studioFile(){return new File(getCacheDir(),"studio.json").getAbsolutePath();}
}
