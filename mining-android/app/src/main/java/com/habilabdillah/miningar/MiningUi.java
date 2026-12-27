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
    final boolean light;
    final int background,panel,elevated,divider,text,secondary,accent,selected,accentInk,warning,grid,disabled;
    MiningUi(boolean light){
        this.light=light;
        background=light?0xffe8edf0:0xff0d1117;
        panel=light?0xfff7f9fa:0xff161e29;
        elevated=light?0xffe4eaef:0xff253344;
        divider=light?0xffcbd6de:0xff2a3745;
        text=light?0xff182a38:0xffe6edf3;
        secondary=light?0xff516575:0xffa4b3c1;
        accent=light?0xff006f88:0xff00d9ff;
        selected=light?0xffd3edf3:0xff123644;
        accentInk=light?Color.WHITE:0xff07222b;
        warning=light?0xff80500d:0xffffbd59;
        grid=light?0xffc5d0d9:0xff22303e;
        disabled=light?0xff697a86:0xff728394;
    }
    static int dp(Context c,float x){return Math.round(c.getResources().getDisplayMetrics().density*x);}
    GradientDrawable shape(Context c,int color,float radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));return d;}
    void button(Button v,boolean active,boolean primary,boolean flat){
        Context c=v.getContext();int bg=primary?accent:active?selected:flat?Color.TRANSPARENT:elevated;
        int ink=primary?accentInk:active?accent:text;
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(light?0x25006f88:0x30ffffff),shape(c,bg,8),shape(c,Color.WHITE,8)));
        v.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{disabled,ink}));
        v.setTypeface(Typeface.create(active||primary?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        v.setPadding(dp(c,6),0,dp(c,6),0);
        v.setAllCaps(false);v.setMinHeight(dp(c,48));v.setMinimumHeight(dp(c,48));v.setMinWidth(0);v.setMinimumWidth(0);
    }
    void nav(Button v,boolean active){button(v,active,false,true);v.setSelected(active);}
    static void hudButton(Button v,boolean primary){new MiningUi(false).button(v,false,primary,false);}
}
