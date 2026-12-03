package com.grandeur5w.activesound;
import android.content.*;
/** Installer handshake is read-only and protected by android.permission.DUMP in the manifest. */
public final class PackVerificationReceiver extends BroadcastReceiver {
 static final String ACTION="com.grandeur5w.activesound.VERIFY_SOUND_PACK";
 static boolean valid(Intent i){if(i==null||!ACTION.equals(i.getAction()))return false;String token=i.getStringExtra("token"),op=i.getStringExtra("operation"),location=i.getStringExtra("location");return token!=null&&token.matches("[a-f0-9]{32}")&&("probe".equals(op)||"verify".equals(op))&&("upgrade".equals(location)||"usb0".equals(location));}
 @Override public void onReceive(Context c,Intent i){if(isOrderedBroadcast()){setResultCode(0);setResultData("REJECTED");}if(!valid(i)||!new ComponentName(c,PackVerificationReceiver.class).equals(i.getComponent()))return;Intent service=new Intent(c,PackVerificationService.class).setAction(ACTION).putExtra("token",i.getStringExtra("token")).putExtra("operation",i.getStringExtra("operation")).putExtra("location",i.getStringExtra("location"));try{if(c.startService(service)!=null&&isOrderedBroadcast()){setResultCode(-1);setResultData("ENQUEUED");}}catch(Exception e){android.util.Log.e("ASD_PACK_VERIFY","service_start_failed token="+i.getStringExtra("token"));}}
}
