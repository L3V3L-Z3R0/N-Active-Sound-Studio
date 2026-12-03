package com.grandeur5w.activesound;
/** Finite AudioTrack-only recovery; never changes OEM source, system gain, or input ownership. */
final class PlaybackRecovery {
    private long window=-1;private int recent,total;
    boolean allow(long now){
        if(window<0||now-window>=10000){window=now;recent=0;}
        if(recent>=2||total>=4)return false;
        recent++;total++;return true;
    }
}
