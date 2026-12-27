package com.habilabdillah.miningar;
import java.io.File;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.ImageView;
import android.view.ViewGroup;
public final class StudioActivity extends org.godotengine.godot.GodotActivity {
    private ImageView mirror;
    public String studioFile(){return new File(getCacheDir(),"studio.json").getAbsolutePath();}
    public String frameFile(){return new File(getCacheDir(),"studio-frame.png").getAbsolutePath();}
    // SwiftShader can render a valid Vulkan framebuffer yet fail presentation.
    // Display the actual Godot pixels; do not intercept gestures over the SurfaceView.
    public void presentSoftwareFrame(){
        File path=new File(frameFile());
        Bitmap bitmap=BitmapFactory.decodeFile(path.getAbsolutePath());
        if(!path.delete())path.deleteOnExit();
        if(bitmap==null)return;
        runOnUiThread(()->{
            if(isFinishing()||isDestroyed())return;
            if(mirror==null){
                mirror=new ImageView(this);
                mirror.setScaleType(ImageView.ScaleType.FIT_XY);
                mirror.setClickable(false);
                mirror.setFocusable(false);
                addContentView(mirror,new ViewGroup.LayoutParams(-1,-1));
            }
            mirror.setImageBitmap(bitmap);
            android.util.Log.i("Studio","MINING_SOFTWARE_FRAME "+bitmap.getWidth());
        });
    }
}
