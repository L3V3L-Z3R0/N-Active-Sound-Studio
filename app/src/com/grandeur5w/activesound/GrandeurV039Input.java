package com.grandeur5w.activesound;

import android.os.IBinder;
import android.os.Parcel;
import android.os.SystemClock;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

/** Read-only V039 ICE inputs. Transport-specific getters, frames and feature checks live here. */
final class GrandeurV039Input extends VehicleInputSource {
    static final Factory FACTORY = new Factory("hscan-v039-ice", VehiclePlatforms.Powertrain.ICE,
            "measured", "measured") {
        @Override VehicleInputSource create(VehicleReader reader, VehiclePlatforms.Platform platform) {
            return new GrandeurV039Input(reader);
        }
    };
    private static final String SERVICE = "tm_hscan_service";
    private static final String DESCRIPTOR = "com.hkmc.telematics.hscan.tm_interface.ITM_HSCANService";
    // Binder calls cannot be interrupted. A process-wide auxiliary lease bounds any stuck speed reader to one.
    private static final AtomicBoolean RPM_LEASE=new AtomicBoolean();
    private static final AtomicBoolean SPEED_LEASE = new AtomicBoolean();
    private static final String BCM_SERVICE="com.hkmc.micom.bcm",BCM_DESCRIPTOR="com.hkmc.bcm.IBCMService";
    private final VehicleReader reader;
    private final SoundLog log;
    private final AtomicBoolean active;
    private final SignalState signals;
    private final LiveModel gearModel;
    private final android.content.Context context;

    private GrandeurV039Input(VehicleReader reader) {
        this.reader = reader;
        this.active = reader.active;
        this.signals = reader.signals;
        this.gearModel = reader.motion;
        this.context = reader.context;
        this.log = reader.log;
    }

    private volatile VerifiedGearConsumer gearConsumer;
    private volatile SocketCapture socket;
    private volatile Thread speedWorker,rpmWorker;
    private volatile long speedPolls,speedSuccess;private volatile String speedStatus="차속 수신 대기";
    static final long POLL_NS = 20000000L;
    private volatile long polls, successfulPolls, lastPollNs, maxPollNs;

