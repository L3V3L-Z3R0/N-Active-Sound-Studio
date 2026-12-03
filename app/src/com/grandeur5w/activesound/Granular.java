package com.grandeur5w.activesound;
import org.json.*;
/** Port of the pinned simulator cycle selector and complete block gain ramps. */
final class Granular {
 static double clamp(double x,double a,double b){return Math.max(a,Math.min(b,x));}
 static double curve(JSONArray a,double x,double fallback){if(a==null||a.length()==0)return fallback;JSONObject p=a.optJSONObject(0);if(x<=p.optDouble("key"))return p.optDouble("value");for(int i=1;i<a.length();i++){JSONObject q=a.optJSONObject(i);if(x<=q.optDouble("key")){double t=(x-p.optDouble("key"))/(q.optDouble("key")-p.optDouble("key"));return p.optDouble("value")+(q.optDouble("value")-p.optDouble("value"))*t;}p=q;}return p.optDouble("value");}
 static final class Sweep {
  NativeStorage[] nativeOwners;NativeStorage nativeInfoOwner;java.nio.ByteBuffer nativeInfo,nativePcm,nativeMarkers,nativeRpms,nativeThresholds;String id,role;float[] pcm,rpms,thresholds;int[] markers;int rate,selected=1,continuation=1,holdMode=1,direction=1,walkCounter,rng;boolean initialized;double min=Double.POSITIVE_INFINITY,max,phase,mix,targetMix,grainGain,targetGrainGain,grainStep;
  Sweep fresh(){Sweep s=new Sweep();s.id=id;s.role=role;s.pcm=pcm;s.nativeOwners=nativeOwners;s.nativeInfoOwner=nativeInfoOwner;s.nativeInfo=nativeInfo;s.nativePcm=nativePcm;s.nativeMarkers=nativeMarkers;s.nativeRpms=nativeRpms;s.nativeThresholds=nativeThresholds;s.rpms=rpms;s.thresholds=thresholds;s.markers=markers;s.rate=rate;s.rng=rng;s.min=min;s.max=max;return s;}
  int select(double rpm){int lo=0,hi=thresholds.length;while(lo<hi){int m=(lo+hi)>>>1;if(thresholds[m]<=rpm)lo=m+1;else hi=m;}return Math.max(1,Math.min(rpms.length-2,lo));}
  int random(){int s=rng;s^=s<<13;s^=s>>>17;s^=s<<5;rng=s;return s&0x7fffffff;}
  double error(int i,double rpm){return (float)((float)((float)Math.abs((float)(rpms[i]-(float)rpm))*100)/(float)rpm);}
  void advance(double rpm,double hold){int old=selected;continuation=old+1;selected=select((float)rpm);
   if(hold>0&&rpm>0){int forward=old+direction;if(forward>0&&forward<rpms.length-1&&error(forward,rpm)<hold){selected=forward;holdMode=0;}else{int back=old-direction;if(back>0&&back<rpms.length-1){if(error(back,rpm)<hold){direction=-direction;selected=back;holdMode=0;}else{holdMode=1;direction=rpm>rpms[back]?1:-1;}}}}
   if(holdMode==1){if(selected==old){direction=-1;walkCounter=(int)(((long)random()+1)%3);holdMode=hold>0?0:2;selected=old+direction;}}
   else if(holdMode==2){int delta=selected-continuation;if(Math.abs(delta)>6)holdMode=1;else{if(delta>3||continuation<2){direction=1;walkCounter=(int)(((long)random()+1)%3);}else if(delta< -3||continuation>rpms.length-2){direction=-1;walkCounter=(int)(((long)random()+1)%3);}selected=old+direction;}}
  }
  double sampleCycle(int index){int start=markers[index],end=markers[index+1];double p=start+phase*(end-start);int i=Math.min(end-1,(int)p),next=Math.min(pcm.length-1,i+1);return pcm[i]+(pcm[next]-pcm[i])*(p-Math.floor(p));}
 }
 static final class Curve {
  final double[] x,y;final double fallback;
  Curve(JSONArray points,double value){fallback=value;int n=points==null?0:points.length();x=new double[n];y=new double[n];for(int i=0;i<n;i++){JSONObject p=points.optJSONObject(i);x[i]=p.optDouble("key");y[i]=p.optDouble("value");}}
  double at(double input){if(x.length==0)return fallback;if(input<=x[0])return y[0];for(int i=1;i<x.length;i++)if(input<=x[i]){double t=(input-x[i-1])/(x[i]-x[i-1]);return y[i-1]+(y[i]-y[i-1])*t;}return y[y.length-1];}
 }
 final JSONObject settings,curves;final Sweep[] sweeps;double previousRpm=Double.NaN,previousDuration,rpmRate,targetGain=1;int remaining;final double xfade,hold;
 final double smoothing,loopRate,grainRate,masterGain,bufferZone,minRpm,maxRpm;final Curve minBalance,maxBalance;final Curve[] volumes;final int[] volumeAxes;
 Granular(JSONObject spec,Sweep[] sources){settings=spec.optJSONObject("settings")==null?new JSONObject():spec.optJSONObject("settings");curves=settings.optJSONObject("curves")==null?new JSONObject():settings.optJSONObject("curves");sweeps=sources;xfade=Math.max(0,settings.optDouble("granuleXFade",.05));hold=settings.optDouble("holdPercent",0);
  smoothing=Math.max(0,settings.optDouble("rpmSmoothing",10));loopRate=Math.max(0,settings.optDouble("loopRpmRate",0));grainRate=settings.optDouble("granularRpmRate",1000);masterGain=clamp(settings.optDouble("masterVolume",1),0,8);bufferZone=settings.optDouble("rpmBufferZone",0);minRpm=settings.optDouble("minRpm",Double.NaN);maxRpm=settings.optDouble("maxRpm",Double.NaN);
  minBalance=new Curve(curves.optJSONArray("GranularBalanceMinCurve"),0);maxBalance=new Curve(curves.optJSONArray("GranularBalanceMaxCurve"),1);JSONArray rows=curves.optJSONArray("VolumeCurves");int n=rows==null?0:rows.length();volumes=new Curve[n];volumeAxes=new int[n];for(int i=0;i<n;i++){JSONObject r=rows.optJSONObject(i);String axis=r.optString("inputType");volumeAxes[i]=axis.equals("Throttle")?0:axis.equals("NormEngineRPM")?1:-1;volumes[i]=new Curve(r.optJSONArray("points"),1);}
 }
 Granular fresh(){Sweep[] s=new Sweep[sweeps.length];for(int i=0;i<s.length;i++)s[i]=sweeps[i].fresh();return new Granular(new JSONObjectHolder(settings,curves).spec,s);}
 static final class JSONObjectHolder{final JSONObject spec=new JSONObject();JSONObjectHolder(JSONObject settings,JSONObject curves){try{spec.put("settings",settings);}catch(JSONException e){throw new IllegalArgumentException(e);}}}
 void prepare(double rpm,double throttle,double idle,int frames,double raw,double norm){double duration=frames/(double)LabDSP.RATE;double derivative=Double.isNaN(previousRpm)?0:Math.abs(rpm-previousRpm)/(previousDuration>0?previousDuration:duration);rpmRate+=(derivative-rpmRate)*Math.min(duration*smoothing,1);previousRpm=rpm;previousDuration=duration;
  double changing=rpmRate<=loopRate?0:rpmRate>=grainRate?1:clamp((rpmRate-loopRate)/(grainRate-loopRate),0,1),minimum=minBalance.at(rpm),maximum=maxBalance.at(rpm),candidate=clamp(minimum+(1-minimum)*changing*maximum,0,1);
  targetGain=masterGain;for(int i=0;i<volumes.length;i++){double input=volumeAxes[i]==0?raw:volumeAxes[i]==1?norm:Double.NaN;if(!Double.isNaN(input))targetGain*=Math.max(0,volumes[i].at(input));}
  remaining=frames;
  for(Sweep s:sweeps){double balance=candidate;if(bufferZone>=1&&!Double.isNaN(minRpm)&&!Double.isNaN(maxRpm)){double upper=clamp((clamp(maxRpm-rpm,0,10000000)-(maxRpm-s.max))/bufferZone,0,1),lower=clamp((clamp(rpm-minRpm,0,10000000)-(s.min-minRpm))/bufferZone,0,1);balance=Math.min(balance,Math.min(upper,lower));}s.targetMix=balance*(1-idle);double weight=Math.sqrt(s.role.equals("acc")?throttle:1-throttle)*Math.sqrt(1-idle);s.targetGrainGain=weight*Math.sqrt(s.targetMix)*targetGain;s.grainStep=(s.targetGrainGain-s.grainGain)/frames;if(!s.initialized){s.selected=s.select(rpm);s.continuation=s.selected;s.initialized=true;}}
 }
 double loopGain(String role){for(Sweep s:sweeps)if(s.role.equals(role))return Math.sqrt(Math.max(0,1-s.targetMix))*targetGain;return targetGain;}
 double sample(double rpm){if(remaining>0)remaining--;double out=0;for(Sweep s:sweeps){if(remaining==0)s.grainGain=s.targetGrainGain;else s.grainGain+=s.grainStep;double blend=xfade>0?Math.min(s.phase/xfade,1):1;out+=(s.sampleCycle(s.selected)*blend+(blend<1?s.sampleCycle(s.continuation)*(1-blend):0))*s.grainGain;s.phase+=Math.max(0,rpm)/(120*LabDSP.RATE);while(s.phase>=1){s.phase--;s.advance(rpm,hold);}}return out;}
}
