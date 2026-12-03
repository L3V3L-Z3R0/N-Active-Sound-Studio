package com.grandeur5w.activesound;
import android.content.SharedPreferences;import org.json.*;import java.io.IOException;
/** Fifteen explicit snapshots. Never stores sound ON, input observations, or REV. */
final class StudioPresets {
 static final int COUNT=15;
 final SharedPreferences store;
 StudioPresets(SharedPreferences p){store=p;}
 static void check(int n)throws IOException{if(n<1||n>COUNT)throw new IOException("프리셋 번호 오류");}
 void save(int n,JSONObject data)throws Exception{check(n);JSONObject frozen=LabLibrary.copy(data);frozen.put("schemaVersion",1);if(!store.edit().putString("preset"+n,frozen.toString()).putInt("selected",n).commit())throw new IOException("프리셋 저장 실패");}
 JSONObject load(int n)throws Exception{check(n);String raw=store.getString("preset"+n,null);if(raw==null)return null;JSONObject data=new JSONObject(raw);if(data.optInt("schemaVersion")!=1||data.optJSONObject("prefs")==null)throw new IOException("프리셋 데이터 확인 필요");return data;}
 void select(int n)throws Exception{check(n);if(!store.edit().putInt("selected",n).commit())throw new IOException("프리셋 선택 저장 실패");}
 int selected(){int n=store.getInt("selected",1);return n>=1&&n<=COUNT?n:1;}
 JSONArray model()throws JSONException{JSONArray out=new JSONArray();for(int n=1;n<=COUNT;n++)out.put(new JSONObject().put("number",n).put("saved",store.contains("preset"+n)));return out;}
}
