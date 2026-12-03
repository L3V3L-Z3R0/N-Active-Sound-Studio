package com.grandeur5w.activesound;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import org.json.*;

/** Typed, car-scoped migration of saved source selection. Original snapshots stay intact. */
final class PreferenceSchema {
    private static final String SHIFT="authoredShift",RULE="shiftRule";
    private PreferenceSchema() { }

    static String storedKey(Map<String,?> values,String car,String slot,String configuration,boolean custom,
                            CatalogIds ids,Set<String> choices)throws IOException {
        String exact=car+"|"+slot+"|"+configuration+"|"+custom;
        if(values.containsKey(exact)){
            if(!(values.get(exact) instanceof String))throw new IOException("저장된 프로필 형식 확인 필요");
            return exact;
        }
        String found=null;
        int newest=-1;
        boolean ambiguous=false;
        for(Map.Entry<String,?> entry:values.entrySet()){
            if(!(entry.getValue() instanceof String))continue;
            String[] parts=entry.getKey().split("\\|",-1);
            if(parts.length!=4||!car.equals(parts[0])||!slot.equals(parts[1])||!Boolean.toString(custom).equals(parts[3]))continue;
            if(!configuration.equals(ids.configuration(parts[2],car,choices)))continue;
            int generation=ids.generation(parts[2]);
            if(generation>newest){
                newest=generation;found=entry.getKey();ambiguous=false;
            }else if(generation==newest)ambiguous=true;
        }
        if(ambiguous)throw new IOException("이전 프로필 연결이 중복됩니다 · 저장 자료 확인 필요");
        return found;
    }

    static JSONObject current(JSONObject input)throws JSONException,IOException {
        JSONObject copy=LabLibrary.copy(input);
        stripAuthoring(copy);
        JSONObject effects=copy.optJSONObject("effects");
        if(effects==null)return copy;
        for(String id:LabMixer.IDS){JSONObject effect=effects.optJSONObject(id);if(effect!=null)migrateEffect(effect);}
        return copy;
    }

    /** Change only fields defined by the playback schema; extension data may contain arbitrary strings. */
    static void upgradeSources(JSONObject prefs, CatalogIds ids, Set<String> profiles, Set<String> assets)
            throws JSONException, IOException {
        for (String field : new String[]{"engineProfileId","exhaustProfileId","playbackEngineProfileId","playbackExhaustProfileId"})
            upgradeField(prefs, field, ids, profiles, true);
        JSONObject numbers = prefs.optJSONObject("numbers");
        if (numbers != null) for (String channel : new String[]{"engine","exhaust"}) {
            JSONObject original = numbers.optJSONObject(channel);
            if (original == null) continue;
            JSONObject updated = new JSONObject();
            Iterator<String> keys = original.keys();
            while (keys.hasNext()) {
                String key = keys.next(), target = ids.profile(key, profiles);
                if (updated.has(target) && !updated.get(target).equals(original.get(key)))
                    throw new IOException("이전 음원 번호가 중복됩니다");
                updated.put(target, original.get(key));
            }
            numbers.put(channel, updated);
        }
        JSONObject effects = prefs.optJSONObject("effects");
        if (effects == null) return;
        for (String effectId : LabMixer.IDS) {
            JSONObject effect = effects.optJSONObject(effectId);
            if (effect == null) continue;
            upgradeField(effect, "profileId", ids, profiles, true);
            upgradeField(effect, "assetId", ids, assets, false);
            upgradeList(effect.optJSONArray("stockAssetIds"), ids, assets, false);
            JSONObject groups = effect.optJSONObject("stockSizeGroups");
            if (groups != null) {
                Iterator<String> keys = groups.keys();
                while (keys.hasNext()) upgradeList(groups.optJSONArray(keys.next()), ids, assets, false);
            }
            JSONObject rule = effect.optJSONObject("shiftRule");
            if (rule != null) upgradeList(rule.optJSONArray("sourceProfileIds"), ids, profiles, true);
        }
    }

    private static void upgradeField(JSONObject row, String key, CatalogIds ids, Set<String> available, boolean profile)
            throws JSONException {
        Object value = row.opt(key);
        if (value instanceof String)
            row.put(key, profile ? ids.profile((String)value, available) : ids.asset((String)value, available));
    }

    private static void upgradeList(JSONArray list, CatalogIds ids, Set<String> available, boolean profile)
            throws JSONException {
        if (list == null) return;
        for (int i = 0; i < list.length(); i++) {
            Object value = list.opt(i);
            if (value instanceof String)
                list.put(i, profile ? ids.profile((String)value, available) : ids.asset((String)value, available));
        }
    }

