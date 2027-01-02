# 3D models for the AR view

`shapes.js` builds every mesh from code, `bake.js` writes `models.bin` and `sky.bin`, and the `.mat` files are the three materials. The output is committed in `app/src/main/assets/ar3d`, so a normal app build needs none of this.

Rebuild after a change (Node with Playwright and Chromium, plus `matc` from the Filament release that `app/build.gradle` uses):

    MATC=/path/to/filament/bin/matc ./build.sh

Preview on a computer with the same engine, materials and placement code as the app. The scenes come from `Ar3dPlanChecks`, the engine from the `filament-*-web.tgz` release of the same version:

    java -cp <classes> com.habilabdillah.geoar.Ar3dPlanChecks plan.json "0=0.614;1=0.364;..."
    node preview.js plan.json <folder with filament.js> <output folder> [background.png]

The second argument of the check is the glyph widths, in em. `models.bin` ends with them.
