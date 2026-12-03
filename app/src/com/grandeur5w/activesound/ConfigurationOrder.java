package com.grandeur5w.activesound;

import org.json.*;
import java.util.*;

/** Display built-in configurations first and keep custom configurations in catalog order. */
final class ConfigurationOrder {
    private static final String[] SUFFIXES = {":studio-original", ":studio-type-01", ":studio-type-02"};
    private static final String[] LABELS = {"기본", "사운드 타입 01", "사운드 타입 02"};

    static int rank(String id) {
        if (id != null) for (int i = 0; i < SUFFIXES.length; i++)
            if (id.endsWith(SUFFIXES[i])) return i;
        return SUFFIXES.length;
    }

    static String label(String id, String fallback) {
        int rank = rank(id);
        return rank < LABELS.length ? LABELS[rank] : fallback;
    }

    static JSONArray sorted(JSONArray input) throws JSONException {
        ArrayList<JSONObject> rows = new ArrayList<JSONObject>();
        for (int i = 0; i < input.length(); i++) rows.add(input.getJSONObject(i));
        Collections.sort(rows, new Comparator<JSONObject>() {
            public int compare(JSONObject a, JSONObject b) { return rank(a.optString("id")) - rank(b.optString("id")); }
        });
        JSONArray result = new JSONArray();
        for (JSONObject row : rows) result.put(row);
        return result;
    }
}
