package com.clockprime.app;

import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Hold a group header, then drag it. While dragging, every group's alarms fold away so only the headers move;
 * the header follows the finger, neighbours slide past it, the list scrolls near its edges, and the order is saved on release.
 */
final class GroupDrag implements ViewTreeObserver.OnPreDrawListener {
    final MainActivity m;final View dragged;final List<View> headers;final Map<View,Float> moved=new HashMap<>();
    final ViewTreeObserver observer;final Drawable background;final float grab;float lastY;int speed;boolean settled,active=true;
    // Stops at either end of the list, so no frame callback keeps running while nothing can move; the next finger move restarts it.
    final Runnable scroller=new Runnable(){public void run(){if(!active||speed==0)return;if(!m.contentScroll.canScrollVertically(speed)){speed=0;return;}m.contentScroll.scrollBy(0,speed);reorder();m.contentScroll.postOnAnimation(this);}};

    GroupDrag(MainActivity m,View header,float rawY){
        this.m=m;dragged=header;headers=new ArrayList<>(m.groupHeaders);lastY=rawY;
        grab=rawY-layoutTop(header);
        m.contentScroll.requestDisallowInterceptTouchEvent(true);
        for(View v:m.groupExtras)v.setVisibility(View.GONE);
        background=header.getBackground();android.graphics.drawable.GradientDrawable lifted=m.bg(m.CARD,16);lifted.setStroke(m.dp(1),m.LINE);header.setBackground(lifted);
        header.setElevation(m.dp(8));header.setScaleX(1.02f);header.setScaleY(1.02f);
        observer=header.getViewTreeObserver();observer.addOnPreDrawListener(this);
    }

    /** Screen y of a view's layout slot, ignoring its translation. */
    static float layoutTop(View v){int[] at=new int[2];v.getLocationOnScreen(at);return at[1]-v.getTranslationY();}

    @Override public boolean onPreDraw(){
        if(!active)return true;
        // First frame after the alarms folded away: scroll so the header's new slot sits under the finger.
        if(!settled){settled=true;int delta=Math.round(layoutTop(dragged)-(lastY-grab));if(delta!=0)m.contentScroll.scrollBy(0,delta);}
        dragged.setTranslationY(lastY-grab-layoutTop(dragged));
        for(Map.Entry<View,Float> e:moved.entrySet()){View v=e.getKey();v.setTranslationY(e.getValue()-layoutTop(v));v.animate().translationY(0).setDuration(150).start();}
        moved.clear();return true;
    }

    /** Returns true while this drag owns the touch stream. */
    boolean touch(MotionEvent e){
        if(!active)return false;
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_MOVE:lastY=e.getRawY();dragged.setTranslationY(lastY-grab-layoutTop(dragged));reorder();edgeScroll();return true;
            case MotionEvent.ACTION_UP:finish(true);return true;
            case MotionEvent.ACTION_CANCEL:finish(true);return true;
            default:return true;
        }
    }

    /** Swaps the dragged header with a neighbour once its middle passes the neighbour's middle. */
    void reorder(){
        float middle=lastY-grab+dragged.getHeight()/2f;int i=headers.indexOf(dragged);
        if(i>0){View prev=headers.get(i-1);if(middle<layoutTop(prev)+prev.getHeight()/2f){swap(prev,i-1,i);return;}}
        if(i<headers.size()-1){View next=headers.get(i+1);if(middle>layoutTop(next)+next.getHeight()/2f)swap(next,i+1,i);}
    }
    void swap(View other,int from,int to){
        moved.put(other,layoutTop(other)+other.getTranslationY());other.animate().cancel();
        android.widget.LinearLayout body=m.body;body.removeView(other);int at=body.indexOfChild(dragged);body.addView(other,from<to?at+1:at);
        headers.set(to,other);headers.set(from,dragged);
        dragged.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }
    void edgeScroll(){
        int[] at=new int[2];m.contentScroll.getLocationOnScreen(at);int edge=m.dp(56),top=at[1],bottom=top+m.contentScroll.getHeight();
        int next=lastY<top+edge?-m.dp(8):lastY>bottom-edge?m.dp(8):0;
        if(next!=0&&!m.contentScroll.canScrollVertically(next))next=0;boolean start=speed==0&&next!=0;speed=next;if(start)m.contentScroll.postOnAnimation(scroller);
    }

    /** Saves the new order (if any) and rebuilds the list, which unfolds the groups again. */
    void finish(boolean save){
        if(!active)return;active=false;speed=0;m.contentScroll.removeCallbacks(scroller);
        if(observer.isAlive())observer.removeOnPreDrawListener(this);else dragged.getViewTreeObserver().removeOnPreDrawListener(this);
        if(m.groupDrag==this)m.groupDrag=null;
        if(!save){dragged.setBackground(background);return;}
        List<String> order=new ArrayList<>();for(View h:headers)order.add(((String)h.getTag()).substring("group-".length()));
        if(order.equals(m.store.groups()))m.render();else{m.store.orderGroups(order);m.commit();}
    }
}
