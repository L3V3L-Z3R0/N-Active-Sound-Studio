package com.grandeur5w.activesound;
/** Values, source identity and freshness. No Android/OEM/IO in this class. */
public final class LiveModel {
    public static final long DYNAMIC_TTL_NS=1500000000L;
    public enum Selector {
        PARK(0), REVERSE(7), NEUTRAL(6), DRIVE(5), MANUAL(12), UNKNOWN(-1);
        private final int value;
        Selector(int value) { this.value = value; }
    }

    private final int actualForwardGears;
    private final int modeledForwardGears;
    private long gapAt = -1;
    private int virtualGear = -1;
    private long virtualGearAt = -1;

    /** Original V039 API. Vehicle sessions always supply their own verified gear range. */
    @Deprecated public LiveModel() { this(GrandeurIgpeV039.FORWARD_GEARS); }
    public LiveModel(int actualForwardGears) { this(actualForwardGears, 0); }

    LiveModel(int actualForwardGears, int modeledForwardGears) {
        if (actualForwardGears < 0 || actualForwardGears > 8 || modeledForwardGears < 0 || modeledForwardGears > 8) {
            throw new IllegalArgumentException("Invalid forward gear count");
        }
        this.actualForwardGears = actualForwardGears;
        this.modeledForwardGears = modeledForwardGears;
        audio = new AudioMotionState(modeledForwardGears > 0 ? modeledForwardGears : actualForwardGears);
    }

