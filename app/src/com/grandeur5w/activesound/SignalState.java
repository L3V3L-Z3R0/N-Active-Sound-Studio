package com.grandeur5w.activesound;

/** Sensor observations. Times are local arrivals/cache polls, never CAN production times. */
public final class SignalState {
    public interface Clock { long nowNs(); }
    public static final long MAX_AGE_NS = 1500000000L;
    private double rpm = Double.NaN, pedal = Double.NaN;
    private long rpmPollAt = -1, pedalAt = -1, streamAt = -1;
    private double rawRpm = Double.NaN;
    private long rawRpmAt = -1, rawRpmIntervalNs = -1, rawRpmSamples;
    private boolean closed;
    private long gapAt = -1;
    private static final ReadyWindow NOT_READY = new ReadyWindow(1, 0,Double.NaN,Double.NaN,-1,-1);
    private volatile ReadyWindow audioWindow = NOT_READY;
    private static final class ReadyWindow {
        final long since, until,rpmAt,pedalAt;final double rpm,pedal;
        ReadyWindow(long a,long b,double r,double p,long ra,long pa){since=a;until=b;rpm=r;pedal=p;rpmAt=ra;pedalAt=pa;}
    }
    /** Audio thread never allocates a Snapshot or waits on the decoder's monitor. */
    public boolean audioReady(Clock clock) {
        ReadyWindow w=audioWindow;
        long now=clock.nowNs();
        return now>=w.since && now<=w.until;
    }
    public static final class AudioValues {public double rpm,pedal;public long rpmAtNs,pedalAtNs,observedAtNs;}
    /** Same validated readiness window as audioReady, now carrying its immutable values. */
    public boolean audioValues(AudioValues out,Clock clock){ReadyWindow w=audioWindow;long now=clock.nowNs();if(now<w.since||now>w.until)return false;out.rpm=w.rpm;out.pedal=w.pedal;out.rpmAtNs=w.rpmAt;out.pedalAtNs=w.pedalAt;out.observedAtNs=now;return true;}
    private void publishAudioWindow() {
        if (closed || !finite(rpm) || rpm<450 || rpm>8000 || !finite(pedal)
                || pedal<0 || pedal>100 || rpmPollAt<0 || pedalAt<0 || streamAt<0) {
            audioWindow=NOT_READY; return;
        }
        long oldest=Math.min(rpmPollAt,Math.min(pedalAt,streamAt));
        long newest=Math.max(rpmPollAt,Math.max(pedalAt,streamAt));
        long until=oldest>Long.MAX_VALUE-MAX_AGE_NS?Long.MAX_VALUE:oldest+MAX_AGE_NS;
        audioWindow=new ReadyWindow(newest,until,rpm,pedal,rpmPollAt,pedalAt);
    }

    /** Publish normalized drive inputs. Use arrival timestamps for the observations that
     * produced each value, including the oldest required input to a modeled RPM.
     * A fresh stream timestamp cannot extend an old RPM or pedal observation. */
    public synchronized void observeDrive(double soundRpm, long rpmAt, double pedalPercent,
                                          long pedalArrivalAt, long streamArrivalAt) {
        if (closed || beforeDisconnect(rpmAt) || beforeDisconnect(pedalArrivalAt) || beforeDisconnect(streamArrivalAt)
                || (streamArrivalAt >= 0 && streamArrivalAt < streamAt)) return;
        rpm = finite(soundRpm) && soundRpm >= 0 && soundRpm <= 8000 ? soundRpm : Double.NaN;
        pedal = finite(pedalPercent) && pedalPercent >= 0 && pedalPercent <= 100
                ? pedalPercent : Double.NaN;
        rpmPollAt = rpmAt;
        pedalAt = pedalArrivalAt;
        streamAt = streamArrivalAt;
        publishAudioWindow();
    }

    private boolean beforeDisconnect(long at) { return at >= 0 && at <= gapAt; }

