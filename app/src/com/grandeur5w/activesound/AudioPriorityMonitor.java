package com.grandeur5w.activesound;

import android.os.SystemClock;
import java.io.IOException;

/** Read-only Binder polling lives off the PCM thread. Missing/stale/error data holds only our output until polling recovers. */
final class AudioPriorityMonitor implements Runnable {
    interface Source { int mode() throws Exception; int priority() throws Exception; }
    interface Clock { long now(); }
    static final long MAX_AGE_MS=2500;
    static final int UNKNOWN=3;
    static final class State {
        final int priority; final long modeAt,priorityAt;
        State(int p,long m,long q){priority=p;modeAt=m;priorityAt=q;}
    }
    final Source source;final Clock clock;final boolean oem;
    volatile boolean active=true,finished;
    volatile State state;volatile String fault;
    volatile long polls,maxReadMs,maxPriorityMs;
    private long nextPriorityPoll,priorityAt=-1;private int priority;private Thread thread;
    AudioPriorityMonitor(Source s,boolean o){this(s,o,new Clock(){public long now(){return SystemClock.elapsedRealtime();}});}
    AudioPriorityMonitor(Source s,boolean o,Clock c){source=s;oem=o;clock=c;}
    void start(){thread=new Thread(this,"asd-audio-policy");thread.start();}
    void close(){active=false;if(thread!=null)thread.interrupt();}
    void await(){try{if(thread!=null)thread.join(1500);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
    State requireFresh(long now)throws IOException {
        String error=fault;if(error!=null)throw new IOException(error);
        State value=state;if(value==null)return null;
        if(now-value.modeAt>MAX_AGE_MS||now-value.priorityAt>MAX_AGE_MS)
            throw new IOException("오디오 상태 확인 지연 · 재확인 중");
        return value;
    }
    void poll()throws Exception {
        long began=clock.now();
        if(source.mode()!=0){
            // Android mode is sufficient to hold playback. Recheck the OEM stack when it clears.
            priorityAt=-1;
            polls++;maxReadMs=Math.max(maxReadMs,clock.now()-began);
            state=new State(VehicleAudioRoute.CRITICAL,began,began);
            return;
        }
        if(!oem){priorityAt=began;priority=VehicleAudioRoute.NONE;}
        else if(priorityAt<0||began>=nextPriorityPoll){
            long at=clock.now();int next=source.priority();maxPriorityMs=Math.max(maxPriorityMs,clock.now()-at);
            priorityAt=at;priority=next;nextPriorityPoll=clock.now()+500;
        }
        polls++;maxReadMs=Math.max(maxReadMs,clock.now()-began);
        // A slow Binder reply does not make the older observation fresh again.
        state=new State(priority,began,priorityAt);
    }
    public void run(){
        try{android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT);
            while(active){
                try{poll();fault=null;}
                catch(InterruptedException e){if(!active)break;fault="오디오 상태 재확인 중";priorityAt=-1;}
                catch(Exception e){fault="오디오 상태 재확인 · "+e.getClass().getSimpleName();priorityAt=-1;}
                if(active)try{Thread.sleep(100);}catch(InterruptedException e){if(!active)break;}
            }
        }finally{finished=true;}
    }
}
