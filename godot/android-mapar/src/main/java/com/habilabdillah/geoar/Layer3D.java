package com.habilabdillah.geoar;

import java.util.Map;

/** Draws what Ar3dPlan describes over the camera. GodotScene is the normal one; Scene3D takes over when Godot cannot run. */
interface Layer3D {
    /** Glyph widths for Ar3dPlan.words. Empty until the digits can be drawn. */
    Map<String,Float> advance();
    /** True once the first picture is on screen. Until then the caller keeps its flat drawing. */
    boolean ready();
    void start();
    /** Final. A new layer is made each time AR opens. */
    void close();
}
