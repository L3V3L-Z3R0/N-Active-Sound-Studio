package com.grandeur5w.activesound;

/** Applies already validated caches at 50Hz on the PCM owner. No Binder, decoder lock,
 * UI executor, new snapshot, or input extrapolation is involved here. */
final class AudioVehicleInput {
 interface Source {
  boolean enabled(LabMixer mixer);
  boolean values(SignalState.AudioValues out);
  boolean motion(AudioMotionState.Reading out,long now);
 }
 final Source source;final SignalState.Clock clock;
 final SignalState.AudioValues values=new SignalState.AudioValues();
 final AudioMotionState.Reading motion=new AudioMotionState.Reading();
 AudioVehicleInput(Source source,SignalState.Clock clock){this.source=source;this.clock=clock;}
 void apply(LabMixer mixer){
  if(!source.enabled(mixer)){mixer.audioVehicleAtNs=-1;mixer.audioForwardEpoch=mixer.audioGearEpoch=-1;return;}
  long now=clock.nowNs();if(mixer.audioVehicleAtNs>=0&&now>=mixer.audioVehicleAtNs&&now-mixer.audioVehicleAtNs<20000000L)return;
  if(!source.values(values))throw new IllegalStateException("차량 입력 단절 · 꺼짐");
  if(!source.motion(motion,now)){mixer.audioMotionContentions++;return;}
  now=Math.max(now,Math.max(values.observedAtNs,motion.atNs));
  if(mixer.audioForwardEpoch!=motion.forwardEngagement||mixer.audioGearEpoch!=motion.gearEpoch){mixer.gear=0;mixer.audioForwardEpoch=motion.forwardEngagement;mixer.audioGearEpoch=motion.gearEpoch;}
  double dt=mixer.audioVehicleAtNs<0||now<mixer.audioVehicleAtNs?.02:(now-mixer.audioVehicleAtNs)/1e9;
  mixer.motionNow(motion.speedKph,motion.brakeBar,true);
  mixer.stateNow(values.rpm,values.pedal/100,motion.gear,true,dt,1);
  mixer.audioVehicleAtNs=now;mixer.audioVehicleUpdates++;mixer.audioVehicleRpm=values.rpm;mixer.audioVehiclePedal=values.pedal;
  mixer.audioRpmAgeNs=Math.max(0,now-values.rpmAtNs);mixer.audioPedalAgeNs=Math.max(0,now-values.pedalAtNs);
 }
}
