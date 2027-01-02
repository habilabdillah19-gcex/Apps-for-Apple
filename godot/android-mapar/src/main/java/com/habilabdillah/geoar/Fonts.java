package com.habilabdillah.geoar;

import android.content.Context;
import android.graphics.Typeface;

/** Bundled fonts, loaded once per process. Quicksand for titles, Inter for reading text. */
final class Fonts {
    private static Typeface title,body,bold;
    private Fonts(){}
    static Typeface title(Context c){if(title==null)title=load(c,"Quicksand-Bold.ttf",Typeface.DEFAULT_BOLD);return title;}
    static Typeface body(Context c){if(body==null)body=load(c,"Inter-Regular.ttf",Typeface.DEFAULT);return body;}
    static Typeface bold(Context c){if(bold==null)bold=load(c,"Inter-Bold.ttf",Typeface.DEFAULT_BOLD);return bold;}
    private static Typeface load(Context c,String name,Typeface fallback){
        try{return Typeface.createFromAsset(c.getApplicationContext().getAssets(),"fonts/"+name);}
        catch(RuntimeException e){return fallback;}
    }
}
