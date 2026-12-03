package com.grandeur5w.activesound;
import android.os.SystemClock;

/** The clock is invoked by SignalState while its observation lock is held. */
final class SignalClock implements SignalState.Clock {
    static final SignalClock INSTANCE = new SignalClock();
    private SignalClock() {}
    public long nowNs() { return SystemClock.elapsedRealtimeNanos(); }
}
