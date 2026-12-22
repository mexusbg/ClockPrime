package com.clockprime.app;

import android.app.UiAutomation;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import org.json.*;
import java.util.*;

/** 0.13.6: the new-alarm template expires, groups reorder by dragging, the ring screen fits in landscape. */
final class ReorderChecks {
    static final String A="ClockPrime QA order A",B="ClockPrime QA order B";

    static String shell(UiAutomation ui,String command){
        try(java.io.InputStream in=new android.os.ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command))){return new String(in.readAllBytes()).trim();}catch(java.io.IOException e){return "";}
    }

    static void run(SmokeTests t){
        t.main(()->{
            ClockStore s=new ClockStore(t.context);long now=System.currentTimeMillis();JSONObject template=new JSONObject();ClockStore.put(template,"days",31);ClockStore.put(s.data,"alarmTemplate",template);
            ClockStore.put(s.data,"alarmTemplateAt",now-60_000L);boolean fresh=MainActivity.freshTemplate(s)!=null;
            ClockStore.put(s.data,"alarmTemplateAt",now-6*60_000L);boolean stale=MainActivity.freshTemplate(s)==null;
            s.data.remove("alarmTemplateAt");boolean legacy=MainActivity.freshTemplate(s)==null;
            t.check(fresh&&stale&&legacy,"A new alarm starts from the last one's settings only within 5 minutes");

            String off=ClockStore.groupCount(t.context,7,0),some=ClockStore.groupCount(t.context,7,2),none=ClockStore.groupCount(t.context,0,0);
            t.check(off.equals(t.context.getString(R.string.group_all_off,t.context.getResources().getQuantityString(R.plurals.alarm_count,7,7)))&&some.contains("2")&&none.equals(t.context.getResources().getQuantityString(R.plurals.alarm_count,0,0)),"A group with no alarm on says all off: "+off+" | "+some+" | "+none);
            Configuration bulgarian=new Configuration(t.context.getResources().getConfiguration());bulgarian.setLocale(new Locale("bg"));android.content.Context bg=t.context.createConfigurationContext(bulgarian);
            t.check(ClockStore.groupCount(bg,7,0).equals("7 аларми · няма включени")&&ClockStore.groupCount(bg,1,1).equals("1 аларма · 1 включена")&&ClockStore.groupCount(bg,7,1).equals("7 аларми · 1 включена")&&ClockStore.groupCount(bg,7,2).equals("7 аларми · 2 включени"),"Bulgarian group counts agree in number");

            ClockStore g=new ClockStore(t.context);List<String> before=g.groups();
            g.list("groups").put(A);g.list("groups").put(B);
            List<String> order=new ArrayList<>(g.groups());order.remove("");order.add("");g.orderGroups(order);
            t.check(g.groups().get(g.groups().size()-1).isEmpty()&&g.groups().indexOf(A)<g.groups().indexOf(B),"General can move below the named groups");
            g.renameGroup(B,B+" x");g.removeGroup(A);
            t.check(g.groups().get(g.groups().size()-1).isEmpty()&&g.groups().contains(B+" x")&&!g.groups().contains(A),"Rename and delete keep the custom order");
            g.orderGroups(before);g.removeGroup(B+" x");
            t.check(g.groups().equals(before),"Group order can be restored");
        });

        // Drag group B above group A on the Alarms tab.
        final List<String> saved=new ArrayList<>();
        t.main(()->{ClockStore s=new ClockStore(t.context);saved.addAll(s.groups());s.list("groups").put(A);s.list("groups").put(B);t.testAlarm(s,A,"order a");t.testAlarm(s,B,"order b");s.collapse(A,false);s.collapse(B,false);s.save(false);});
        MainActivity main=(MainActivity)t.startActivitySync(new Intent(t.context,MainActivity.class).putExtra("tab","Alarms").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));t.waitForIdleSync();
        try{
            t.main(()->{View hb=main.body.findViewWithTag("group-"+B);main.contentScroll.scrollTo(0,hb.getTop()-main.contentScroll.getHeight()/2);});t.waitForIdleSync();
            final float[] y={0};
            t.main(()->{View hb=main.body.findViewWithTag("group-"+B);y[0]=GroupDrag.layoutTop(hb)+hb.getHeight()/2f;main.groupDrag=new GroupDrag(main,hb,y[0]);});t.waitForIdleSync();SystemClock.sleep(300);t.waitForIdleSync();
            t.main(()->{View card=null;for(View v:main.groupExtras)if(v.getTag()!=null&&v.getTag().toString().startsWith("alarm-"))card=v;
                t.check(card!=null&&card.getVisibility()==View.GONE,"Alarms fold away while a group is dragged");
                View ha=main.body.findViewWithTag("group-"+A);float target=GroupDrag.layoutTop(ha)+2;long down=SystemClock.uptimeMillis();
                MotionEvent move=MotionEvent.obtain(down,down,MotionEvent.ACTION_MOVE,0,target,0);main.groupDrag.touch(move);move.recycle();
                // Release right away: waiting for idle could hang on a slow emulator if a frame callback is running.
                long now=SystemClock.uptimeMillis();MotionEvent up=MotionEvent.obtain(now,now,MotionEvent.ACTION_UP,0,0,0);main.groupDrag.touch(up);up.recycle();
                List<String> order=new ClockStore(t.context).groups();
                t.check(order.indexOf(B)>=0&&order.indexOf(B)<order.indexOf(A)&&main.groupDrag==null,"Dragging a group header above another saves the new order: "+order);
                View shown=null;for(View v:main.groupExtras)if(v.getTag()!=null&&v.getTag().toString().startsWith("alarm-"))shown=v;
                t.check(shown!=null&&shown.getVisibility()==View.VISIBLE&&main.groupHeaders.indexOf(main.body.findViewWithTag("group-"+B))<main.groupHeaders.indexOf(main.body.findViewWithTag("group-"+A)),"After the drop the groups unfold in their new order");});
        }finally{
            t.main(()->{main.finish();ClockStore s=new ClockStore(t.context);s.removeGroup(A);s.removeGroup(B);s.orderGroups(saved);s.save(false);});t.waitForIdleSync();
        }

        // Landscape: the ring screen puts the time beside the card, so Snooze and Dismiss stay fully on screen.
        final int[] alarm={0};
        t.main(()->{ClockStore s=new ClockStore(t.context);JSONObject a=t.testAlarm(s,"","landscape ring");alarm[0]=a.optInt("id");ClockStore.put(a,"days",0);ClockStore.put(a,"enabled",false);ClockStore.put(a,"next",0);ClockStore.put(a,"ringing",true);ClockStore.put(a,"ringStartedElapsed",SystemClock.elapsedRealtime());ClockStore.put(a,"sound",false);ClockStore.put(a,"vibrate",false);s.save(false);});
        // The launcher may be portrait-only, so the display turns once the ring screen is on top, which recreates it: catch the new instance.
        // UiAutomation.setRotation does not turn every emulator; the shell's wm command does. The user's setting is put back afterwards.
        final RingActivity[] latest={null};android.app.Application app=(android.app.Application)t.context.getApplicationContext();
        android.app.Application.ActivityLifecycleCallbacks watch=new android.app.Application.ActivityLifecycleCallbacks(){
            public void onActivityCreated(android.app.Activity a,android.os.Bundle b){if(a instanceof RingActivity)latest[0]=(RingActivity)a;}
            public void onActivityStarted(android.app.Activity a){}public void onActivityResumed(android.app.Activity a){}public void onActivityPaused(android.app.Activity a){}
            public void onActivityStopped(android.app.Activity a){}public void onActivitySaveInstanceState(android.app.Activity a,android.os.Bundle b){}public void onActivityDestroyed(android.app.Activity a){}};
        t.main(()->app.registerActivityLifecycleCallbacks(watch));
        android.app.Activity first=t.startActivitySync(new Intent(t.context,RingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));t.waitForIdleSync();
        UiAutomation ui=t.getUiAutomation();String rotation=shell(ui,"wm user-rotation");shell(ui,"wm user-rotation lock 1");
        for(int i=0;i<50;i++){RingActivity now=latest[0];if(now!=null&&now!=first&&now.getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE)break;SystemClock.sleep(200);}
        t.main(()->app.unregisterActivityLifecycleCallbacks(watch));t.waitForIdleSync();SystemClock.sleep(800);t.waitForIdleSync();
        final RingActivity ring=latest[0]!=null?latest[0]:(RingActivity)first;// Already landscape: no recreation.
        try{
            t.main(()->{ViewGroup card=(ViewGroup)ring.list.getChildAt(0);View actions=card.getChildAt(card.getChildCount()-1);Rect r=new Rect();
                boolean whole=actions.getGlobalVisibleRect(r)&&r.height()==actions.getHeight()&&r.width()==actions.getWidth();
                t.check(!ring.isDestroyed()&&ring.getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE&&whole,"Landscape ring screen shows Snooze and Dismiss in full ("+r+" of "+actions.getWidth()+"x"+actions.getHeight()+"; rotation was "+rotation+", recreated "+(ring!=first)+")");
                ring.act("alarms",alarm[0],false);
                t.check(!new ClockStore(t.context).find("alarms",alarm[0]).optBoolean("ringing"),"Dismiss works in landscape");});
        }finally{
            t.main(()->{if(!ring.isFinishing())ring.finish();if(!first.isFinishing())first.finish();ClockStore s=new ClockStore(t.context);JSONObject a=s.find("alarms",alarm[0]);if(a!=null)s.remove("alarms",a);s.save(false);s.refreshSound();});
            shell(ui,rotation.startsWith("free")?"wm user-rotation free":rotation.startsWith("lock")?"wm user-rotation "+rotation:"wm user-rotation free");SystemClock.sleep(1000);t.waitForIdleSync();
        }
    }
}
