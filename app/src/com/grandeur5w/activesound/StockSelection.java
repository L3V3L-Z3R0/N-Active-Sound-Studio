package com.grandeur5w.activesound;
import org.json.*;
import java.util.Iterator;
/** Stock is a source-selection policy, independent of enabled state, gain, and autoStock's runtime bank mode. */
final class StockSelection {
 static final String[] FIELDS={"autoSelect","profileId","assetId","autoStock","triggerProfile","authoredShift","stockAssetIds","stockSizeGroups","stockSizeThresholds","shiftRule"};
 private StockSelection(){}
 static JSONObject factoryEffect(JSONObject factory)throws JSONException{return LabLibrary.copy(factory).put("stockSelection",true);}
 static JSONObject factoryProfile(JSONObject factory)throws JSONException{JSONObject prefs=LabLibrary.copy(factory);JSONObject effects=prefs.getJSONObject("effects");for(String id:LabMixer.IDS)effects.put(id,factoryEffect(effects.getJSONObject(id)));return prefs.put("engineVolume",1.0).put("exhaustVolume",1.0).put("soundView","interior");}
 static void restore(JSONObject effect,JSONObject factory)throws JSONException{for(String field:FIELDS){Object value=factory.opt(field);effect.put(field,value==null?JSONObject.NULL:LabLibrary.copyValue(value));}effect.put("stockSelection",true);}
 static void manual(JSONObject effect)throws JSONException{effect.put("stockSelection",false).put("autoStock",false).put("autoSelect",false).put("authoredShift",false).put("stockAssetIds",JSONObject.NULL).put("stockSizeGroups",JSONObject.NULL).put("stockSizeThresholds",JSONObject.NULL);}
 static boolean selected(JSONObject effect,JSONObject factory){return selected(effect,factory,null);}
 static boolean selected(JSONObject effect,JSONObject factory,JSONObject runtime){
  if(effect.has("stockSelection"))return effect.optBoolean("stockSelection");
  if(effect.optBoolean("autoStock")||effect.optBoolean("authoredShift")){
   String profile=present(effect,"profileId")?effect.optString("profileId"):"",asset=present(effect,"assetId")?effect.optString("assetId"):"";
   if(profile.length()>0&&!profile.equals(factory.optString("profileId"))&&(runtime==null||!profile.equals(runtime.optString("profileId"))))return false;
   if(asset.length()>0&&!stockAsset(asset,factory,runtime))return false;
   JSONArray pool=effect.optJSONArray("stockAssetIds");if(pool!=null)for(int n=0;n<pool.length();n++)if(!stockAsset(pool.optString(n),factory,runtime))return false;
   JSONObject groups=effect.optJSONObject("stockSizeGroups");if(groups!=null){Iterator<String> keys=groups.keys();while(keys.hasNext()){JSONArray values=groups.optJSONArray(keys.next());if(values==null)return false;for(int n=0;n<values.length();n++)if(!stockAsset(values.optString(n),factory,runtime))return false;}}
   return true;
  }
  for(String field:FIELDS)if(!same(effect.opt(field),factory.opt(field)))return false;return true;
 }
 private static boolean stockAsset(String id,JSONObject factory,JSONObject runtime){return id.equals(factory.optString("assetId"))||contains(factory.optJSONArray("stockAssetIds"),id)||runtime!=null&&(id.equals(runtime.optString("assetId"))||contains(runtime.optJSONArray("stockAssetIds"),id));}
 private static boolean contains(JSONArray values,String id){if(values!=null)for(int n=0;n<values.length();n++)if(id.equals(values.optString(n)))return true;return false;}
 /** Resolve old Stock flags in a copy. A valid saved source outside today's Stock
  * pool stays a saved source; never replace its ID or saved pool with today's defaults. */
 private static void completeRule(JSONObject effect,JSONObject resolved)throws JSONException{if(effect.isNull("shiftRule")&&resolved!=null&&resolved.optJSONObject("shiftRule")!=null)effect.put("shiftRule",LabLibrary.copyValue(resolved.opt("shiftRule")));}
 static void runtime(JSONObject effect,JSONObject factory,JSONObject resolved)throws JSONException{
  if(!selected(effect,factory,resolved)){if(effect.optBoolean("autoStock")||effect.optBoolean("authoredShift"))effect.put("autoStock",false).put("authoredShift",false);completeRule(effect,resolved);return;}
  Object savedRule=effect.isNull("shiftRule")?null:effect.opt("shiftRule");restore(effect,factory);
  if(effect.optBoolean("autoStock")&&resolved!=null){for(String field:new String[]{"stockAssetIds","stockSizeGroups","stockSizeThresholds"})effect.put(field,resolved.opt(field)==null?JSONObject.NULL:LabLibrary.copyValue(resolved.opt(field)));if(!resolved.optBoolean("stockAvailable",true))effect.put("enabled",false);}
  if(effect.optBoolean("authoredShift")&&resolved!=null)effect.put("stockAssetIds",LabLibrary.copyValue(resolved.opt("stockAssetIds")));
  if(savedRule!=null)effect.put("shiftRule",LabLibrary.copyValue(savedRule));completeRule(effect,resolved);
 }

 static boolean present(JSONObject effect,String field){return effect!=null&&!effect.isNull(field)&&effect.optString(field,"").length()>0;}
 static boolean hasAudio(JSONObject factory,JSONObject runtime){if(present(factory,"profileId")||present(factory,"assetId"))return true;JSONArray ids=runtime==null?null:runtime.optJSONArray("stockAssetIds");return ids!=null&&ids.length()>0;}
 private static boolean same(Object a,Object b){if(a==null||a==JSONObject.NULL)return b==null||b==JSONObject.NULL;if(b==null||b==JSONObject.NULL)return false;if(a instanceof JSONObject&&b instanceof JSONObject){JSONObject x=(JSONObject)a,y=(JSONObject)b;if(x.length()!=y.length())return false;Iterator<String> keys=x.keys();while(keys.hasNext()){String k=keys.next();if(!y.has(k)||!same(x.opt(k),y.opt(k)))return false;}return true;}if(a instanceof JSONArray&&b instanceof JSONArray){JSONArray x=(JSONArray)a,y=(JSONArray)b;if(x.length()!=y.length())return false;for(int n=0;n<x.length();n++)if(!same(x.opt(n),y.opt(n)))return false;return true;}if(a instanceof Number&&b instanceof Number)return Double.doubleToLongBits(((Number)a).doubleValue())==Double.doubleToLongBits(((Number)b).doubleValue());return a.equals(b);}
}
