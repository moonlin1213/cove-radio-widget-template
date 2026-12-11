package org.pocketradio.widget;

import android.appwidget.*;
import android.content.*;
import android.os.*;
import android.view.View;
import android.widget.FrameLayout;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class RadioTest {
    @Test public void settingsFeedAcceptsOnlyPlayableHttpsTracks() throws Exception {
        assertEquals("One", Feed.decode("[{\"title\":\"One\",\"url\":\"https://example.org/1.mp3\"}]").get(0).title);
        for (String invalid : new String[]{"[]","[{\"title\":\"x\",\"url\":\"http://example.org/x\"}]","[{\"title\":\"  \",\"url\":\"https://example.org/x\"}]"}) {
            try { Feed.decode(invalid); fail("Invalid feed accepted"); } catch(java.io.IOException expected) { }
        }
    }
    @Test public void widgetButtonsPlayPauseResumeSwitchAndSkip() throws Exception {
        var ins=InstrumentationRegistry.getInstrumentation();
        Context ctx=ins.getTargetContext();
        // A visible activity supplies the normal user-interaction context for starting playback.
        var activity=ins.startActivitySync(new Intent(ctx,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            assertNotNull(AppWidgetManager.getInstance(ctx).getInstalledProviders().stream()
                .filter(x->x.provider.equals(new ComponentName(ctx,RadioWidget.class))).findFirst().orElse(null));
            tap(ctx,R.id.dial0); waitFor(ctx,0,"Chime",true);
            tap(ctx,R.id.toggle); waitFor(ctx,0,"Chime",false);
            tap(ctx,R.id.toggle); waitFor(ctx,0,"Chime",true);
            tap(ctx,R.id.next); waitFor(ctx,0,"Moon",true);
            tap(ctx,R.id.previous); waitFor(ctx,0,"Chime",true);
            for(int i=1;i<=3;i++){tap(ctx,new int[]{0,R.id.dial1,R.id.dial2,R.id.dial3}[i]);waitFor(ctx,i,"Chime",true);}
            tap(ctx,R.id.toggle); waitFor(ctx,3,"Chime",false);
            tap(ctx,R.id.cabinet);
            ins.waitForIdleSync();
        } finally { ins.runOnMainSync(activity::finish);ctx.stopService(new Intent(ctx,Playback.class)); }
    }
    private void tap(Context ctx,int id){
        var ins=InstrumentationRegistry.getInstrumentation();
        ins.runOnMainSync(()->{
            View root=RadioWidget.views(ctx,330,154).apply(ctx,new FrameLayout(ctx));
            assertTrue("Widget control missing click binding", root.findViewById(id).performClick());
        });
    }
    private void waitFor(Context ctx,int slot,String title,boolean playing) throws Exception{
        var p=ctx.getSharedPreferences("radio",0);
        for(int i=0;i<120;i++){
            if(p.getInt("slot",-1)==slot && title.equals(p.getString("title","")) && p.getBoolean("playing",false)==playing)return;
            Thread.sleep(50);
        }
        fail("Expected slot "+slot+" "+title+" playing="+playing+", got "+p.getAll());
    }
}
