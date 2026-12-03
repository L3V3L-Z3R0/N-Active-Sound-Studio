package com.grandeur5w.activesound;
import android.app.*;import android.content.*;import android.os.*;
/** Owns preparation and output. A sticky restart can only prepare. */
public final class PortService extends Service{
 static final String PREPARE="com.grandeur5w.activesound.PREPARE_ON_WAKE";
 private StudioTransport transport;
 private final Handler handler=new Handler();private int latestStart;private PortSession ownedSession;
 private boolean watchWake;
 private final BroadcastReceiver displayWake=new BroadcastReceiver(){public void onReceive(Context c,Intent i){
  if(watchWake&&Intent.ACTION_SCREEN_ON.equals(i.getAction())){
   android.util.Log.i("ASD_WAKE","음원 준비 요청 · 화면 복귀");
   PortController.get(PortService.this).requestStartupPreparation();
  }
 }};
 private final Runnable monitor=new Runnable(){public void run(){
  PortController c=PortController.get(PortService.this);
  if(!watchWake&&c.session==null&&!c.on&&!c.loading&&!c.inputRequested){stopForeground(true);stopSelfResult(latestStart);return;}
  if(!watchWake)handler.postDelayed(this,500);
 }};
 @Override public void onCreate(){super.onCreate();registerReceiver(displayWake,new IntentFilter(Intent.ACTION_SCREEN_ON));}
 @Override public IBinder onBind(Intent i){if(transport==null)transport=new StudioTransport(this);return transport.binder();}
 @Override public int onStartCommand(Intent i,int flags,int id){
  latestStart=id;PortController c=PortController.get(this);ownedSession=c.session;watchWake=c.vehicleHardware;
  Intent open=new Intent(this,StudioActivity.class);
  Notification n=new Notification.Builder(this).setSmallIcon(android.R.drawable.ic_media_play)
   .setContentTitle(EnglishUi.text("N 액티브 사운드 스튜디오")).setContentText(EnglishUi.text("시동 음원 준비 · 사운드는 앱에서 ON/OFF"))
   .setContentIntent(PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_UPDATE_CURRENT)).setOngoing(true).build();
  startForeground(104,n);
  if(watchWake&&(i==null||PREPARE.equals(i.getAction())))c.requestStartupPreparation();
  else if(i!=null&&PowerControlContract.TOGGLE.equals(i.getAction())){
   String request=PowerControlContract.requestId(i);
   if(request!=null)c.protectedToggle(request,PowerControlContract.issuedAt(i));
  }
  handler.removeCallbacks(monitor);
  if(!watchWake)handler.postDelayed(monitor,1000);
  return watchWake?START_STICKY:START_NOT_STICKY;
 }
 @Override public void onDestroy(){handler.removeCallbacks(monitor);unregisterReceiver(displayWake);if(transport!=null)transport.close();PortController c=PortController.get(this);if(ownedSession!=null&&c.session==ownedSession&&!ownedSession.finished)c.dispatch("power",off());super.onDestroy();}
 @Override public void onTaskRemoved(Intent i){PortController c=PortController.get(this);c.dispatch("power",off());c.stopVehicleInput();if(!watchWake)stopSelf();}
 private org.json.JSONObject off(){org.json.JSONObject j=new org.json.JSONObject();try{j.put("on",false);}catch(Exception ignored){}return j;}
}
