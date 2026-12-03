package com.grandeur5w.activesound;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.Build;
import android.os.SystemClock;
import java.io.*;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import org.json.JSONArray;
import org.json.JSONObject;

/** Bounded, read-only diagnostic collector. Never calls root, car getters or audio APIs. */
final class CompatibilityReport {
 private static final java.util.concurrent.atomic.AtomicBoolean BUSY=new java.util.concurrent.atomic.AtomicBoolean();
 static final String[] CLASSES={"com.hkmc.bcm.BCMManager","com.hkmc.VehicleInfoManager","com.hkmc.micom.VehicleInfoManager","com.hkmc.telematics.hscan.tm_interface.ITM_HSCANService","com.hkmc.media.MicomAudioManager"};
 static JSONObject run(Context context)throws Exception{
  if(!BUSY.compareAndSet(false,true))throw new IOException("previous diagnostic is still running");
  try{return collect(context);}finally{BUSY.set(false);}
 }
 private static JSONObject collect(Context context)throws Exception{
  JSONObject report=new JSONObject();report.put("schemaVersion",1).put("toolVersion","studio-0.11.0").put("elapsedNs",SystemClock.elapsedRealtimeNanos()).put("wallMs",System.currentTimeMillis());
  LinkedHashMap<String,String> facts=new LinkedHashMap<String,String>();
  for(String key:VehiclePlatforms.propertyNames())facts.put(key,property(key));
  facts.put("ro.mobis.onebindir",property("ro.mobis.onebindir"));
  report.put("facts",new JSONObject(facts)).put("sdk",Build.VERSION.SDK_INT).put("abi",Build.CPU_ABI).put("kernelVersion",System.getProperty("os.version",""));
  report.put("cpuControlLayout",new JSONObject().put("v1RootTasksPresent",new File("/dev/cpuctl/tasks").exists()).put("v1AppsTasksPresent",new File("/dev/cpuctl/apps/tasks").exists()).put("v2ControllersPresent",new File("/sys/fs/cgroup/cgroup.controllers").exists()));
  report.put("probeUid",android.os.Process.myUid());
  try{ApplicationInfo app=context.getPackageManager().getApplicationInfo("com.grandeur5w.activesound",0);report.put("installedAsdUid",app.uid);}catch(Exception absent){report.put("installedAsdUid",JSONObject.NULL);}
  JSONArray apis=new JSONArray();boolean hkmc=false;
  for(String name:CLASSES){JSONObject api=new JSONObject().put("class",name);try{Class<?> type=MetadataInspector.lookup(name,context.getClassLoader());hkmc=true;api.put("present",true).put("getterMetadata",new JSONArray(MetadataInspector.relevantMethods(type)));}catch(Throwable unavailable){api.put("present",false).put("error",unavailable.getClass().getSimpleName());}apis.put(api);}
  report.put("apiMetadata",apis);
  VehiclePlatforms.Platform platform = VehiclePlatforms.resolve(facts, Build.VERSION.SDK_INT);
  boolean family = VehiclePlatforms.family(facts, Build.VERSION.SDK_INT, Build.CPU_ABI);
  report.put("identityGrade", Profile.supportState(platform, family))
          .put("profileCandidate", platform == null ? "" : platform.id)
          .put("declaredPowertrain", platform == null ? JSONObject.NULL : platform.powertrain.name())
          .put("physicalPowertrainConfirmed", false)
          .put("liveAsdEnabled", false);
  if (platform != null) {
      report.put("inputAdapter", platform.input.id)
              .put("rpmSource", platform.input.rpmSource)
              .put("gearSource", platform.input.gearSource)
              .put("actualForwardGears", platform.actualForwardGears)
              .put("modeledForwardGears", platform.modeledForwardGears)
              .put("audioAdapter", platform.audioAdapter.id)
              .put("performanceAdapter", platform.performanceAdapter.id);
  }
  report.put("meaning","Identity and method presence only. Input sources are profile declarations. Actual signal units, freshness, powertrain, audio coexistence and CPU performance need separate validation.");
  JSONObject files=new JSONObject();for(String path:new String[]{"/system/framework/framework.odex","/system/framework/automotive-service.odex"})files.put(path,fileIdentity(path));report.put("stockFiles",files);
  report.put("nemesis",nemesisVersion());
  report.put("rootOperations",0).put("vehicleGetterInvocations",0).put("vehicleWrites",0).put("audioOperations",0).put("networkOperations",0);
  return report;
 }
 private static String property(String key){try{return String.valueOf(Class.forName("android.os.SystemProperties").getMethod("get",String.class).invoke(null,key));}catch(Exception e){return "";}}
 private static JSONObject fileIdentity(String path)throws Exception{
  JSONObject r=new JSONObject();File f=new File(path);if(!f.isFile()||!f.canRead()){return r.put("readable",false);}
  long size=f.length(),modified=f.lastModified();if(size<=0||size>128L*1024*1024)return r.put("readable",false).put("reason","size outside bounded diagnostic range");
  MessageDigest digest=MessageDigest.getInstance("SHA-256");FileInputStream in=new FileInputStream(f);long count=0;try{byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1){count+=n;if(count>128L*1024*1024)throw new IOException("file changed size");digest.update(b,0,n);}}finally{in.close();}
  if(count!=size||f.length()!=size||f.lastModified()!=modified)return r.put("readable",false).put("reason","changed during read");
  return r.put("readable",true).put("bytes",size).put("sha256",hex(digest.digest()));
 }
 private static JSONObject nemesisVersion()throws Exception{
  JSONObject r=new JSONObject();LocalSocket s=new LocalSocket();try{
   s.connect(new LocalSocketAddress("/dev/nemesis.sock",LocalSocketAddress.Namespace.FILESYSTEM));s.setSoTimeout(1200);
   OutputStream out=s.getOutputStream();out.write(VersionProtocol.request());out.flush();r.put("available",true).put("version",VersionProtocol.reply(s.getInputStream()));
  }catch(Exception e){r.put("available",false).put("error",e.getClass().getSimpleName());}catch(LinkageError e){r.put("available",false).put("error",e.getClass().getSimpleName());}finally{try{s.close();}catch(Exception ignored){}}
  return r.put("operation","version only").put("rootCommands",0);
 }
 static File write(Context context)throws Exception{
  JSONObject report=run(context);File base=context.getExternalFilesDir(null);if(base==null)base=context.getFilesDir();File dir=new File(base,"compatibility-reports");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("report directory unavailable");
  File file=File.createTempFile("asd-compat-",".json",dir);try{byte[] bytes=report.toString(2).getBytes("UTF-8");if(bytes.length>256*1024)throw new IOException("report bound");FileOutputStream out=new FileOutputStream(file);try{out.write(bytes);out.getFD().sync();}finally{out.close();}return file;}catch(Exception e){file.delete();throw e;}
 }
 static String hex(byte[] b){StringBuilder s=new StringBuilder(b.length*2);for(byte v:b){s.append("0123456789abcdef".charAt((v>>>4)&15));s.append("0123456789abcdef".charAt(v&15));}return s.toString();}
}
