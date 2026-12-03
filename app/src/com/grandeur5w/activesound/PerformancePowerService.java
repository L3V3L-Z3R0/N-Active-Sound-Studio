package com.grandeur5w.activesound;
import android.app.Service;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
/** Small, signature-protected dashboard endpoint. QUERY never initializes audio/catalog/CAN. */
public final class PerformancePowerService extends Service {
 static final String CLIENT="com.grandeur5w.performance";
 static final int VERSION=1,QUERY=1,SET=2,STATE=3;
 private final Messenger endpoint=new Messenger(new Handler(Looper.getMainLooper()){
  public void handleMessage(final Message m){
   if(m.replyTo==null)return;
   final Bundle data=m.getData();
   if(data.getInt("version",-1)!=VERSION)return;
   final String token=data.getString("token");
   final long issued=data.getLong("issued",-1);
   if(!validRequest(token,issued,SystemClock.elapsedRealtime()))return;
   if(m.what==QUERY){reply(m.replyTo,token,"STATE");return;}
   if(m.what!=SET||!data.containsKey("on"))return;
   final Messenger destination=m.replyTo;final boolean desired=data.getBoolean("on");
   PortController current=PortController.peek();
   if(!desired&&current==null){reply(destination,token,"UNCHANGED");return;}
   PortController.get(PerformancePowerService.this).performancePower(desired,token,issued,new PortController.PowerCompletion(){
    public void done(String outcome){reply(destination,token,outcome);}
   });
  }
 });
 static boolean validRequest(String token,long issued,long now){return token!=null&&token.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")&&PowerControlContract.fresh(issued,now);}
 private boolean allowed(int uid){
  try{PackageManager pm=getPackageManager();return uid==pm.getApplicationInfo(CLIENT,0).uid&&pm.checkSignatures(uid,android.os.Process.myUid())==PackageManager.SIGNATURE_MATCH;}catch(Exception e){return false;}
 }
 private void reply(Messenger destination,String token,String outcome){
  PortController c=PortController.peek();EngineStatus state=c==null?EngineStatus.idle():c.engineStatus;
  Message reply=Message.obtain(null,STATE);Bundle body=new Bundle();body.putInt("version",VERSION);body.putString("token",token);body.putString("outcome",outcome);
  body.putBoolean("on",state.running);body.putBoolean("preparing",state.preparing);body.putLong("observed",SystemClock.elapsedRealtime());
  String text=state.message==null?"":state.message;body.putString("message",text.substring(0,Math.min(160,text.length())));reply.setData(body);
  try{destination.send(reply);}catch(RemoteException ignored){}
 }
 private final IBinder guarded=new Binder(){
  @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
   if(!allowed(Binder.getCallingUid()))throw new SecurityException("N dashboard signature/UID required");
   return endpoint.getBinder().transact(code,data,reply,flags);
  }
 };
 @Override public IBinder onBind(Intent intent){return guarded;}
}
