package com.grandeur5w.activesound;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;

/** Single writer under LiveModel's monitor. Audio reads atomic fields at most twice,
 * validates one generation, and never waits, boxes values, or allocates a snapshot. */
final class AudioMotionState {
 private final int forwardGears;
 @Deprecated AudioMotionState() { this(GrandeurIgpeV039.FORWARD_GEARS); }
 AudioMotionState(int forwardGears) { this.forwardGears = forwardGears; }
 private final AtomicLongArray fields=new AtomicLongArray(13);
 private final AtomicReference<Double> speed=new AtomicReference<Double>(),brake=new AtomicReference<Double>();
 private volatile long sequence;
 static final class Reading {Double speedKph,brakeBar;int gear;long forwardEngagement,gearEpoch,atNs;}
 void publish(boolean stopped,boolean stream,Double s,Double b,long speedAt,long brakeAt,long selectorAt,long currentAt,long streamAt,long manualSince,long forwardSince,long engagement,long epoch,int selector,int current){
  sequence++;fields.set(0,stopped?1:0);fields.set(1,stream?1:0);fields.set(2,speedAt);fields.set(3,brakeAt);fields.set(4,selectorAt);fields.set(5,currentAt);fields.set(6,streamAt);fields.set(7,manualSince);fields.set(8,forwardSince);fields.set(9,engagement);fields.set(10,epoch);fields.set(11,selector);fields.set(12,current);speed.set(s);brake.set(b);sequence++;
 }
 private static boolean fresh(long at,long now){return at>=0&&now>=at&&now-at<LiveModel.DYNAMIC_TTL_NS;}
 boolean read(Reading out,long now){return read(out,now,null);}
 boolean read(Reading out,SignalState.Clock clock){return read(out,0,clock);}
 private boolean read(Reading out,long now,SignalState.Clock clock){
  for(int attempt=0;attempt<2;attempt++){
   long before=sequence;if((before&1)!=0)continue;
   boolean stopped=fields.get(0)!=0,stream=fields.get(1)!=0;long speedAt=fields.get(2),brakeAt=fields.get(3),selectorAt=fields.get(4),currentAt=fields.get(5),streamAt=fields.get(6),manualSince=fields.get(7),forwardSince=fields.get(8),engagement=fields.get(9),epoch=fields.get(10);int selector=(int)fields.get(11),current=(int)fields.get(12);Double s=speed.get(),b=brake.get();
   if(sequence!=before)continue;
   if(clock!=null)now=clock.nowNs();
   boolean wire=!stopped&&stream&&fresh(streamAt,now);int gear=0;
   if(wire&&fresh(selectorAt,now)){
    if(selector==7)gear=-1;
    else if((selector==5||selector==12)&&current>=1&&current<=forwardGears&&fresh(currentAt,now)&&currentAt>=(selector==5?forwardSince:manualSince))gear=current;
   }
   out.speedKph=!stopped&&fresh(speedAt,now)?s:null;out.brakeBar=wire&&fresh(brakeAt,now)?b:null;out.gear=gear;out.forwardEngagement=engagement;out.gearEpoch=epoch;out.atNs=now;return true;
  }
  return false;
 }
}
