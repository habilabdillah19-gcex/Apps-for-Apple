package com.habilabdillah.miningar;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.Button;

/** UI tokens only. Geospatial layer colors remain independently configurable. */
final class MiningUi {
    static final int KHAKI=0xfff6edcf,ORANGE=0xffda744c,LEAF=0xff659c40;
    final boolean light;
    final int background,panel,elevated,divider,text,secondary,accent,selected,accentInk,warning,grid,disabled;
    MiningUi(boolean light){
        this.light=light;
        // Khaki is the workspace, clay-orange the action, leaf-green the spatial selection.
        background=light?0xfff6edcf:0xff171b16;
        panel=light?0xfffff9e7:0xff24291e;
        elevated=light?0xffeee3bf:0xff353d2d;
        divider=light?0xffd8c99d:0xff49513c;
        text=light?0xff262b1b:0xfffff5dc;
        secondary=light?0xff5c634a:0xffc0c4a6;
        accent=light?0xffa84725:0xffffa477;
        selected=light?0xffd8e8b9:0xff3b542e;
        accentInk=light?Color.WHITE:0xff2b190d;
        warning=light?0xff87551a:0xffffce78;
        grid=light?0xffddd1ac:0xff303b28;
        disabled=light?0xff89836e:0xff909580;
    }
    static int dp(Context c,float x){return Math.round(c.getResources().getDisplayMetrics().density*x);}
    GradientDrawable shape(Context c,int color,float radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));return d;}
    void button(Button v,boolean active,boolean primary,boolean flat){
        Context c=v.getContext();int bg=primary?accent:active?selected:flat?Color.TRANSPARENT:elevated;
        int ink=primary?accentInk:active?(light?0xff355e25:0xffc5e89c):text;
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(light?0x25a84725:0x30ffffff),shape(c,bg,8),shape(c,Color.WHITE,8)));
        v.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{disabled,ink}));
        v.setTypeface(Typeface.create(active||primary?"sans-serif-condensed-medium":"sans-serif-condensed",Typeface.NORMAL));
        v.setPadding(dp(c,6),0,dp(c,6),0);
        v.setAllCaps(false);v.setMinHeight(dp(c,48));v.setMinimumHeight(dp(c,48));v.setMinWidth(0);v.setMinimumWidth(0);
    }
    void nav(Button v,boolean active){button(v,active,false,true);v.setSelected(active);}
    static void hudButton(Button v,boolean primary){new MiningUi(false).button(v,false,primary,false);}
}