    private static boolean nullValue(Object value){return value==null||value==JSONObject.NULL;}
    private static boolean flagValue(Object value){return nullValue(value)||value instanceof Boolean;}
    private static boolean validRpm(Object value){if(!(value instanceof Number))return false;double rpm=((Number)value).doubleValue();return !Double.isNaN(rpm)&&!Double.isInfinite(rpm)&&rpm>=0;}
    private static boolean validIds(Object value)throws JSONException {
        if(!(value instanceof JSONArray))return false;JSONArray ids=(JSONArray)value;
        for(int n=0;n<ids.length();n++)if(!(ids.opt(n) instanceof String)||ids.optString(n).length()==0)return false;
        return true;
    }
    private static boolean legacyRuleValue(Object value)throws JSONException {
        if(nullValue(value))return true;
        if(!(value instanceof JSONObject))return false;JSONObject rule=(JSONObject)value;
        return rule.length()==3&&validRpm(rule.opt("minRpm"))&&rule.opt("onGearDownToo") instanceof Boolean&&validIds(rule.opt("sourceProfileIds"));
    }
    private static boolean ruleValue(Object value)throws JSONException {
        if(nullValue(value))return true;
        if(!(value instanceof JSONObject))return false;JSONObject rule=(JSONObject)value;
        if(!rule.isNull("minRpm")&&!validRpm(rule.opt("minRpm")))return false;
        if(!rule.isNull("onGearDownToo")&&!(rule.opt("onGearDownToo") instanceof Boolean))return false;
        return rule.isNull("sourceProfileIds")||validIds(rule.opt("sourceProfileIds"));
    }
    /** Historical authoring records describe sources, not controls consumed by
     * the renderer. Recognize their typed shape, never an encoded old key. */
    private static void stripAuthoring(JSONObject copy)throws JSONException,IOException {
        ArrayList<String> remove=new ArrayList<String>();Iterator<String> keys=copy.keys();
        while(keys.hasNext()){
            String key=keys.next();Object value=copy.opt(key);if(!(value instanceof JSONObject))continue;JSONObject row=(JSONObject)value;
            boolean selection=key.equals("stockPreset")&&row.opt("carId") instanceof String&&row.opt("configurationId") instanceof String&&row.opt("version") instanceof Number&&row.has("initializedFrom")&&row.has("reasons")&&row.has("suboptionVersion")&&row.has("equipmentSourceSha256");
            boolean source=row.opt("schemaVersion") instanceof Number&&row.opt("policyId") instanceof String&&row.opt("carId") instanceof String&&row.opt("sourceFiles") instanceof JSONArray&&row.opt("material") instanceof JSONObject&&row.opt("originalEventEvaluatorReproduced") instanceof Boolean;
            if(selection||source)remove.add(key);
        }
        // Only the complete historical authoring shape admits its old init flag.
        // A similarly named extension flag without that context stays untouched.
        if(!remove.isEmpty()){
            ArrayList<String> flags=new ArrayList<String>();keys=copy.keys();
            while(keys.hasNext()){String key=keys.next();if(!key.equals("shiftInitialized")&&key.endsWith("ShiftInitialized")&&copy.opt(key) instanceof Boolean)flags.add(key);}
            if(!copy.has("shiftInitialized")){
                if(flags.size()>1)throw new IOException("이전 프로필 초기화 상태가 중복됩니다");
                if(flags.size()==1)copy.put("shiftInitialized",copy.opt(flags.get(0)));
            }
            for(String key:flags)copy.remove(key);
        }
        for(String key:remove)copy.remove(key);
    }
    private static void migrateEffect(JSONObject effect)throws JSONException,IOException {
        ArrayList<String> flags=new ArrayList<String>(),rules=new ArrayList<String>();
        Iterator<String> keys=effect.keys();
        while(keys.hasNext()){
            String key=keys.next();Object value=effect.opt(key);
            if(!key.equals(SHIFT)&&key.endsWith("Shift")){
                if(!flagValue(value))throw new IOException("이전 변속 설정 형식 확인 필요");
                flags.add(key);
            }
            if(!key.equals(RULE)&&key.endsWith("ShiftRule")){
                if(!legacyRuleValue(value))throw new IOException("이전 변속 규칙 형식 확인 필요");
                rules.add(key);
            }
        }
        if(effect.has(SHIFT)&&!flagValue(effect.opt(SHIFT)))throw new IOException("변속 설정 형식 확인 필요");
        if(effect.has(RULE)&&!ruleValue(effect.opt(RULE)))throw new IOException("변속 규칙 형식 확인 필요");
        if(!effect.has(SHIFT)){
            if(flags.size()>1)throw new IOException("이전 변속 설정이 중복됩니다");
            if(flags.size()==1)effect.put(SHIFT,LabLibrary.copyValue(effect.opt(flags.get(0))));
        }
        if(!effect.has(RULE)){
            if(rules.size()>1)throw new IOException("이전 변속 규칙이 중복됩니다");
            if(rules.size()==1)effect.put(RULE,LabLibrary.copyValue(effect.opt(rules.get(0))));
        }
        for(String key:flags)effect.remove(key);
        for(String key:rules)effect.remove(key);
    }
}