    private Double speed,rpm,outside;
    final AudioMotionState audio;
    private Double audioBrake;
    private void publishAudio() {
        boolean modeled = modeledForwardGears > 0;
        audio.publish(stopped, stream, speed, audioBrake, speedAt, chassisAt, selectorAt,
                modeled ? virtualGearAt : currentAt, streamAt, manualSince, forwardSince,
                forwardEngagement, gearObservationEpoch, selector, modeled ? virtualGear : current);
    }
    private int speedUnit=-1,speedUnitBefore=-1,speedUnitAfter=-1;private Double speedRaw;
    private Esp12Candidate chassis;private long chassisAt=-1;
    private long speedAt=-1,rpmAt=-1,temperatureAt=-1,readyAt=-1,selectorAt=-1,currentAt=-1,streamAt=-1,manualSince=-1,forwardSince=-1;
    private int selector=-1,current=-1;private long forwardEngagement,gearObservationEpoch;
    private boolean stream,temperatureTrusted,stopped;
    private String phase="차량 연결 확인 중";
    public static final class Snapshot {
        public final Double speed,rpm,outside;public final String gear,gearMode,status;public final boolean complete,streamLive;public final long temperatureAgeMs;
        public final Double speedKph,speedRaw,brakeBar;public final int speedUnit,speedUnitBefore,speedUnitAfter,brakeRaw,brakeFlags;
        public final Integer currentGear;public final int soundGear;public final long speedAgeMs,brakeAgeMs,gearAgeMs,forwardEngagement,gearObservationEpoch;
        // No independently verified TCU shift-progress signal exists in the reused N input contract.
        public final Boolean shiftInProgress=null;public final String shiftProgressSource="unavailable";
        public final boolean brakePhysicalCalibrationVerified=false,brakeReferenceOnly=true;
        Snapshot(Double s,Double r,Double t,String g,String m,String text,boolean all,boolean wire,long tempAge,int unit,Double rawSpeed,int unitBefore,int unitAfter,Esp12Candidate brake,Double brakePressure,Integer actual,int soundGear,long speedAge,long brakeAge,long gearAge,long engagement,long observationEpoch){speed=s;rpm=r;outside=t;gear=g;gearMode=m;status=text;complete=all;streamLive=wire;temperatureAgeMs=tempAge;speedKph=s;speedUnit=unit;speedRaw=rawSpeed;speedUnitBefore=unitBefore;speedUnitAfter=unitAfter;currentGear=actual;this.soundGear=soundGear;speedAgeMs=speedAge;brakeAgeMs=brakeAge;gearAgeMs=gearAge;forwardEngagement=engagement;gearObservationEpoch=observationEpoch;
            brakeRaw=brake==null?-1:brake.pressureRaw;brakeFlags=brake==null?-1:brake.pressureFlags();
            brakeBar=brakePressure;
        }
    }
    private static long age(long at,long now){return at>=0&&now>=at?(now-at)/1000000L:-1;}
    private static boolean finite(double x){return !Double.isNaN(x)&&!Double.isInfinite(x);}
    private static boolean fresh(long at,long now){return at>=0&&now>=at&&now-at<DYNAMIC_TTL_NS;}
    public synchronized void phase(String text){phase=text;}
    /** BCM getSpeed_KMHUnit is already km/h even when the display-unit getter is 1. */
    public synchronized void speed(Double value,int before,int after,long at){if(stopped||at<=gapAt)return;speedRaw=value;speedUnitBefore=before;speedUnitAfter=after;boolean unitGood=before==after&&(before==0||before==1);speed=unitGood&&value!=null&&finite(value)&&value>=0&&value<=300?value:null;speedUnit=unitGood?before:-1;speedAt=at;publishAudio();}
    /** The adapter already converted the vehicle's reported unit to km/h. */
    public synchronized void speedKph(double kph, long at) {
        if (stopped || at <= gapAt) return;
        speedRaw = null;
        speedUnit = speedUnitBefore = speedUnitAfter = -1;
        speed = finite(kph) && kph >= 0 && kph <= 300 ? Double.valueOf(kph) : null;
        speedAt = at;
        publishAudio();
    }
    /** Optional brake pressure, normalized to bar by a vehicle-specific decoder. */
    public synchronized void brakeBar(double bar, long at) {
        if (stopped || at <= gapAt) return;
        chassis = null;
        chassisAt = at;
        audioBrake = finite(bar) && bar >= 0 ? Double.valueOf(bar) : null;
        publishAudio();
    }
    public synchronized void speedFailed(){speed=null;speedRaw=null;speedUnit=speedUnitBefore=speedUnitAfter=-1;speedAt=-1;publishAudio();}
    public synchronized void chassis(Esp12Candidate value,long at){if(stopped||value==null||at<=gapAt)return;chassis=value;chassisAt=at;double pressure=value.pressureBar;if(value.pressureBoundary||value.pressureFlags()!=0)audioBrake=null;else if(audioBrake==null||audioBrake.doubleValue()!=pressure)audioBrake=pressure;publishAudio();}
    public synchronized void rpm(Double value,long at){if(stopped||at<=gapAt)return;rpm=value!=null&&finite(value)&&value>=0&&value<=8000?value:null;rpmAt=at;}
    public synchronized void stream(long at){if(stopped||at<=gapAt)return;stream=true;streamAt=at;publishAudio();}
    /** Invalidate the entire input transport and reject responses acquired before the gap. */
    public synchronized void streamClosed(long boundaryNs) {
        if (boundaryNs < 0) throw new IllegalArgumentException("Invalid input gap timestamp");
        if (stopped || boundaryNs <= gapAt) return;
        gapAt = boundaryNs;
        speed = speedRaw = rpm = null;
        speedUnit = speedUnitBefore = speedUnitAfter = -1;
        speedAt = rpmAt = -1;
        streamClosed();
    }
    public synchronized void streamClosed(){gearObservationEpoch++;chassis=null;chassisAt=-1;stream=false;selector=-1;current=-1;virtualGear=-1;virtualGearAt=-1;selectorAt=-1;currentAt=-1;manualSince=-1;forwardSince=-1;audioBrake=null;publishAudio();}
    public void selector(Selector value, long at) {
        selector(value == null ? -1 : value.value, at);
    }
    public synchronized void selector(int value,long at){
        if(stopped||at<=gapAt)return;
        // Audio transitions must not reuse a still-fresh gear from the preceding drive engagement.
        if((value==5||value==12)&&selector!=5&&selector!=12){forwardSince=at;forwardEngagement++;}
        if(value!=5&&value!=12)forwardSince=-1;
        if(value==12&&selector!=12)manualSince=at;
        if(value!=12)manualSince=-1;
        selector=value;selectorAt=at;publishAudio();
    }
    public synchronized void current(int value,long at){
        if(stopped||at<=gapAt)return;
        // Preserve invalid/discontinuous observations even if recovery arrives before the sound-control tick.
        if(modeledForwardGears == 0 && (value<1||value>actualForwardGears||currentAt>=0&&(at<currentAt||at-currentAt>=DYNAMIC_TTL_NS)))gearObservationEpoch++;
        current=value;currentAt=at;publishAudio();
    }
    /** Optional synthesis input, never published as a measured transmission gear. */
    public synchronized void modeledGear(int value, long at) {
        if (stopped || modeledForwardGears == 0 || at <= gapAt) return;
        if (value < 1 || value > modeledForwardGears ||
                (virtualGearAt >= 0 && (at < virtualGearAt || at - virtualGearAt >= DYNAMIC_TTL_NS))) {
            gearObservationEpoch++;
        }
        virtualGear = value;
        virtualGearAt = at;
        publishAudio();
    }

