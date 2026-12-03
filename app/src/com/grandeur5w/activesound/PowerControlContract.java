package com.grandeur5w.activesound;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import java.util.Locale;

/** Versioned same-signature control. Results describe requests, not audible output. */
public final class PowerControlContract {
    public static final int VERSION=1;
    public static final long MAX_AGE_MS=10000L;
    public static final String PERMISSION="com.grandeur5w.activesound.permission.CONTROL_POWER";
    public static final String TOGGLE="com.grandeur5w.activesound.action.TOGGLE_POWER";
    public static final String RESULT="com.grandeur5w.activesound.action.POWER_RESULT";
    public static final String RECEIVER="com.grandeur5w.activesound.PowerControlReceiver";
    public static final String RESULT_PACKAGE="com.grandeur5w.modecontrol";
    public static final String RESULT_RECEIVER=RESULT_PACKAGE+".SoundToggleResultReceiver";
    public static final String EXTRA_VERSION="control_version", EXTRA_ID="request_id", EXTRA_ELAPSED="request_elapsed_ms";
    private PowerControlContract() {}
    static String requestId(Intent request) {
        if(request==null)return null;
        try {
            if(request.getIntExtra(EXTRA_VERSION,-1)!=VERSION)return null;
            String id=request.getStringExtra(EXTRA_ID);
            if(id==null||!id.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))return null;
            return id.toLowerCase(Locale.US);
        }catch(RuntimeException malformed){return null;}
    }
    static long issuedAt(Intent request) {
        try{return request.getLongExtra(EXTRA_ELAPSED,-1L);}catch(RuntimeException malformed){return -1L;}
    }
    static boolean fresh(long issued,long now) {return issued>=0&&now>=issued&&now-issued<=MAX_AGE_MS;}
    static void result(Context context,String id,long issued,String outcome,EngineStatus status) {
        if(id==null)return;
        Intent reply=new Intent().setComponent(new ComponentName(RESULT_PACKAGE,RESULT_RECEIVER)).setAction(RESULT)
            .putExtra(EXTRA_VERSION,VERSION).putExtra(EXTRA_ID,id).putExtra(EXTRA_ELAPSED,issued)
            .putExtra("result_elapsed_ms",SystemClock.elapsedRealtime()).putExtra("outcome",outcome)
            .putExtra("running",status.running).putExtra("preparing",status.preparing).putExtra("message",status.message);
        // No caller-controlled target or implicit broadcast. Both apps must hold the signature permission.
        try{context.sendBroadcast(reply,PERMISSION);}catch(RuntimeException unavailable){/* Control already settled; no retry or auto-ON. */}
    }
}
