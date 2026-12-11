package com.clockprime.app;

import android.app.AlertDialog;
import android.os.SystemClock;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Integration checks for editing and real touch gestures, including nested-scroll conflicts. */
final class DesignChecks {
    static void run(SmokeTests test){
        // The typed-hour checks below use the 24-hour wheel; 12-hour entry is covered by UxChecks.
        ClockSettings prefs=new ClockSettings(test.context);String hourFormat=prefs.text("hour_format",null);prefs.put("hour_format","24");
        MainActivity activity=test.openActivity();test.waitForIdleSync();SystemClock.sleep(350);
        try{
            test.main(()->{
                activity.tab="Alarms";activity.render();
                ClockStore store=activity.store;boolean wasFolded=store.collapsed("");
                JSONObject general=test.testAlarm(store,"","legacy group");general.remove("group");int generalId=general.optInt("id");
                store.collapse("",false);store.save(false);activity.render();
                LinearLayout header=activity.body.findViewWithTag("group-");
                test.check(header!=null&&activity.store.groups().get(0).isEmpty(),"General is the first alarm group");
                View heading=((LinearLayout)header.getChildAt(0)).getChildAt(0);
                View legacyCard=activity.alarmViews.get(generalId).card;
                test.check(legacyCard.getVisibility()==View.VISIBLE,"An alarm with no stored group appears in General");
                heading.performClick();activity.render();
                test.check(activity.alarmViews.get(generalId).card.getVisibility()==View.GONE,"General stays collapsed after a refresh");
                activity.groupActions("");View menu=activity.groupMenu.getWindow().getDecorView();
                test.check(menu.findViewWithTag("group-menu-add_alarm")!=null&&menu.findViewWithTag("group-menu-enable_all")!=null&&menu.findViewWithTag("group-menu-rename_group")==null&&menu.findViewWithTag("group-menu-delete_group")==null,"General offers alarm actions without rename or delete");
                activity.groupMenu.dismiss();
                ClockStore edited=new ClockStore(activity);
                ClockStore.put(edited.data,"alarms",new JSONArray().put(edited.find("alarms",generalId)));
                String generalLabel=edited.groupLabel(activity,"");
                edited.renameGroup("","ClockPrime QA renamed group");
                test.check(edited.groupLabel(activity,"").equals(generalLabel),"General keeps its name if a rename is attempted");
                edited.removeGroup("");
                test.check(edited.groups().get(0).isEmpty()&&edited.find("alarms",generalId)!=null&&edited.collapsed(""),"A group delete cannot remove General or its alarms");
                store=activity.store;store.remove("alarms",store.find("alarms",generalId));store.collapse("",wasFolded);store.save(false);activity.render();
                activity.alarmEditor(null,null);activity.editingName.setText("ClockPrime QA draft");activity.editingTime.wheels[0].setValue(7,false);activity.editingTime.wheels[1].setValue(23,false);
                activity.editingGroup.performClick();ListView choices=activity.editingGroup.choices.getListView();
                test.check(choices.getAdapter().getCount()>=2&&activity.groupLabel("").equals(choices.getItemAtPosition(0))&&choices.getCheckedItemPosition()==0,"New alarms default to General, the first choice in the picker");activity.editingGroup.choices.dismiss();activity.editingGroup.promptNew();activity.editingGroup.newName.setText("ClockPrime QA draft group");
            });test.waitForIdleSync();SystemClock.sleep(150);test.main(()->{
                activity.editingGroup.nameDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                test.check(activity.editingGroup.selected.equals("ClockPrime QA draft group")&&activity.editingTime.values()[1]==23&&activity.editingName.getText().toString().equals("ClockPrime QA draft"),"Creating a draft group preserves alarm name and time");
                test.check(!new ClockStore(activity).list("groups").toString().contains("ClockPrime QA draft group"),"New group remains uncommitted until alarm is saved");activity.alarmDialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
                test.check(!new ClockStore(activity).list("groups").toString().contains("ClockPrime QA draft group"),"Canceling alarm discards the draft group");
                activity.alarmEditor(null,null);activity.editingName.setText("ClockPrime QA inline group");activity.editingTime.wheels[0].setValue(7,false);activity.editingTime.wheels[1].setValue(23,false);activity.editingGroup.selectNew("ClockPrime QA saved group");
            });test.waitForIdleSync();SystemClock.sleep(150);test.main(()->{
                activity.alarmDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                ClockStore stored=new ClockStore(activity);JSONObject saved=null;for(JSONObject a:stored.objects("alarms"))if(a.optString("name").equals("ClockPrime QA inline group"))saved=a;
                test.check(saved!=null&&saved.optString("group").equals("ClockPrime QA saved group")&&saved.optInt("hour")==7&&saved.optInt("minute")==23&&saved.optBoolean("enabled"),"Save creates group and assigned alarm together");
                int id=saved.optInt("id");test.featureIds.add(id);activity.alarmEditor(activity.store.find("alarms",id),null);
            });test.waitForIdleSync();SystemClock.sleep(150);test.main(()->{
                int id=activity.store.objects("alarms").stream().filter(a->a.optString("name").equals("ClockPrime QA inline group")).findFirst().get().optInt("id");
                test.check(activity.editingGroup.selected.equals("ClockPrime QA saved group"),"Editing preselects the alarm's existing group");
                boolean duplicate=false;try{activity.editingGroup.selectNew("clockprime qa SAVED group");}catch(IllegalArgumentException e){duplicate=true;}test.check(duplicate,"Inline group creation rejects case-insensitive duplicates");
                TimeWheel hour=activity.editingTime.wheels[0];hour.beginEditing();hour.editor.setText("24");activity.alarmDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                test.check(activity.alarmDialog.isShowing()&&hour.editor.getError()==null&&hour.hint.getVisibility()==android.view.View.VISIBLE&&new ClockStore(activity).find("alarms",id).optInt("hour")==7,"Invalid typed hour keeps editor open without changing saved alarm");
                hour.editor.setText("23");hour.editor.onEditorAction(EditorInfo.IME_ACTION_DONE);test.check(hour.getValue()==23&&!hour.editing,"Keyboard Done commits typed hour and restores wheel");activity.alarmDialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
                ClockStore stored=new ClockStore(activity);stored.remove("alarms",stored.find("alarms",id));stored.save();activity.tab="Timers";activity.timerValue=new int[]{0,5,0};activity.render();
            });test.waitForIdleSync();SystemClock.sleep(500);
            final int[] scroll={0};final TimeWheel[] minute={null};
            test.main(()->{minute[0]=activity.timerInput.wheels[1];scroll[0]=activity.contentScroll.getScrollY();});
            drag(test,minute[0].surface,-1.2f,450);SystemClock.sleep(1100);test.waitForIdleSync();
            test.main(()->{
                int value=minute[0].getValue();test.check(value>5&&value<12,"Real finger drag advances minute wheel and snaps to a value");test.check(activity.contentScroll.getScrollY()==scroll[0],"Dragging a wheel does not scroll the surrounding page");
                minute[0].setValue(59,false);minute[0].surface.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,null);
            });SystemClock.sleep(350);
            test.main(()->{test.check(minute[0].getValue()==0,"Minute wheel wraps from 59 to 00 through accessibility action");minute[0].surface.performClick();});
            // Type only once the editor has focus; a slow emulator can take longer than a fixed pause.
            for(int i=0;i<30;i++){boolean[] ready={false};test.main(()->ready[0]=minute[0].editing&&minute[0].editor.hasFocus());if(ready[0])break;SystemClock.sleep(100);}SystemClock.sleep(200);test.sendStringSync("37");
            test.main(()->{minute[0].editor.onEditorAction(EditorInfo.IME_ACTION_DONE);test.check(activity.timerInput.values()[1]==37,"Tap-to-type accepts keyboard input in the minute wheel");
                TimeWheel original=activity.timerInput.wheels[1];activity.timerInput.set(new int[]{0,20,0});test.check(activity.timerInput.wheels[1]==original,"Preset animates existing wheels without rebuilding controls");test.check(activity.timerInput.values()[1]==20,"Immediate start after preset commits its target instead of an animation frame");
                activity.timerInput.wheels[0].setValue(99,false);activity.timerInput.wheels[0].surface.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,null);
            });SystemClock.sleep(350);
            test.main(()->{test.check(activity.timerInput.values()[0]==0,"Timer hour wheel wraps from 99 to 00");minute[0].setValue(20,false);});
            drag(test,minute[0].surface,-1.4f,100);SystemClock.sleep(1800);
            test.main(()->{test.check(!minute[0].surface.flinging&&Math.abs(minute[0].position-Math.round(minute[0].position))<.001,"Fast fling finishes on an aligned number");int value=minute[0].getValue();test.check(value>=0&&value<=59,"Fling remains inside minute range");});
        }finally{test.main(()->{if(activity.alarmDialog!=null)activity.alarmDialog.dismiss();activity.finish();if(hourFormat==null)prefs.prefs.edit().remove("hour_format").commit();else prefs.put("hour_format",hourFormat);});}
    }
    static void drag(SmokeTests test,View view,float rows,int duration){
        final float[] geometry=new float[3];test.main(()->{int[] location=new int[2];view.getLocationOnScreen(location);geometry[0]=location[0]+view.getWidth()/2f;geometry[1]=location[1]+view.getHeight()*.6f;geometry[2]=rows*58*view.getResources().getDisplayMetrics().density;});
        long start=SystemClock.uptimeMillis();send(test,start,start,MotionEvent.ACTION_DOWN,geometry[0],geometry[1]);
        for(int i=1;i<=12;i++){SystemClock.sleep(duration/12);send(test,start,SystemClock.uptimeMillis(),MotionEvent.ACTION_MOVE,geometry[0],geometry[1]+geometry[2]*i/12);}
        send(test,start,SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,geometry[0],geometry[1]+geometry[2]);
    }
    static void send(SmokeTests test,long start,long time,int action,float x,float y){MotionEvent event=MotionEvent.obtain(start,time,action,x,y,0);event.setSource(InputDevice.SOURCE_TOUCHSCREEN);test.sendPointerSync(event);event.recycle();}
}