    public synchronized void rpm(double value, long cachePollNs) {
        if (closed || cachePollNs <= gapAt) return;
        rpm = finite(value) && value >= 0 && value <= 8000 ? value : Double.NaN;
        rpmPollAt = cachePollNs;
        publishAudioWindow();
    }
    public synchronized void rpmFailed() { rpm = Double.NaN; rpmPollAt = -1; audioWindow=NOT_READY; }
    public synchronized void frame(HscanFrameDecoder.Frame frame) {
        if (closed || frame.completedArrivalNs <= gapAt || frame.sender != 0x0b || frame.receiver != 0x8e || frame.type != 1
                || frame.function != 0x8bc7 || frame.canFdHypothesis || !frame.completeBatch) return;
        streamAt = frame.completedArrivalNs;
        for(HscanFrameDecoder.Record record:frame.records){byte[] p=record.payloadBytes();record(record.micomFunction,p,0,p.length,frame.completedArrivalNs);}
        publishAudioWindow();
    }
    /** Only complete, checksum-validated V039 batches enter from the borrowed decoder. */
    public synchronized void batch(int sender,int receiver,int type,int function,boolean fd,boolean complete,int count,byte[] bytes,int offset,long at){
        if(closed||at<=gapAt||sender!=0x0b||receiver!=0x8e||type!=1||function!=0x8bc7||fd||!complete)return;
        streamAt=at;int p=offset+3;for(int n=0;n<count;n++){int fn=bytes[p++]&255,length=bytes[p++]&255;record(fn,bytes,p,length,at);p+=length;}publishAudioWindow();
    }
    private void record(int fn,byte[] bytes,int offset,int length,long at){
        if(length!=8)return;
        if(fn==RpmFrameCandidate.FUNCTION){rawRpmSamples++;int raw=((bytes[offset+3]&255)<<8)|(bytes[offset+2]&255);
            if(raw==65535||raw>32000||at<0||rawRpmAt>=0&&at<rawRpmAt)clearRawRpm();
            else{rawRpmIntervalNs=rawRpmAt>=0?at-rawRpmAt:-1;rawRpm=raw*.25;rawRpmAt=at;}}
        if(fn==PedalThrottleCandidate.PEDAL_FUNCTION){int raw=bytes[offset+6]&255;pedal=raw==255?Double.NaN:(float)(raw*.3906d);pedalAt=at;}
    }
    public synchronized boolean streamHealthy(Clock clock){return !closed&&fresh(streamAt,clock.nowNs());}
    public synchronized void streamClosed(long boundaryNs) {
        if (boundaryNs < 0) throw new IllegalArgumentException("Invalid input gap timestamp");
        if (closed || boundaryNs <= gapAt) return;
        gapAt = boundaryNs;
        clearObservations();
    }
    public synchronized void close() {
        closed = true;
        clearObservations();
    }
    private void clearObservations() {
        rpmFailed(); pedal = Double.NaN; pedalAt = streamAt = -1;
        clearRawRpm(); rawRpmSamples = 0;
    }
    private void clearRawRpm() { rawRpm = Double.NaN; rawRpmAt = rawRpmIntervalNs = -1; }
    /** Read time under the same monitor as sensor values, avoiding a newer observation
     * being mistaken for a future timestamp when the consumer was briefly preempted. */
    public synchronized Snapshot snapshot(Clock clock) {
        if (clock == null) throw new IllegalArgumentException("clock");
        return snapshot(clock.nowNs());
    }
    public synchronized Snapshot snapshot(long now) {
        boolean wire = !closed && fresh(streamAt, now);
        double r = !closed && fresh(rpmPollAt, now) ? rpm : Double.NaN;
        double p = wire && fresh(pedalAt, now) ? pedal : Double.NaN;
        boolean shadowFresh = wire && fresh(rawRpmAt, now) && finite(rawRpm);
        return new Snapshot(r, p, wire, age(rpmPollAt, now), age(pedalAt, now), age(streamAt, now),
                shadowFresh ? rawRpm : Double.NaN, age(rawRpmAt, now),
                shadowFresh && rawRpmIntervalNs >= 0 ? rawRpmIntervalNs / 1000000.0 : Double.NaN, rawRpmSamples);
    }
    private static boolean fresh(long at, long now) { return at >= 0 && now >= at && now - at <= MAX_AGE_NS; }
    private static long age(long at, long now) { return at < 0 || now < at ? -1 : (now - at) / 1000000; }
    private static boolean finite(double value) { return !Double.isNaN(value) && !Double.isInfinite(value); }

    public static final class Snapshot {
        public final double rpm, pedal;
        public final boolean streamHealthy, inputsValid, ready;
        public final long rpmCachePollAgeMs, pedalArrivalAgeMs, streamArrivalAgeMs;
        /** Diagnostics only: these fields never replace rpm or affect ready/inputsValid. */
        public final double rawRpmCandidate, rawRpmIntervalMs, rawMinusCache;
        public final long rawRpmArrivalAgeMs, rawRpmSamples;
        Snapshot(double r, double p, boolean wire, long ra, long pa, long sa) {
            this(r, p, wire, ra, pa, sa, Double.NaN, -1, Double.NaN, 0);
        }
        Snapshot(double r, double p, boolean wire, long ra, long pa, long sa,
                 double raw, long rawAge, double rawInterval, long samples) {
            rpm = r; pedal = p; streamHealthy = wire;
            rpmCachePollAgeMs = ra; pedalArrivalAgeMs = pa; streamArrivalAgeMs = sa;
            inputsValid = wire && finite(r) && finite(p) && r >= 0 && r <= 8000 && p >= 0 && p <= 100;
            ready = inputsValid && rpm >= 450;
            boolean rawValid = wire && finite(raw) && raw >= 0 && raw <= 8000
                    && rawAge >= 0 && rawAge <= MAX_AGE_NS / 1000000L;
            rawRpmCandidate = rawValid ? raw : Double.NaN;
            rawRpmArrivalAgeMs = rawAge;
            rawRpmIntervalMs = rawValid && finite(rawInterval) && rawInterval >= 0 ? rawInterval : Double.NaN;
            rawRpmSamples = Math.max(0, samples);
            rawMinusCache = rawValid && finite(r) && r >= 0 && r <= 8000 && ra >= 0 && ra <= MAX_AGE_NS / 1000000L
                    ? raw - r : Double.NaN;
        }
    }
}
