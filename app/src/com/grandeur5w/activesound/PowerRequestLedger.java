package com.grandeur5w.activesound;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;

/** At-most-once reservation of the last64 UUIDs. Commit BEFORE any non-idempotent toggle. */
final class PowerRequestLedger {
    static final int NEW=1,DUPLICATE=0,FAILED=-1,LIMIT=64;
    private static final Object LOCK=new Object();
    private PowerRequestLedger() {}
    static int claim(Context context,String id) {
        synchronized(LOCK){
            try{
                SharedPreferences preferences=context.getSharedPreferences("power_control_v1",0);
                String encoded=preferences.getString("request_ids","");
                if(encoded==null||encoded.length()>LIMIT*37-1)return FAILED;
                ArrayList<String> ids=new ArrayList<String>();
                if(encoded.length()>0){
                    for(String saved:encoded.split("\\n",-1)){
                        if(!saved.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))return FAILED;
                        if(saved.equals(id))return DUPLICATE;ids.add(saved);
                    }
                    if(ids.size()>LIMIT)return FAILED;
                }
                if(ids.size()==LIMIT)ids.remove(0);ids.add(id);
                StringBuilder updated=new StringBuilder();
                for(String saved:ids){if(updated.length()>0)updated.append('\n');updated.append(saved);}
                return preferences.edit().putString("request_ids",updated.toString()).commit()?NEW:FAILED;
            }catch(RuntimeException unavailable){return FAILED;}
        }
    }
}
