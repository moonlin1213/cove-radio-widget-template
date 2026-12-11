package org.pocketradio.widget;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.os.*;
import android.util.SizeF;
import android.widget.RemoteViews;
import java.util.*;

public final class RadioWidget extends AppWidgetProvider {
    static PendingIntent open(Context c){return PendingIntent.getActivity(c,0,
        new Intent(c,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    static PendingIntent control(Context c,String action){return PendingIntent.getForegroundService(c,1,Playback.command(c,action),
        PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    static void refresh(Context c){
        var m=AppWidgetManager.getInstance(c);
        int[] ids=m.getAppWidgetIds(new ComponentName(c,RadioWidget.class));
        for(int id:ids) update(c,m,id,m.getAppWidgetOptions(id));
    }
    @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){for(int id:ids)update(c,m,id,m.getAppWidgetOptions(id));}
    @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,Bundle opts){update(c,m,id,opts);}
    private static void update(Context c,AppWidgetManager m,int id,Bundle opts){
        var p=c.getSharedPreferences("radio",0);
        android.graphics.Bitmap face=Face.draw(c,p,p.getInt("slot",0),p.getBoolean("playing",false));
        if(Build.VERSION.SDK_INT>=31){
            ArrayList<SizeF> sizes=opts.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
            if(sizes!=null && !sizes.isEmpty() && sizes.size()<=16){
                Map<SizeF,RemoteViews> layouts=new LinkedHashMap<>();
                for(SizeF s:sizes)layouts.put(s,views(c,Math.round(s.getWidth()),Math.round(s.getHeight()),face));
                m.updateAppWidget(id,new RemoteViews(layouts));return;
            }
        }
        int minW=opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,300),maxW=opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,minW);
        int minH=opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,130),maxH=opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,minH);
        m.updateAppWidget(id,new RemoteViews(views(c,maxW,minH,face),views(c,minW,maxH,face)));
    }
    static RemoteViews views(Context c,int w,int h){
        var p=c.getSharedPreferences("radio",0);
        return views(c,w,h,Face.draw(c,p,p.getInt("slot",0),p.getBoolean("playing",false)));
    }
    private static RemoteViews views(Context c,int w,int h,android.graphics.Bitmap bitmap){
        var p=c.getSharedPreferences("radio",0);boolean playing=p.getBoolean("playing",false);
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.radio);
        float scale=Math.min(w/798f,h/363f),d=c.getResources().getDisplayMetrics().density;
        int x=Math.max(0,Math.round((w-798*scale)*d/2)),y=Math.max(0,Math.round((h-363*scale)*d/2));
        v.setViewPadding(R.id.cabinet,x,y,x,y);v.setImageViewBitmap(R.id.face,bitmap);
        v.setContentDescription(R.id.face,p.getString("title","选择频道"));
        v.setOnClickPendingIntent(R.id.cabinet,open(c));
        int[] ids={R.id.previous,R.id.toggle,R.id.next,R.id.dial0,R.id.dial1,R.id.dial2,R.id.dial3};
        String[] actions={"previous","toggle","next","dial0","dial1","dial2","dial3"};
        for(int i=0;i<ids.length;i++){
            boolean enabled=i==0?p.getBoolean("back",false):i==2?p.getBoolean("next",false):true;
            v.setBoolean(ids[i],"setEnabled",enabled);
            v.setContentDescription(ids[i],i>=3?p.getString("name"+(i-3),SettingsActivity.NAMES[i-3]):
                i==0?"上一首":i==2?"下一首":playing?"暂停":"播放");
            v.setOnClickPendingIntent(ids[i],control(c,actions[i]));
        }
        return v;
    }
}