    private static void inputPriority(){try{android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY);}catch(RuntimeException denied){/* Keep the ordinary priority if this build refuses it. */}}
    private boolean gearConfiguration() {try{java.util.Map<String,Object> conf=OemFeatureReadPlan.read(true);java.util.Map<?,?> gen=(java.util.Map<?,?>)conf.get("derived_gen3can"), features=(java.util.Map<?,?>)conf.get("oem_features");if(!"derived".equals(gen.get("status"))||!Integer.valueOf(0).equals(gen.get("value")))return false;for(String key:OemFeatureReadPlan.fixedFeatureKeys()){java.util.Map<?,?> v=(java.util.Map<?,?>)features.get(key);boolean expected=key.equals("com.hkmc.software.vcrm");if(!Boolean.TRUE.equals(v.get("ok"))||!Boolean.valueOf(expected).equals(v.get("value")))return false;if(key.contains("can_type.")&&context.getPackageManager().hasSystemFeature(key))return false;}return true;}catch(Exception e){return false;}}
    @Override void close() {
        Thread rpm = rpmWorker;
        if (rpm != null) rpm.interrupt();
        Thread speed = speedWorker;
        if (speed != null) speed.interrupt();
        SocketCapture capture = socket;
        if (capture != null) capture.close("sound_session_stopped");
    }

    @Override void read() throws Exception {
        inputPriority();
        HscanFrameDecoder decoder=HscanFrameDecoder.forBatches(new HscanFrameDecoder.BatchSink(){
            public void onBatch(int sender,int receiver,int type,int function,boolean fd,boolean complete,int count,byte[] bytes,int offset,long at){if(!active.get())return;signals.batch(sender,receiver,type,function,fd,complete,count,bytes,offset,at);VerifiedGearConsumer g=gearConsumer;if(g!=null)g.batch(sender,receiver,type,function,fd,complete,count,bytes,offset,at);}
        });
        try {
            if (!active.get()) return;
            if(gearConfiguration())gearConsumer=new VerifiedGearConsumer(gearModel);
            Class<?> serviceManager = Class.forName("android.os.ServiceManager");
            Method getter = serviceManager.getMethod("getService", String.class);
            Object result = getter.invoke(null, SERVICE);
            if (!(result instanceof IBinder)) throw new IllegalStateException("HSCAN service unavailable");
            IBinder binder = (IBinder) result;
            if (!DESCRIPTOR.equals(binder.getInterfaceDescriptor())) throw new IllegalStateException("HSCAN descriptor mismatch");
            SocketCapture capture = SocketCapture.borrowed(active); socket = capture;
            if (!capture.start()) throw new IllegalStateException("Input socket reader unavailable");
            startRpmReader(binder);startSpeedReader();
            reader.status = "RPM·페달 수신 대기";

            while (active.get() && !capture.stopped()) {
                SocketCapture.Chunk chunk;
                int drained = 0;
                while (active.get() && drained++ < SocketCapture.QUEUE_CAPACITY && (chunk = capture.poll()) != null) {
                    try{if (!decoder.feed(chunk.bytes,0,chunk.length,chunk.arrivalNs))throw new IllegalStateException("HSCAN input parse overflow");}finally{capture.release(chunk);}
                }
                reader.status=signals.audioReady(SignalClock.INSTANCE)?"실차 RPM·페달 수신":"RPM·페달 유효값 대기";
                Thread.sleep(5);
            }
        } finally {
            active.set(false); signals.close(); gearModel.stop();
            Thread rw=rpmWorker;if(rw!=null){rw.interrupt();try{rw.join(250);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}}
            Thread sw=speedWorker;if(sw!=null){sw.interrupt();try{sw.join(250);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}}
            SocketCapture s = socket;
            if (s != null) { s.close("reader_end"); s.awaitClosed(); s.discardPending(); log.event("socket_end", s.stats()); }
            decoder.gap();
        }
    }
    private void startRpmReader(final IBinder binder){
        if(!RPM_LEASE.compareAndSet(false,true))throw new IllegalStateException("이전 RPM 읽기 종료 대기");
        Thread t=new Thread(new Runnable(){public void run(){inputPriority();try{while(active.get()){
            long began=SystemClock.elapsedRealtimeNanos();if(signals.streamHealthy(SignalClock.INSTANCE)){
                polls++;double value=rpmCache(binder);long end=SystemClock.elapsedRealtimeNanos();lastPollNs=end-began;maxPollNs=Math.max(maxPollNs,lastPollNs);
                // Do not timestamp a delayed cache response as a new observation at its return.
                if(active.get()){if(lastPollNs>=0&&lastPollNs<=SignalState.MAX_AGE_NS){signals.rpm(value,began);successfulPolls++;}else signals.rpmFailed();}}
            long left=POLL_NS-(SystemClock.elapsedRealtimeNanos()-began);if(left>0)Thread.sleep(left/1000000L,(int)(left%1000000L));
        }}catch(InterruptedException ignored){Thread.currentThread().interrupt();}catch(Exception failure){reader.status="RPM 수신 중지: "+failure.getClass().getSimpleName();signals.rpmFailed();active.set(false);SocketCapture c=socket;if(c!=null)c.close("rpm_reader_error");log.text("reader_error",reader.status);}finally{RPM_LEASE.set(false);}}},"v039-rpm-cache");rpmWorker=t;
        try{t.start();}catch(RuntimeException failure){RPM_LEASE.set(false);throw failure;}
    }
    // Called by the service's 1Hz diagnostic sampler, never by the input/audio hot loops.
    JSONObject diagnostics(SignalState.Snapshot values) {
        JSONObject data = new JSONObject();
        try {
            data.put("rpm_cache", finiteOrNull(values.rpm)); data.put("pedal_percent", finiteOrNull(values.pedal));
            data.put("rpm_cache_poll_age_ms", values.rpmCachePollAgeMs);
            data.put("pedal_arrival_age_ms", values.pedalArrivalAgeMs); data.put("stream_arrival_age_ms", values.streamArrivalAgeMs);
            data.put("inputs_valid", values.inputsValid); data.put("ready", values.ready);
            data.put("polls", polls); data.put("successful_polls", successfulPolls);
            data.put("poll_interval_target_ms", POLL_NS / 1000000L);
            data.put("last_poll_duration_ns", lastPollNs); data.put("max_poll_duration_ns", maxPollNs);
            data.put("raw_rpm_candidate", finiteOrNull(values.rawRpmCandidate));
            data.put("raw_rpm_arrival_age_ms", values.rawRpmArrivalAgeMs);
            data.put("raw_rpm_interval_ms", finiteOrNull(values.rawRpmIntervalMs));
            data.put("raw_rpm_samples", values.rawRpmSamples); data.put("raw_rpm_minus_cache", finiteOrNull(values.rawMinusCache));
            data.put("sound_rpm_source", "verified_cache");data.put("inputDecoder","validated_borrowed_batch").put("rpmPollIsolated",true);
            LiveModel.Snapshot m=reader.motion(SystemClock.elapsedRealtimeNanos());
            data.put("speed_kph",m.speedKph==null?JSONObject.NULL:m.speedKph);data.put("speed_unit_raw",m.speedUnit);data.put("speed_age_ms",m.speedAgeMs);
            data.put("speed_raw",m.speedRaw==null?JSONObject.NULL:finiteOrNull(m.speedRaw));data.put("speed_unit_before",m.speedUnitBefore);data.put("speed_unit_after",m.speedUnitAfter);
            data.put("speed_source","BCM.getSpeed_KMHUnit");data.put("speed_polls",speedPolls);data.put("speed_successful_polls",speedSuccess);data.put("speed_status",speedStatus);
            data.put("brake_pressure_bar",m.brakeBar==null?JSONObject.NULL:m.brakeBar);data.put("brake_pressure_raw",m.brakeRaw);data.put("brake_pressure_flags",m.brakeFlags);data.put("brake_age_ms",m.brakeAgeMs);
            data.put("brake_reference_only",true);data.put("brake_physical_calibration_verified",false);
            data.put("gear_label",m.gear==null?JSONObject.NULL:m.gear);data.put("current_gear",m.currentGear==null?JSONObject.NULL:m.currentGear);data.put("gear_age_ms",m.gearAgeMs);
            data.put("forward_engagement",m.forwardEngagement);data.put("shift_in_progress",JSONObject.NULL);data.put("shift_progress_source",m.shiftProgressSource);
        } catch (Exception ignored) {}
        return data;
    }
    private void startSpeedReader(){
        if(!active.get())return;
        if(!SPEED_LEASE.compareAndSet(false,true)){speedStatus="이전 차속 읽기 종료 대기";return;}
        Thread t=new Thread(new Runnable(){public void run(){
            try{
                if(!active.get())return;
                Object service=Class.forName("android.os.ServiceManager").getMethod("getService",String.class).invoke(null,BCM_SERVICE);
                if(!(service instanceof IBinder))throw new IllegalStateException("BCM unavailable");
                IBinder binder=(IBinder)service;
                if(!BCM_DESCRIPTOR.equals(binder.getInterfaceDescriptor()))throw new IllegalStateException("BCM descriptor mismatch");
                while(active.get()){
                    long began=SystemClock.elapsedRealtimeNanos();speedPolls++;
                    try{
                        // Same whitelist, order and unit-stability guard as N1.0.27.
                        int before=(int)bcmRead(binder,46,false);double value=bcmRead(binder,47,true);int after=(int)bcmRead(binder,46,false);
                        long end=SystemClock.elapsedRealtimeNanos();
                        if(active.get()&&end>=began&&end-began<LiveModel.DYNAMIC_TTL_NS){gearModel.speed(value,before,after,end);speedSuccess++;speedStatus="차속 캐시 수신";}
                        else gearModel.speedFailed();
                    }catch(Exception e){gearModel.speedFailed();speedStatus="차속 미수신 · "+e.getClass().getSimpleName();if(!binder.isBinderAlive())break;}
                    long waitMs=50-(SystemClock.elapsedRealtimeNanos()-began)/1000000L;
                    if(waitMs>0)Thread.sleep(waitMs);
                }
            }catch(InterruptedException ignored){Thread.currentThread().interrupt();}
            catch(Exception e){speedStatus="차속 미수신 · "+e.getClass().getSimpleName();}
            finally{gearModel.speedFailed();SPEED_LEASE.set(false);}
        }},"active-sound-speed-cache");speedWorker=t;t.setDaemon(true);
        try{t.start();}catch(RuntimeException failure){SPEED_LEASE.set(false);speedStatus="차속 작업 시작 실패";}
    }
    private static double bcmRead(IBinder binder,int code,boolean floating)throws Exception{
        if(!((code==46&&!floating)||(code==47&&floating)))throw new IllegalArgumentException("BCM read not allowed");
        if(!binder.isBinderAlive())throw new IllegalStateException("BCM binder died");
        Parcel request=Parcel.obtain(),reply=Parcel.obtain();
        try{
            request.writeInterfaceToken(BCM_DESCRIPTOR);
            if(!binder.transact(code,request,reply,0))throw new IllegalStateException("BCM getter unhandled");
            reply.readException();if(reply.dataAvail()!=4)throw new IllegalStateException("BCM getter size");
            return floating?reply.readFloat():reply.readInt();
        }finally{request.recycle();reply.recycle();}
    }
    private static Object finiteOrNull(double value) { return Double.isNaN(value) || Double.isInfinite(value) ? JSONObject.NULL : value; }
    private static double rpmCache(IBinder binder) throws Exception {
        if (!binder.isBinderAlive()) throw new IllegalStateException("HSCAN binder died");
        Parcel request = Parcel.obtain(), reply = Parcel.obtain();
        try {
            request.writeInterfaceToken(DESCRIPTOR); request.writeInt(3); request.writeInt(0);
            if (!binder.transact(37, request, reply, 0)) throw new IllegalStateException("RPM cache transaction unhandled");
            reply.readException();
            if (reply.dataAvail() != 4) throw new IllegalStateException("RPM float reply size");
            float value = reply.readFloat();
            if (Float.isNaN(value) || Float.isInfinite(value) || value < 0 || value > 8000) throw new IllegalStateException("RPM cache outside range");
            return value;
        } finally { request.recycle(); reply.recycle(); }
    }
}
