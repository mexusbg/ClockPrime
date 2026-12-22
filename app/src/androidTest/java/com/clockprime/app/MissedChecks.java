package com.clockprime.app;

import android.app.Notification;
import android.app.NotificationManager;
import android.os.SystemClock;
import org.json.JSONObject;
import java.time.*;
import java.util.*;

/** Overdue alarms are reported instead of ringing late, a skipped snooze keeps the next ring, the stopwatch survives a reboot. */
final class MissedChecks {
    static String notice(SmokeTests t,int id){
        SystemClock.sleep(300);// The notification manager posts asynchronously.
        return Arrays.stream(t.context.getSystemService(NotificationManager.class).getActiveNotifications()).filter(n->n.getId()==MissedAlarm.id(id)).map(n->String.valueOf(n.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT))).findFirst().orElse(null);
    }
    static JSONObject due(SmokeTests t,ClockStore s,String name,long at){
        ZonedDateTime z=Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault());JSONObject a=t.testAlarm(s,"",name);
        ClockStore.put(a,"hour",z.getHour());ClockStore.put(a,"minute",z.getMinute());ClockStore.put(a,"enabled",true);ClockStore.put(a,"next",at);return a;
    }

    static void run(SmokeTests t){
        final int[] ids=new int[5];final int[] timer={0};
        final String[] stopwatch={null};final List<String> swKeys=List.of("swRunning","swStart","swTotal","swWall","laps");
        t.main(()->{ClockStore s=new ClockStore(t.context);JSONObject keep=new JSONObject();for(String k:swKeys)if(s.data.has(k))ClockStore.put(keep,k,s.data.opt(k));stopwatch[0]=keep.toString();});
        try{
            // The app was force-stopped: same boot, nothing armed, the ring time long gone.
            t.main(()->{
                ClockStore s=new ClockStore(t.context);long now=System.currentTimeMillis();
                JSONObject daily=due(t,s,"missed daily",now-2*3600000L),once=due(t,s,"missed once",now-2*3600000L),gone=due(t,s,"missed delete",now-2*3600000L),snoozed=due(t,s,"missed snooze",now-2*3600000L),recent=due(t,s,"missed recent",now-60000L);
                ClockStore.put(once,"days",0);ClockStore.put(gone,"days",0);ClockStore.put(gone,"autoDelete",true);ClockStore.put(snoozed,"snoozed",true);ClockStore.put(snoozed,"snoozeCount",2);
                int i=0;for(JSONObject a:new JSONObject[]{daily,once,gone,snoozed,recent})ids[i++]=a.optInt("id");
                JSONObject x=new JSONObject();timer[0]=s.id();ClockStore.put(x,"id",timer[0]);ClockStore.put(x,"name","ClockPrime QA missed timer");ClockStore.put(x,"duration",60000);ClockStore.put(x,"sound",false);ClockStore.put(x,"vibrate",false);ClockStore.put(x,"running",true);ClockStore.put(x,"endElapsed",SystemClock.elapsedRealtime()-3600000L);ClockStore.put(x,"endWall",now-3600000L);s.list("timers").put(x);
                s.markBootSeen();s.restore(false,false);
                t.check(daily.optLong("next")>now&&daily.optBoolean("enabled")&&daily.optBoolean("missed"),"An alarm found hours late moves to its next ring");
                t.check(!once.optBoolean("enabled")&&once.optLong("next")==0&&s.find("alarms",ids[2])==null,"A one-time alarm found hours late turns off, or is deleted if set so");
                t.check(snoozed.optLong("next")>now&&!snoozed.optBoolean("snoozed")&&snoozed.optInt("snoozeCount")==0,"A snooze found hours late ends");
                t.check(!x.optBoolean("running")&&x.optBoolean("missed")&&!x.optBoolean("ringing"),"A timer found long finished does not ring late");
                s.timerStart(x,60000);t.check(!x.optBoolean("missed"),"Starting a timer again clears its missed text");s.remove("timers",x);s.save(false);
            });
            // Android moves an alarm set in the past about 5 s ahead.
            long until=SystemClock.elapsedRealtime()+20000;while(!new ClockStore(t.context).find("alarms",ids[4]).optBoolean("ringing")&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(250);
            t.main(()->{ClockStore s=new ClockStore(t.context);JSONObject daily=s.find("alarms",ids[0]),recent=s.find("alarms",ids[4]);
                t.check(!daily.optBoolean("ringing")&&recent.optBoolean("ringing"),"Only the alarm that is a minute late still rings");
                s.dismiss("alarms",recent);s.save(false);s.refreshSound();});
            String text=notice(t,ids[0]);t.check(text!=null&&text.contains("missed daily"),"A missed alarm posts a notification: "+text);
            t.check(notice(t,ids[1])!=null&&notice(t,ids[2])!=null&&notice(t,ids[4])==null,"Every missed alarm is reported, one that rang is not");
            t.main(()->{MissedAlarm.clear(t.context,ids[0]);ClockStore s=new ClockStore(t.context);s.restore(false,false);});
            t.check(notice(t,ids[0])==null,"A missed alarm is reported once");

            // Rang without an answer until auto-silence.
            t.main(()->{ClockStore s=new ClockStore(t.context);ClockSettings settings=new ClockSettings(t.context);JSONObject a=s.find("alarms",ids[0]);long limit=settings.silenceMillis("alarms");if(limit==0){settings.put("alarm_silence",10);limit=600000;}
                ClockStore.put(a,"ringing",true);ClockStore.put(a,"ringStartedElapsed",SystemClock.elapsedRealtime()-limit-1000);RingPolicy.expire(s,settings,SystemClock.elapsedRealtime());s.save(false);});
            text=notice(t,ids[0]);t.check(text!=null&&text.contains("missed daily"),"An alarm that rang unanswered posts a notification: "+text);

            t.main(()->{
                // 23:55 alarm, snoozed to 00:05 the next day, then skipped.
                ClockStore s=new ClockStore(t.context);JSONObject a=s.find("alarms",ids[0]);ZoneId zone=ZoneId.systemDefault();LocalDate tomorrow=LocalDate.now().plusDays(1);
                ClockStore.put(a,"ringing",false);ClockStore.put(a,"hour",23);ClockStore.put(a,"minute",55);ClockStore.put(a,"days",127);ClockStore.put(a,"enabled",true);ClockStore.put(a,"snoozed",true);ClockStore.put(a,"next",tomorrow.atTime(0,5).atZone(zone).toInstant().toEpochMilli());
                s.skipOnce(a);LocalDateTime next=LocalDateTime.ofInstant(Instant.ofEpochMilli(a.optLong("next")),zone);
                t.check(next.equals(tomorrow.atTime(23,55))&&!a.optBoolean("snoozed"),"Skipping a snooze past midnight keeps the next evening's ring: "+next);
                ClockStore.put(a,"hour",0);ClockStore.put(a,"minute",1);ClockStore.put(a,"snoozed",true);ClockStore.put(a,"next",tomorrow.atTime(0,6).atZone(zone).toInstant().toEpochMilli());a.remove("skipDate");
                s.skipOnce(a);next=LocalDateTime.ofInstant(Instant.ofEpochMilli(a.optLong("next")),zone);
                t.check(next.equals(tomorrow.plusDays(1).atTime(0,1)),"Skipping a same-day snooze goes to the following day: "+next);
                s.remove("alarms",a);

                // Reboot: started 90 s ago by the wall clock, elapsed realtime restarted.
                long now=System.currentTimeMillis();ClockStore.put(s.data,"swRunning",true);ClockStore.put(s.data,"swTotal",10000);ClockStore.put(s.data,"swStart",SystemClock.elapsedRealtime()+5000000L);ClockStore.put(s.data,"swWall",now-90000L);
                s.restore(true,false);long time=s.stopwatchTime();
                t.check(s.data.optBoolean("swRunning")&&time>=99000&&time<130000,"A running stopwatch keeps counting across a reboot: "+time);
                ClockStore.put(s.data,"swWall",1);s.restore(false,true);t.check(Math.abs(System.currentTimeMillis()-s.data.optLong("swWall")-(s.stopwatchTime()-10000))<2000,"Changing the clock keeps the stopwatch's start in step");
                ClockStore.put(s.data,"swWall",System.currentTimeMillis()+3600000L);s.restore(true,false);t.check(!s.data.optBoolean("swRunning")&&s.data.optLong("swTotal")==10000,"With an unusable start time the stopwatch pauses at its last total");
            });
        }finally{
            t.main(()->{ClockStore s=new ClockStore(t.context);for(int id:ids){JSONObject a=s.find("alarms",id);if(a!=null)s.remove("alarms",a);MissedAlarm.clear(t.context,id);}JSONObject x=s.find("timers",timer[0]);if(x!=null)s.remove("timers",x);
                for(String k:swKeys)s.data.remove(k);if(stopwatch[0]!=null)try{JSONObject keep=new JSONObject(stopwatch[0]);for(Iterator<String> i=keep.keys();i.hasNext();){String k=i.next();ClockStore.put(s.data,k,keep.opt(k));}}catch(org.json.JSONException e){throw new AssertionError(e);}
                s.save(false);s.syncStopwatch();s.refreshSound();});
        }
    }
}
