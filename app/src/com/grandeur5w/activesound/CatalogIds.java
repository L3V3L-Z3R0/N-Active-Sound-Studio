package com.grandeur5w.activesound;

import android.content.res.AssetManager;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import org.json.*;

/** Exact upgrades supplied by the catalog publisher. Third-party catalogs can omit them. */
final class CatalogIds {
    static final CatalogIds EMPTY = new CatalogIds(Collections.<String,String>emptyMap(),
            Collections.<String,String>emptyMap(), Collections.<String,String>emptyMap(), Collections.<String>emptySet());
    private final Map<String,String> configurations, profiles, assets;

    private final Set<String> olderConfigurations;

    CatalogIds(Map<String,String> configurations, Map<String,String> profiles, Map<String,String> assets,
               Set<String> olderConfigurations) {
        this.configurations = configurations;
        this.profiles = profiles;
        this.assets = assets;
        this.olderConfigurations = olderConfigurations;
    }

    static CatalogIds load(AssetManager manager) throws Exception {
        InputStream input;
        try { input = manager.open("library/catalog-migration.json"); }
        catch (FileNotFoundException absent) { return EMPTY; }
        try {
            JSONObject data = new JSONObject(new String(LabWave.bytes(input), "UTF-8"));
            if (data.getInt("schemaVersion") != 1) throw new IOException("지원하지 않는 카탈로그 이전 형식");
            Map<String,String> configurations = index(data.getJSONObject("configuration"));
            Set<String> older = new HashSet<String>();
            JSONArray history = data.optJSONArray("olderConfigurations");
            if (history != null) for (int i = 0; i < history.length(); i++) {
                String key = history.getString(i);
                if (!configurations.containsKey(key) || !older.add(key))
                    throw new IOException("카탈로그 이전 순서 오류");
            }
            return new CatalogIds(configurations, index(data.getJSONObject("profile")), index(data.getJSONObject("asset")), older);
        } finally { input.close(); }
    }

    private static Map<String,String> index(JSONObject source) throws JSONException, IOException {
        Map<String,String> entries = new HashMap<String,String>();
        Iterator<String> keys = source.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            Object value = source.get(key);
            if (key.length() != 64 || !(value instanceof String) || ((String)value).length() == 0)
                throw new IOException("카탈로그 이전 표 형식 오류");
            entries.put(key, (String)value);
        }
        return entries;
    }

    static String fingerprint(String id) {
        try {
            return SoundPack.hex(MessageDigest.getInstance("SHA-256").digest(id.getBytes(Charset.forName("UTF-8"))));
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private static String resolve(String id, Map<String,String> aliases, Set<String> available) {
        if (id == null || id.length() == 0 || aliases.isEmpty() || available.contains(id)) return id;
        String target = aliases.get(fingerprint(id));
        return target != null && available.contains(target) ? target : id;
    }

    String configuration(String id, String car, Set<String> available) {
        String prefix = car + ":";
        if (id == null || !id.startsWith(prefix)) return id;
        String result = resolve(id, configurations, available);
        return result.startsWith(prefix) ? result : id;
    }

    int generation(String id) {
        return !olderConfigurations.isEmpty() && olderConfigurations.contains(fingerprint(id)) ? 0 : 1;
    }

    String profile(String id, Set<String> available) { return resolve(id, profiles, available); }
    String asset(String id, Set<String> available) { return resolve(id, assets, available); }
}
