package com.grandeur5w.activesound;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;

/** V039 boot and wake hints request silent preparation only. */
public final class StudioWakeReceiver extends BroadcastReceiver {
    static boolean isWake(String action) {
        return Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || "com.hkmc.intent.action.SYSTEM_POWERON".equals(action)
                || "com.mobis.intent.action.SCREEN_ON".equals(action);
    }

    static boolean isStorageWake(Intent intent) {
        if (intent == null || !Intent.ACTION_MEDIA_MOUNTED.equals(intent.getAction())) return false;
        Uri data=intent.getData();
        if(data==null||!"file".equals(data.getScheme()))return false;
        String path=data.getPath();
        return "/storage/upgrade".equals(path)||"/storage/usb0".equals(path);
    }

    @Override public void onReceive(Context context, Intent intent) {
        if(intent==null||(!isWake(intent.getAction())&&!isStorageWake(intent))||!new Profile().matches)return;
        try{
            context.startService(new Intent(context,PortService.class).setAction(PortService.PREPARE));
            Log.i("ASD_WAKE","음원 준비 요청 · "+intent.getAction());
        }catch(RuntimeException failure){Log.w("ASD_WAKE","음원 준비 서비스 시작 실패",failure);}
    }
}
