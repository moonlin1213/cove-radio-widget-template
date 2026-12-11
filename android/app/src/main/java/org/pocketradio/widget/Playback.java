package org.pocketradio.widget;

import android.app.*;
import android.content.*;
import android.content.res.AssetFileDescriptor;
import android.media.*;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;

public final class Playback extends Service {
    static Intent command(Context c,String action){return new Intent(c,Playback.class).setAction(action);}
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newFixedThreadPool(2);
    private Future<?> pending;
    private SharedPreferences p;
    private MediaPlayer player;
    private MediaSession session;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private boolean ready,playing,loading,hasFocus;
    private int slot,index,seq,restorePosition;
    private String title;
    private List<Feed.Track> queue=Collections.emptyList();
    private final Runnable retire=()->stopSelf();
    private final BroadcastReceiver unplugged=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){if(playing||loading)pause();}
    };
    @Override public void onCreate(){
        super.onCreate();p=getSharedPreferences("radio",0);
        slot=p.getInt("slot",0);index=p.getInt("index",0);title=p.getString("title","选择频道");
        audio=getSystemService(AudioManager.class);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs())
            .setOnAudioFocusChangeListener(change->{if(change<0 && (playing||loading))pause();},main).build();
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("radio","电台播放",NotificationManager.IMPORTANCE_LOW));
        session=new MediaSession(this,"Pocket Radio");
        session.setCallback(new MediaSession.Callback(){
            public void onPause(){pause();}
            public void onPlay(){startForegroundService(command(Playback.this,"play"));}
            public void onSkipToNext(){startForegroundService(command(Playback.this,"next"));}
            public void onSkipToPrevious(){startForegroundService(command(Playback.this,"previous"));}
            public void onStop(){pause();stopSelf();}
        });
        session.setActive(true);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(unplugged,new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(unplugged,new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    }
    private AudioAttributes attrs(){return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        main.removeCallbacks(retire);startForeground(17,notification());
        String a=intent==null?"":intent.getAction();
        if(a!=null && a.matches("dial[0-3]")) load(a.charAt(4)-'0',0,0);
        else if("toggle".equals(a)&&(playing||loading))pause();
        else if("play".equals(a)||"toggle".equals(a)){
            if(ready)startAudio();else load(slot,index,p.getInt("position",0));
        } else if("next".equals(a)||"previous".equals(a)){
            int dest=index+("next".equals(a)?1:-1);
            if(dest>=0 && dest<queue.size())prepare(dest,0);
            else if(queue.isEmpty() && dest>=0 && p.getBoolean("next".equals(a)?"next":"back",false))load(slot,dest,0);
            else if(!playing&&!loading)idle();
        } else pause();
        return START_NOT_STICKY;
    }
    private void load(int dial,int at,int pos){
        cancelLoad();releasePlayer();
        final int request=seq;
        slot=dial;index=at;queue=Collections.emptyList();loading=true;title="正在读取节目";publish();
        String address=p.getString("feed"+slot,"");
        pending=io.submit(()->{
            try {
                List<Feed.Track> tracks=Feed.load(address);
                main.post(()->{if(seq==request){queue=tracks;prepare(Math.max(0,Math.min(at,tracks.size()-1)),pos);}});
            } catch(Exception e){main.post(()->{if(seq==request)fail("请检查节目单");});}
        });
    }
    private void prepare(int at,int pos){
        releasePlayer();index=at;restorePosition=pos;Feed.Track track=queue.get(index);
        title=track.title;loading=true;publish();
        try {
            MediaPlayer current=new MediaPlayer();player=current;current.setAudioAttributes(attrs());
            current.setOnPreparedListener(m->{if(m==player){ready=true;loading=false;if(restorePosition>0)m.seekTo(restorePosition);
                startAudio();}});
            current.setOnCompletionListener(m->{if(m==player){
                if(index+1<queue.size())prepare(index+1,0);
                else {m.seekTo(0);playing=false;abandon();publish();idle();}
            }});
            current.setOnErrorListener((m,w,e)->{if(m==player)fail("音频无法播放");return true;});
            if(track.url.isEmpty()){
                try(AssetFileDescriptor fd=getAssets().openFd(track.title+".wav")){
                    current.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
                }
            } else current.setDataSource(track.url);
            current.prepareAsync();
        }catch(Exception e){fail("音频无法播放");}
    }
    private void startAudio(){
        try{
            if(!hasFocus)hasFocus=audio.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            if(!hasFocus){fail("暂时无法获得音频焦点");return;}
            player.start();playing=true;publish();
        }catch(RuntimeException e){fail("音频无法播放");}
    }
    private void pause(){
        if(loading){cancelLoad();releasePlayer();loading=false;if(queue.isEmpty())title="已暂停";}
        else if(ready && playing){player.pause();playing=false;}
        abandon();publish();idle();
    }
    private void fail(String message){cancelLoad();releasePlayer();loading=false;title=message;abandon();publish();idle();}
    private void cancelLoad(){seq++;if(pending!=null){pending.cancel(true);pending=null;}}
    private void abandon(){if(hasFocus){hasFocus=false;audio.abandonAudioFocusRequest(focus);}}
    private void idle(){stopForeground(STOP_FOREGROUND_REMOVE);main.removeCallbacks(retire);main.postDelayed(retire,60000);}
    private void releasePlayer(){ready=false;playing=false;if(player!=null){player.release();player=null;}}
    private void publish(){
        int pos=ready?player.getCurrentPosition():0;
        p.edit().putInt("slot",slot).putInt("index",index).putInt("position",pos).putString("title",title)
            .putBoolean("playing",playing).putBoolean("next",index+1<queue.size()).putBoolean("back",index>0).apply();
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST,p.getString("name"+slot,SettingsActivity.NAMES[slot])).build());
        session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|
            PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(loading?PlaybackState.STATE_BUFFERING:playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,pos,playing?1:0).build());
        if(playing||loading)getSystemService(NotificationManager.class).notify(17,notification());
        RadioWidget.refresh(this);
    }
    private Notification notification(){
        return new Notification.Builder(this,"radio").setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title).setContentText("Pocket Radio").setOnlyAlertOnce(true)
            .setContentIntent(RadioWidget.open(this)).setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()))
            .addAction(new Notification.Action.Builder(null,playing?"暂停":"播放",RadioWidget.control(this,"toggle")).build()).build();
    }
    @Override public void onDestroy(){
        cancelLoad();main.removeCallbacks(retire);io.shutdownNow();
        if(ready)p.edit().putInt("position",player.getCurrentPosition()).apply();
        releasePlayer();abandon();session.release();unregisterReceiver(unplugged);
        p.edit().putBoolean("playing",false).apply();RadioWidget.refresh(this);super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent){return null;}
}
