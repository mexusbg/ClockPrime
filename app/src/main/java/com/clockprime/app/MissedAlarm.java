package com.clockprime.app;

import android.app.*;
import android.content.Context;
import org.json.JSONObject;

/** Quiet notice for an alarm nobody heard: it never rang (phone off, app stopped) or rang until auto-silence ended it. */
final class MissedAlarm {
    static final String CHANNEL="missed_alarms";
    /** An overdue alarm or timer still rings within this time; later it is only reported. */
    static final long GRACE=5*60000L;
    static int id(int alarmId){return 0x20000000|alarmId;}

    /** The alarm due at {@code due} did not ring. */
    static void missed(ClockStore s,JSONObject a,long due){post(s,a,s.context.getString(R.string.missed_text,label(s.context,a,due)));}
    /** The alarm rang for {@code limit} ms without an answer and was silenced. */
    static void silenced(ClockStore s,JSONObject a,long rang,long limit){
        int minutes=(int)Math.max(1,limit/60000);Context c=s.context;
        post(s,a,c.getString(R.string.silenced_text,label(c,a,rang),c.getResources().getQuantityString(R.plurals.minutes_value,minutes,minutes)));
    }
    static void clear(Context c,int alarmId){c.getSystemService(NotificationManager.class).cancel(id(alarmId));}

    private static String label(Context c,JSONObject a,long at){String time=LocaleText.relative(c,at),name=a.optString("name","").trim();return name.isEmpty()?time:time+" · "+name;}
    private static void post(ClockStore s,JSONObject a,String text){
        Context c=s.context;NotificationManager nm=c.getSystemService(NotificationManager.class);nm.createNotificationChannel(RingService.quiet(CHANNEL,c.getString(R.string.missed_channel)));
        nm.notify(id(a.optInt("id")),new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_stat_notify).setContentTitle(c.getString(R.string.missed_title)).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setCategory(Notification.CATEGORY_REMINDER).setVisibility(Notification.VISIBILITY_PUBLIC).setAutoCancel(true).setContentIntent(s.open()).build());
        DebugLog.log(c,"missed","alarm "+a.optInt("id")+" "+text);
    }
}
