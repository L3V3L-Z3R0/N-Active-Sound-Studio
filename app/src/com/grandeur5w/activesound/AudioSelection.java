package com.grandeur5w.activesound;
import org.json.*;import java.util.*;import java.security.*;
/** Asset identity only: live levels and listening view do not require decoding again. */
final class AudioSelection {
 static String key(JSONObject p)throws Exception {
  JSONObject out=new JSONObject();for(String k:new String[]{"carId","engineProfileId","exhaustProfileId","playbackEngineProfileId","playbackExhaustProfileId","engineEnabled","exhaustEnabled"})out.put(k,p.opt(k));
  JSONObject effects=new JSONObject(),all=p.optJSONObject("effects");
  for(String id:LabMixer.IDS){JSONObject f=all==null?null:all.optJSONObject(id),row=new JSONObject();if(f!=null)for(String k:new String[]{"enabled","profileId","assetId","autoStock","authoredShift","stockAssetIds","stockSizeGroups","stockSizeThresholds","triggerProfile","shiftRule"})row.put(k,f.opt(k));effects.put(id,row);}out.put("effects",effects);
  byte[] bytes=MessageDigest.getInstance("SHA-256").digest(canonical(out).getBytes("UTF-8"));StringBuilder hex=new StringBuilder(64);for(byte b:bytes)hex.append(Integer.toHexString((b&255)|256).substring(1));return hex.toString();
 }
 private static String canonical(Object v)throws JSONException{if(v instanceof JSONObject){JSONObject o=(JSONObject)v;ArrayList<String> keys=new ArrayList<String>();Iterator<String> i=o.keys();while(i.hasNext())keys.add(i.next());Collections.sort(keys);StringBuilder b=new StringBuilder("{");for(String k:keys)b.append(JSONObject.quote(k)).append(':').append(canonical(o.opt(k))).append(',');return b.append('}').toString();}if(v instanceof JSONArray){JSONArray a=(JSONArray)v;StringBuilder b=new StringBuilder("[");for(int n=0;n<a.length();n++)b.append(canonical(a.opt(n))).append(',');return b.append(']').toString();}return v==null?"null":String.valueOf(v instanceof String?JSONObject.quote((String)v):v);}
}
