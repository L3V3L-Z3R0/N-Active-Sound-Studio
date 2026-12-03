package com.grandeur5w.activesound;
import android.content.Context;import android.content.SharedPreferences;import org.json.*;import java.io.IOException;import java.util.Map;
/** One-time requested view migration. Audio IDs, gains and all other settings remain intact. */
final class StudioDefaults {
 static void migrate(Context context)throws IOException {
  SharedPreferences marker=context.getSharedPreferences("studio0110defaults",0);if(marker.getBoolean("interiorV1",false))return;
  SharedPreferences cars=context.getSharedPreferences("studio08cars",0),presets=context.getSharedPreferences("studio090presets",0);SharedPreferences.Editor carEdit=cars.edit(),presetEdit=presets.edit();int profiles=0,slots=0,invalid=0;
  for(Map.Entry<String,?> entry:cars.getAll().entrySet()){Object value=entry.getValue();if(!(value instanceof String)||!((String)value).trim().startsWith("{"))continue;try{JSONObject row=new JSONObject((String)value);if(row.optJSONObject("effects")==null)continue;row.put("soundView","interior");carEdit.putString(entry.getKey(),row.toString());profiles++;}catch(JSONException error){invalid++;}}
  for(int n=1;n<=StudioPresets.COUNT;n++){String key="preset"+n,raw=presets.getString(key,null);if(raw==null)continue;try{JSONObject row=new JSONObject(raw),settings=row.optJSONObject("prefs");if(row.optInt("schemaVersion")!=1||settings==null){invalid++;continue;}settings.put("soundView","interior");presetEdit.putString(key,row.toString());slots++;}catch(JSONException error){invalid++;}}
  if(!carEdit.commit()||!presetEdit.commit())throw new IOException("실내음 기본 설정 저장 실패");if(!marker.edit().putBoolean("interiorV1",true).putInt("profiles",profiles).putInt("presets",slots).putInt("invalidPreserved",invalid).commit())throw new IOException("실내음 설정 완료 기록 실패");
  android.util.Log.i("ASD_DEFAULTS","interior migration: profiles="+profiles+"; presets="+slots+"; invalid_preserved="+invalid);
 }
 private StudioDefaults(){}
}
