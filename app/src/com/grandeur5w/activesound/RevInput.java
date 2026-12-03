package com.grandeur5w.activesound;
/** Virtual audition only. Pedal leases expire independently of the persistent idle mode. */
final class RevInput {
 private static final double[] RATIOS={0,3.8,2.3,1.55,1.16,.9,.72};
 static final double IDLE_RPM=680,ACCELERATOR=.60;
 static final long HOLD_TIMEOUT_MS=2000;
 static final long MIN_GEAR_HOLD_MS=1800,UPSHIFT_MS=380,DOWNSHIFT_MS=320;
 boolean active,restoreLive,accelerating,braking,shifting,held,brakeHeld;long holdTimeouts,brakeTimeouts;long token,brakeToken,until=-1,brakeUntil=-1,lastStep,lastShift,shiftStarted,shiftDuration;
 double rpm,pedal,brake,shiftFrom,shiftTo;int gear=1,shiftCount;
 void enable(long now,double idle,boolean restore){cancel();active=true;restoreLive=restore;rpm=IDLE_RPM;gear=1;lastStep=lastShift=now;shiftCount=0;}
 void begin(long id,long now,double idle,boolean restore){enable(now,idle,restore);accelerate(id,now);}
 void accelerate(long id,long now){if(!active)return;token=id;held=true;until=now+HOLD_TIMEOUT_MS;}
 void hold(long id,long now){if(active&&held&&id==token)until=now+HOLD_TIMEOUT_MS;}
 void release(long id,long now){if(active&&id==token){held=false;until=-1;}}
 void brake(long id,long now){if(!active)return;brakeToken=id;brakeHeld=true;brakeUntil=now+HOLD_TIMEOUT_MS;}
 void holdBrake(long id,long now){if(active&&brakeHeld&&id==brakeToken)brakeUntil=now+HOLD_TIMEOUT_MS;}
 void releaseBrake(long id,long now){if(active&&id==brakeToken){brakeHeld=false;brakeUntil=-1;}}
 boolean step(long now,double idle,double max){
  if(!active)return false;idle=IDLE_RPM;double dt=Math.max(0,Math.min(.25,(now-lastStep)/1000.0));lastStep=now;
  if(until>=0&&now>until){until=-1;holdTimeouts++;}if(brakeUntil>=0&&now>brakeUntil){brakeUntil=-1;brakeTimeouts++;}
  braking=brakeUntil>=0;accelerating=until>=0&&!braking;
  pedal+=((accelerating?ACCELERATOR:0)-pedal)*(-Math.expm1(-dt/.08));pedal=Math.max(0,Math.min(ACCELERATOR,pedal));brake+=((braking?1:0)-brake)*(-Math.expm1(-dt/.06));
  if(!accelerating&&pedal<1e-7)pedal=0;if(!braking&&brake<1e-7)brake=0;
  double range=Math.max(500,max-idle),shiftAt=idle+range*.70,downAt=idle+range*(braking?.25:.18);
  if(shifting){double t=Math.max(0,Math.min(1,(now-shiftStarted)/(double)shiftDuration));rpm=shiftFrom+(shiftTo-shiftFrom)*t*t*(3-2*t);if(t>=1){shifting=false;lastShift=now;}return true;}
  if(accelerating)rpm+=range*.13*(pedal/.30)*(1-.07*(gear-1))*dt;else rpm-=range*(braking?.40:.12)*dt;
  rpm=Math.max(idle,Math.min(idle+range*.88,rpm));
  if(now-lastShift>=MIN_GEAR_HOLD_MS){
   if(accelerating&&rpm>=shiftAt&&gear<6){double old=RATIOS[gear++];startShift(now,Math.max(idle,rpm*RATIOS[gear]/old),UPSHIFT_MS);}
   else if(!accelerating&&rpm<=downAt&&gear>1){double old=RATIOS[gear--];startShift(now,Math.min(shiftAt,rpm*RATIOS[gear]/old),DOWNSHIFT_MS);}
  }return true;
 }
 private void startShift(long now,double target,long duration){shifting=true;shiftStarted=now;shiftDuration=duration;shiftFrom=rpm;shiftTo=target;shiftCount++;}
 void releasePedals(){held=brakeHeld=false;until=brakeUntil=-1;accelerating=braking=false;}
 void cancel(){active=false;restoreLive=false;shifting=false;releasePedals();pedal=brake=0;gear=1;}
}
