package com.habilabdillah.geoar;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;

/** List row that is dragged to the left to delete it. Screen readers get the same action by name. */
final class SwipeRow extends FrameLayout {
    private static final String DELETE="Hapus";
    private final View content;private final Runnable delete;private final int slop;private final float width;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final int surface,ink;private final RectF box=new RectF();
    private float downX,downY;private boolean dragging,gone;
    SwipeRow(Context c,View content,int surface,int ink,Typeface face,Runnable delete){
        super(c);this.content=content;this.delete=delete;this.surface=surface;this.ink=ink;
        float d=getResources().getDisplayMetrics().density;width=88*d;slop=ViewConfiguration.get(c).getScaledTouchSlop();
        paint.setTypeface(face);paint.setTextSize(13*getResources().getDisplayMetrics().scaledDensity);paint.setTextAlign(Paint.Align.CENTER);
        setWillNotDraw(false);addView(content,new LayoutParams(-1,-2));
        content.setAccessibilityDelegate(new AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View v,AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(v,info);info.addAction(new AccessibilityNodeInfo.AccessibilityAction(android.R.id.cut,DELETE));}
            @Override public boolean performAccessibilityAction(View v,int action,Bundle args){if(action==android.R.id.cut){finish();return true;}return super.performAccessibilityAction(v,action,args);}
        });
    }
    private void finish(){if(gone)return;gone=true;delete.run();}
    @Override protected void onDraw(Canvas c){
        float shift=-content.getTranslationX();if(shift<=0)return;
        float d=getResources().getDisplayMetrics().density;box.set(getWidth()-shift+4*d,2*d,getWidth(),getHeight()-2*d);if(box.width()<=0)return;
        paint.setColor(surface);c.drawRoundRect(box,18*d,18*d,paint);
        if(box.width()>56*d){paint.setColor(ink);c.drawText(DELETE,box.centerX(),box.centerY()-(paint.ascent()+paint.descent())/2,paint);}
    }
    private void shift(float x){content.setTranslationX(Math.min(0,x));invalidate();}
    @Override public boolean onInterceptTouchEvent(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN){downX=e.getRawX();downY=e.getRawY();dragging=false;}
        else if(e.getActionMasked()==MotionEvent.ACTION_MOVE&&!dragging){
            float dx=e.getRawX()-downX,dy=e.getRawY()-downY;
            if(dx<-slop&&Math.abs(dx)>1.5f*Math.abs(dy)){dragging=true;getParent().requestDisallowInterceptTouchEvent(true);}
        }
        return dragging;
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(!dragging)return super.onTouchEvent(e);
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_MOVE)shift(e.getRawX()-downX+slop);
        else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            dragging=false;boolean out=action==MotionEvent.ACTION_UP&&-content.getTranslationX()>Math.min(width,getWidth()*.4f);
            settle(out?-getWidth():0,out);
        }
        return true;
    }
    private void settle(float to,boolean remove){
        ValueAnimator a=ValueAnimator.ofFloat(content.getTranslationX(),to);a.setDuration(160);a.addUpdateListener(v->shift((float)v.getAnimatedValue()));
        if(remove)a.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator x){finish();}});
        a.start();
    }
}