    public synchronized void temperatureReady(boolean trusted,long at){temperatureTrusted=trusted;readyAt=at;}
    public synchronized void temperature(float c,int state,long at){
        boolean valid=finite(c)&&c>-40&&c<=60&&state!=0&&state!=1&&state!=254&&state!=255;
        outside=valid?Double.valueOf(c):null;temperatureAt=at;
    }
    public synchronized void stop(){if(stopped)return;stopped=true;speed=null;rpm=null;outside=null;streamClosed();phase="연결 종료";}
    public synchronized Snapshot snapshot(long now){
        Double s=!stopped&&fresh(speedAt,now)?speed:null;
        Double r=!stopped&&fresh(rpmAt,now)?rpm:null;
        // DATC is a change/cache callback: readiness refresh does not invent a new temperature arrival.
        Double t=!stopped&&temperatureTrusted&&fresh(readyAt,now)&&temperatureAt>=0&&now>=temperatureAt?outside:null;
        boolean wire=!stopped&&stream&&fresh(streamAt,now);String g=null,mode="기어 확인 중";Integer actual=null;
        if(wire&&fresh(selectorAt,now))switch(selector){
            case 0:g="P";mode="주차";break;case 7:g="R";mode="후진";break;case 6:g="N";mode="중립";break;
            case 5:if(current>=1&&current<=actualForwardGears&&fresh(currentAt,now)&&currentAt>=forwardSince)actual=current;g=actual==null?"D":"D"+actual;mode="자동";break;
            case 12:mode="수동";if(current>=1&&current<=actualForwardGears&&fresh(currentAt,now)&&currentAt>=manualSince){actual=current;g=Integer.toString(current);}break;
            default:break;
        }
        int soundGear = actual == null ? 0 : actual;
        if (modeledForwardGears > 0) {
            boolean forward = selector == 5 || selector == 12;
            boolean usable = wire && fresh(selectorAt, now) && forward
                    && fresh(virtualGearAt, now) && virtualGearAt >= (selector == 5 ? forwardSince : manualSince);
            soundGear = usable && virtualGear >= 1 && virtualGear <= modeledForwardGears ? virtualGear : 0;
        }
        if ("R".equals(g)) soundGear = -1;
        boolean complete=s!=null&&r!=null&&t!=null&&g!=null;
        String status=stopped?"연결 종료":complete?"실차 수신 중":s!=null||r!=null?g==null?"기어 수신 확인 중":t==null?"외기온 수신 확인 중":"실차 수신 중":phase;
        return new Snapshot(s,r,t,g,mode,status,complete,wire,temperatureAt>=0&&now>=temperatureAt?(now-temperatureAt)/1000000L:-1,
            speedUnit,speedRaw,speedUnitBefore,speedUnitAfter,chassis,wire&&fresh(chassisAt,now)?audioBrake:null,actual,soundGear,age(speedAt,now),age(chassisAt,now),actual==null?-1:Math.max(age(currentAt,now),Math.max(age(selectorAt,now),age(streamAt,now))),forwardEngagement,gearObservationEpoch);
    }
}
