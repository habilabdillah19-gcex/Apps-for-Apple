package com.habilabdillah.miningar;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.Button;

/** Mineral-neutral workspace; restrained khaki, clay and leaf accents. */
final class MiningUi {
    static final int KHAKI=0xfff0eddf,ORANGE=0xffda744c,LEAF=0xff659c40;
    final boolean light;
    final int background,panel,elevated,divider,text,secondary,accent,selected,accentInk,warning,grid,disabled,canvas;
    MiningUi(boolean light){
        this.light=light;
        background=light?0xfff6f7f4:0xff131715;
        panel=light?0xfffdfdfa:0xff1b211d;
        elevated=light?0xffeeefea:0xff282e29;
        divider=light?0xffe0e3db:0xff333d35;
        text=light?0xff202520:0xfff0f3ed;
        secondary=light?0xff606960:0xffa9b5aa;
        accent=light?0xffb34f2f:0xffffad86;
        selected=light?0xffe5eddc:0xff30452d;
        accentInk=light?Color.WHITE:0xff261a13;
        warning=light?0xff8d511c:0xffffce78;
        canvas=light?0xfff0eddf:0xff202720;
        grid=light?0xffdedbcc:0xff323c31;
        disabled=light?0xff9b9f98:0xff6c776c;
    }
    static int dp(Context c,float x){return Math.round(c.getResources().getDisplayMetrics().density*x);}
    GradientDrawable shape(Context c,int color,float radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));return d;}
    RippleDrawable touch(Context c,int color,float radius){return new RippleDrawable(ColorStateList.valueOf(light?0x150c2213:0x24ffffff),shape(c,color,radius),shape(c,Color.WHITE,radius));}
    MiningIcon icon(Context c,String kind,int sp,int color){return new MiningIcon(kind,dp(c,sp),color);}
    void button(Button v,boolean active,boolean primary,boolean flat){
        Context c=v.getContext();int bg=primary&&v.isEnabled()?accent:active?selected:flat?Color.TRANSPARENT:elevated;
        int ink=primary&&v.isEnabled()?accentInk:active?(light?0xff365d2d:0xffc5e89c):text;
        v.setBackground(touch(c,bg,16));v.setStateListAnimator(null);v.setElevation(0);
        v.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{disabled,ink}));
        v.setTypeface(Typeface.create(active||primary?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        v.setPadding(dp(c,5),0,dp(c,5),0);
        v.setAllCaps(false);v.setMinHeight(dp(c,48));v.setMinimumHeight(dp(c,48));v.setMinWidth(0);v.setMinimumWidth(0);
        for(Drawable d:v.getCompoundDrawablesRelative())if(d instanceof MiningIcon)((MiningIcon)d).color(v.isEnabled()?ink:disabled);
    }
    void nav(Button v,boolean active){button(v,active,false,true);v.setSelected(active);}
    static void hudButton(Button v,boolean primary){new MiningUi(false).button(v,false,primary,false);}
}
