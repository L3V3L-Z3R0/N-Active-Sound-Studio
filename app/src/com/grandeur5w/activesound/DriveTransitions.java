package com.grandeur5w.activesound;
/** Observed gear changes only; no claim of mechanical shift start/completion. */
final class DriveTransitions {
 private final int forwardGears;
 @Deprecated DriveTransitions() { this(GrandeurIgpeV039.FORWARD_GEARS); }
 DriveTransitions(int forwardGears) { this.forwardGears = forwardGears; }
 Integer previous;int from,to;long sequence,at=-1,last=-1;
 void reset(){previous=null;from=to=0;at=-1;last=-1;}
 void accept(Integer gear,long now){
  if(now<0||last>now||gear==null||gear<1||gear>forwardGears){reset();return;}
  if(last>=0&&now-last>=LiveModel.DYNAMIC_TTL_NS)reset();
  if(previous!=null&&!previous.equals(gear)){from=previous;to=gear;at=now;sequence++;}
  previous=gear;last=now;
 }
 String label(long now){if(previous==null)return "미수신";return at>=0&&now>=at&&now-at<1000000000L?from+" → "+to+(to>from?" ↑":" ↓"):"유지";}
 String direction(){return at<0?"none":to>from?"up":"down";}
}
