package com.grandeur5w.activesound;
import android.content.Context;import java.io.IOException;import java.util.*;import org.json.*;
/** Reviewed equipment/role corrections update factory metadata, never stored user preferences. */
final class StockEquipment {
 private static JSONObject cached;
 private StockEquipment(){}
 private static synchronized JSONObject descriptor(Context context)throws Exception{if(cached==null){byte[] raw=LabWave.bytes(context.getAssets().open("library/stock-equipment-overrides.json"));if(raw.length>512*1024)throw new IOException("Stock 검토 자료 크기 오류");cached=new JSONObject(new String(raw,"UTF-8"));}return cached;}
 static int apply(Context context,JSONObject carData,LabLibrary library)throws Exception{return apply(descriptor(context),carData,library);}
 private static boolean idMatches(JSONObject a,JSONObject b,String field){boolean x=a.isNull(field),y=b.isNull(field);return x||y?x==y:a.optString(field).equals(b.optString(field));}
 private static JSONObject config(JSONArray rows,String id)throws JSONException{for(int n=0;n<rows.length();n++)if(id.equals(rows.getJSONObject(n).getString("id")))return rows.getJSONObject(n);throw new JSONException("Stock 구성 ID 오류");}
 private static void material(LabLibrary library,String family,JSONObject patch)throws Exception{
  if(!family.equals("turbo")&&!family.equals("bov")&&!family.equals("supercharger"))throw new IOException("Stock 검토 효과 오류");
  if(StockSelection.present(patch,"profileId")){JSONObject p=library.profiles.get(patch.getString("profileId"));if(p==null||!(family.equals("turbo")&&p.optString("channel").startsWith("Turbo")||family.equals("supercharger")&&p.optString("channel").startsWith("Super")))throw new IOException("Stock 회전음 연결 오류");}
  if(StockSelection.present(patch,"assetId"))asset(library,family,patch.getString("assetId"));
  JSONArray ids=patch.optJSONArray("stockAssetIds");if(ids!=null)for(int n=0;n<ids.length();n++)asset(library,family,ids.getString(n));
  JSONObject groups=patch.optJSONObject("stockSizeGroups");if(groups!=null){Iterator<String> keys=groups.keys();while(keys.hasNext()){JSONArray group=groups.getJSONArray(keys.next());for(int n=0;n<group.length();n++)asset(library,family,group.getString(n));}}
  if(!StockSelection.hasAudio(patch,patch))throw new IOException("Stock 검토 음원 없음");
  if(patch.has("sampleLength")&&!patch.isNull("sampleLength")){double length=patch.getDouble("sampleLength");if(Double.isNaN(length)||Double.isInfinite(length)||length<=0||length>180)throw new IOException("Stock 효과 길이 오류");}
 }
 private static void asset(LabLibrary library,String family,String id)throws IOException{JSONObject f=library.files.get(id);if(f==null||!family.equals("bov")||!family.equals(f.optString("category")))throw new IOException("Stock 효과음 연결 오류");}
 private static void add(JSONArray values,String id){if(id.length()==0)return;for(int n=0;n<values.length();n++)if(id.equals(values.optString(n)))return;values.put(id);}
 static int apply(JSONObject descriptor,JSONObject carData,LabLibrary library)throws Exception{
  if(descriptor.optInt("schemaVersion")!=1||!"reviewed-stock-equipment-role-v1".equals(descriptor.optString("policyId")))throw new IOException("Stock 검토 자료 형식 오류");
  String car=carData.getString("carId");JSONObject overrides=descriptor.getJSONObject("configurations");JSONArray missing=descriptor.optJSONArray("unsupportedConfigurationEffects");boolean relevant=false;Iterator<String> candidates=overrides.keys();while(candidates.hasNext())if(car.equals(overrides.getJSONObject(candidates.next()).optString("carId"))){relevant=true;break;}if(!relevant&&missing!=null)for(int n=0;n<missing.length();n++)if(car.equals(missing.getJSONObject(n).optString("carId"))){relevant=true;break;}if(!relevant)return 0;JSONObject factories=LabLibrary.copy(carData.getJSONObject("factories")),runtime=LabLibrary.copy(carData.getJSONObject("runtimeEffects"));JSONArray configs=(JSONArray)LabLibrary.copyValue(carData.getJSONArray("configurations"));int applied=0,unavailable=0;
  Iterator<String> keys=overrides.keys();while(keys.hasNext()){String id=keys.next();JSONObject row=overrides.getJSONObject(id);if(!car.equals(row.optString("carId")))continue;if(!id.equals(row.optString("configurationId")))throw new IOException("Stock 검토 구성 서명 오류");JSONObject original=carData.getJSONObject("factories").optJSONObject(id);if(original==null)throw new IOException("Stock 검토 대상 구성 없음");if(!idMatches(row,original,"engineProfileId")||!idMatches(row,original,"exhaustProfileId"))continue;
   JSONObject patchEffects=row.getJSONObject("effects"),target=factories.getJSONObject(id).getJSONObject("effects"),targetRuntime=runtime.getJSONObject(id),resolved=config(configs,id).getJSONObject("resolvedEffects");Iterator<String> effects=patchEffects.keys();while(effects.hasNext()){String family=effects.next();JSONObject patch=patchEffects.getJSONObject(family);material(library,family,patch);JSONObject f=target.getJSONObject(family),rt=targetRuntime.getJSONObject(family),menu=resolved.getJSONObject(family);
    for(String field:new String[]{"enabled","autoStock","profileId","assetId","sampleLength"})if(patch.has(field))f.put(field,LabLibrary.copyValue(patch.opt(field)));
    for(String field:new String[]{"profileId","assetId","sampleLength","stockAssetIds","stockSizeGroups","stockSizeThresholds"})if(patch.has(field))rt.put(field,LabLibrary.copyValue(patch.opt(field)));
    rt.put("stockAvailable",true).put("triggerBasis","virtual-rpm-pedal-reconstruction").put("exactOriginalEventEvaluator",false);
    if(StockSelection.present(patch,"profileId"))add(menu.getJSONArray("profileIds"),patch.getString("profileId"));if(StockSelection.present(patch,"assetId"))add(menu.getJSONArray("assetIds"),patch.getString("assetId"));JSONArray pool=patch.optJSONArray("stockAssetIds");if(pool!=null)for(int n=0;n<pool.length();n++)add(menu.getJSONArray("assetIds"),pool.getString(n));menu.put("supported",true);applied++;
   }
  }
  if(missing!=null)for(int n=0;n<missing.length();n++){JSONObject row=missing.getJSONObject(n);if(!car.equals(row.optString("carId")))continue;JSONObject rt=runtime.optJSONObject(row.getString("configurationId"));if(rt!=null&&rt.optJSONObject(row.getString("family"))!=null){rt.getJSONObject(row.getString("family")).put("stockMaterialUnavailable",true).put("stockAvailable",false);unavailable++;}}
  if(applied>0||unavailable>0)carData.put("factories",factories).put("runtimeEffects",runtime).put("configurations",configs).put("stockEquipmentReview",new JSONObject().put("policyId",descriptor.getString("policyId")).put("appliedEffects",applied).put("unavailableStockEffects",unavailable));return applied;
 }
}
