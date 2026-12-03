package com.grandeur5w.activesound;

/** Preallocated ordered handoff. Producers share this monitor; the PCM consumer never takes it.
 * A volatile publication/reclamation pair protects each reusable slot. No input/gear event is
 * silently overwritten. Capacity exhaustion is explicit and ends only the app's own output. */
final class RenderCommands {
 static final int STATE=1,MOTION=2,RESET_GEAR=3,RESTART=4,SETTINGS=5,CONTROLS=6;
 static final class Slot {
  int kind,gear;long enqueuedNs;boolean flag;double rpm,pedal,dt,gain;Double speed,pressure;Object value;
 }
 final Slot[] slots=new Slot[256];
 volatile long published,consumed,overruns,maxPending,maxApplyNs,maxAgeNs;
 volatile Thread owner;
 RenderCommands(){for(int i=0;i<slots.length;i++)slots[i]=new Slot();}
 // Called only while holding the producer monitor. A slot is published after all fields are set.
 Slot reserve(int kind){long pending=published-consumed;if(pending>=slots.length){overruns++;throw new IllegalStateException("ASD 제어 공급 지연 · 사운드를 다시 켜세요");}Slot s=slots[(int)(published%slots.length)];s.kind=kind;return s;}
 void publish(){slots[(int)(published%slots.length)].enqueuedNs=System.nanoTime();long n=published+1;maxPending=Math.max(maxPending,n-consumed);published=n;}
 void state(double r,double t,int g,boolean on,double dt,double gain){Slot s=reserve(STATE);s.rpm=r;s.pedal=t;s.gear=g;s.flag=on;s.dt=dt;s.gain=gain;publish();}
 void motion(Double speed,Double pressure,boolean real){Slot s=reserve(MOTION);s.speed=speed;s.pressure=pressure;s.flag=real;publish();}
 void command(int kind,Object value){Slot s=reserve(kind);s.value=value;publish();}
 void drain(LabMixer mixer){
  if(owner!=Thread.currentThread())throw new IllegalStateException("ASD render ownership");
  drainAvailable(mixer);
 }
 // Producer monitor held, after the last renderer has published owner=null.
 void drainIdle(LabMixer mixer){if(owner!=null)throw new IllegalStateException("ASD idle ownership");drainAvailable(mixer);}
 private void drainAvailable(LabMixer mixer){
  long end=published;if(end==consumed)return;long began=System.nanoTime();
  while(consumed<end){Slot s=slots[(int)(consumed%slots.length)];
   maxAgeNs=Math.max(maxAgeNs,System.nanoTime()-s.enqueuedNs);
   switch(s.kind){
    case STATE:mixer.stateNow(s.rpm,s.pedal,s.gear,s.flag,s.dt,s.gain);break;
    case MOTION:mixer.motionNow(s.speed,s.pressure,s.flag);break;
    case RESET_GEAR:mixer.gear=0;break;
    case RESTART:mixer.restartNow();break;
    case SETTINGS:mixer.settingsNow((LabMixer.SettingUpdate)s.value);break;
    case CONTROLS:mixer.controlsNow((LabMixer.ControlUpdate)s.value);break;
    default:throw new IllegalStateException("ASD control command");
   }
   s.value=null;s.speed=s.pressure=null;consumed=consumed+1;
  }
  maxApplyNs=Math.max(maxApplyNs,System.nanoTime()-began);
 }
}
