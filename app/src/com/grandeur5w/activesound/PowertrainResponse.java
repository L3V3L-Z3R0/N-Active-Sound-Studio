package com.grandeur5w.activesound;
import org.json.*;
/** Immutable authored curves; missing pressure/shaft inputs are explicitly modeled. */
final class PowertrainResponse {
 static final class Curve{String axis;double[] x,y;double maximum;Curve(JSONObject row){axis=row.optString("inputType");JSONArray p=row.optJSONArray("points");x=new double[p.length()];y=new double[p.length()];for(int i=0;i<x.length;i++){x[i]=p.optJSONObject(i).optDouble("key");y[i]=p.optJSONObject(i).optDouble("value");maximum=Math.max(maximum,y[i]);}}double at(double v){if(v<=x[0])return y[0];for(int i=1;i<x.length;i++)if(v<=x[i])return y[i-1]+(y[i]-y[i-1])*(v-x[i-1])/(x[i]-x[i-1]);return y[y.length-1];}}
 final String id,control;final double factor,min,max,master,pressureReference;final Curve[] curves;final boolean transmission;
 double throttle,spool,pressure,time=Double.NaN,axis,gain;boolean virtualFallback=true;
 PowertrainResponse(String name,JSONObject settings){id=name;control=settings.optString("controlParameter");transmission=name.equals("transmission");factor=settings.optDouble("controlValueFactor",1);min=settings.optDouble("minRpm",1);max=settings.optDouble("maxRpm",20000);master=transmission?settings.optDouble("masterVolume",1):1;JSONObject c=settings.optJSONObject("curves");JSONArray rows=c==null?null:c.optJSONArray("VolumeCurves");curves=new Curve[rows==null?0:rows.length()];double reference=1;for(int i=0;i<curves.length;i++){Curve a=curves[i]=new Curve(rows.optJSONObject(i));if(a.axis.equals("NormInductionPressure"))for(int n=0;n<a.x.length;n++)if(a.y[n]==a.maximum){reference=a.x[n];break;}}pressureReference=reference;}
 static PowertrainResponse create(String id,JSONObject s){if(s==null)return null;String c=s.optString("controlParameter");boolean ok=id.equals("transmission")?(c.equals("TransmissionRPM")||c.equals("ElectricMotorRPM")):(id.equals("turbo")||id.equals("supercharger"))&&(c.equals("EngineRPM")||c.equals("TurboRPM")||c.equals("SuperchargerRPM"));return ok?new PowertrainResponse(id,s):null;}
 static double clamp(double x){return Math.max(0,Math.min(1,x));}static double smooth(double v,double target,double dt,double tau){return v+(target-v)*(-Math.expm1(-dt/tau));}
 void update(double rpm,double pedal,double idle,double redline,boolean ignition,double now){
  double n=clamp((rpm-idle)/Math.max(1,redline-idle)),demand=clamp((n-.08)/.28)*Math.sqrt(pedal),pt=demand*pressureReference,st=clamp(n*.3+demand*.7);double dt=Double.isNaN(time)?0:Math.max(0,Math.min(.25,now-time));boolean first=Double.isNaN(time);time=now;
  if(transmission){throttle=pedal;axis=Math.max(Math.max(1,min),Math.min(max,rpm*factor));gain=ignition?master:0;}
  else{if(!ignition){throttle=spool=pressure=0;}else if(first){throttle=pedal;spool=st;pressure=pt;}else{throttle=smooth(throttle,pedal,dt,pedal>throttle?.015:.045);spool=smooth(spool,st,dt,st>spool?.12:.24);double tau=id.equals("turbo")?(pt>pressure?.09:.14):(pt>pressure?.02:.06);pressure=smooth(pressure,pt,dt,tau);}axis=control.equals("EngineRPM")?rpm*factor:id.equals("turbo")?min+(max-min)*spool:rpm*factor;axis=Math.max(Math.max(1,min),Math.min(max,axis));gain=1;}
  for(Curve c:curves){double v=c.axis.equals("Throttle")?throttle:c.axis.equals("NormEngineRPM")?clamp(rpm/redline):c.axis.equals("NormInductionPressure")?pressure:c.axis.equals("NormTransmissionRPM")?clamp((axis-min)/(max-min)):Double.NaN;if(!Double.isNaN(v))gain*=transmission?c.at(v):c.maximum>0?c.at(v)/c.maximum:0;}
  if(!transmission)gain=clamp(gain)*1.35;
 }
}
