package com.grandeur5w.activesound;
import android.content.Context;import android.net.*;import android.os.*;import java.io.*;import java.lang.reflect.*;import java.security.*;
/** Own render task only. No realtime/global policy changes; no sample-thread IPC. */
final class RenderCpuScope implements Runnable {
 final Context context;final int pid,tid;final SoundLog log;volatile boolean closed,acquired;volatile int group=-1,claims,failures;volatile String status="pending";Thread worker;
 volatile String error="",mixerError="";volatile int audioSession;volatile MixerCpuScope mixerScope;long nextMixerAttempt;static volatile boolean rpcBusy;static File helper;static String boot;
 RenderCpuScope(Context c,int task,SoundLog l){context=c;pid=android.os.Process.myPid();tid=task;log=l;}
 void start(){worker=new Thread(this,"asd-cpu-scope");worker.setDaemon(true);worker.start();}
 void outputReady(int session){audioSession=session;}
 static synchronized boolean enterRpc(){if(rpcBusy)return false;rpcBusy=true;return true;}
 static synchronized void leaveRpc(){rpcBusy=false;}
 static void policy(int tid,int value)throws Exception{Method method=android.os.Process.class.getDeclaredMethod("setThreadGroup",int.class,int.class);method.invoke(null,tid,value);}
 public void run(){try{
  android.os.Process.setThreadPriority(0);
  while(!closed){group=NativeAudio.cpuGroup(tid);if(group<0){status="unavailable";break;}
   if(group==1){try{policy(tid,2);}catch(Exception ignored){}group=NativeAudio.cpuGroup(tid);
    if(group==1&&!closed&&enterRpc())try{claim();}catch(Exception e){failures++;error=e.getClass().getSimpleName()+": "+e.getMessage();status=e.getClass().getSimpleName();}finally{leaveRpc();}
    group=NativeAudio.cpuGroup(tid);if(group==2){acquired=true;claims++;status="root";}else if(group==1)status="apps";else status="foreign";
   }else if(group==2)status="root";else{status="foreign";break;}
   if(group==2&&audioSession>0&&!closed){if(mixerScope!=null&&!mixerScope.refresh()){mixerScope=null;nextMixerAttempt=SystemClock.elapsedRealtime()+15000;}if(mixerScope==null&&SystemClock.elapsedRealtime()>=nextMixerAttempt&&enterRpc())try{mixerScope=MixerCpuScope.start(context,pid,tid,audioSession);}catch(Exception e){mixerError=e.getClass().getSimpleName()+": "+e.getMessage();nextMixerAttempt=SystemClock.elapsedRealtime()+15000;}finally{leaveRpc();}}
   Thread.sleep(group==2?1000:15000);
  }
 }catch(InterruptedException stopped){}catch(Exception e){status=e.getClass().getSimpleName();failures++;}}
 void close(){closed=true;if(worker!=null)worker.interrupt();try{group=NativeAudio.cpuGroup(tid);if(acquired&&group==2){policy(tid,1);group=NativeAudio.cpuGroup(tid);}status=group==1?"released":!acquired?"unchanged":"release-unconfirmed";}catch(Exception e){status="release-unconfirmed";}}
 static String text(File file)throws Exception{FileInputStream in=new FileInputStream(file);try{byte[] b=new byte[4096];int n=in.read(b);if(n<0||in.read()!=-1)throw new IOException("Owner read bounds");return new String(b,0,n,"UTF-8").trim();}finally{in.close();}}
 static String stamp(File file)throws Exception{String value=text(file);int end=value.lastIndexOf(')');if(end<0)throw new IOException("Owner task format");String[] fields=value.substring(end+2).split(" +");if(fields.length<20||!fields[19].matches("[0-9]+"))throw new IOException("Owner task stamp");return fields[19];}
 static String digest(File f)throws Exception{MessageDigest d=MessageDigest.getInstance("SHA-256");FileInputStream in=new FileInputStream(f);try{byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)d.update(b,0,n);}finally{in.close();}return SoundPack.hex(d.digest());}
 static synchronized File prepare(Context c)throws Exception{if(helper!=null)return helper;InputStream expected=c.getAssets().open("helpers/asd-cpu-owner.sha256");byte[] pin=new byte[65];int size;try{size=expected.read(pin);}finally{expected.close();}String sha=new String(pin,0,size,"UTF-8").trim();if(!sha.matches("[0-9a-f]{64}"))throw new IOException("CPU helper pin");
  File f=new File(c.getFilesDir(),"asd-cpu-owner-"+sha);if(!f.isFile()||!digest(f).equals(sha)){File temp=new File(c.getFilesDir(),"asd-cpu-owner.pending");InputStream in=c.getAssets().open("helpers/asd-cpu-owner");FileOutputStream out=new FileOutputStream(temp);try{byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}finally{in.close();out.close();}if(!digest(temp).equals(sha)||!temp.setExecutable(true,true)||!temp.renameTo(f))throw new IOException("CPU helper prepare");}if(!f.setExecutable(true,true))throw new IOException("CPU helper execute mode");
  boot=text(new File("/proc/sys/kernel/random/boot_id"));if(!boot.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"))throw new IOException("CPU boot identity");helper=f;return f;
 }
 void claim()throws Exception{File f=prepare(context);String main=stamp(new File("/proc/"+pid+"/stat")),task=stamp(new File("/proc/"+pid+"/task/"+tid+"/stat"));if(closed)return;
  if(!new Profile().rootVersionAllowed(rpc(new String[]{"version"}).trim()))throw new IOException("CPU root provider version");if(closed)return;
  String path=f.getAbsolutePath();if(!path.matches("/data/(data|user/0)/com\\.grandeur5w\\.activesound/files/asd-cpu-owner-[0-9a-f]{64}"))throw new IOException("CPU helper path");
  String command=path+" --claim "+boot+" "+pid+" "+tid+" "+main+" "+task+" "+SystemClock.elapsedRealtime();String reply=rpc(new String[]{"root","-c",command});if(!reply.contains("\"afterGroup\":2"))throw new IOException("CPU claim readback");
 }
 static void word(OutputStream out,int n)throws IOException{for(int shift=0;shift<32;shift+=8)out.write(n>>>shift&255);}
 static int word(InputStream in)throws IOException{int n=0;for(int shift=0;shift<32;shift+=8){int v=in.read();if(v<0)throw new EOFException();n|=v<<shift;}return n;}
 interface Connection extends Closeable{void connect()throws IOException;void timeout(int millis)throws IOException;OutputStream output()throws IOException;InputStream input()throws IOException;}
 static final class AndroidConnection implements Connection{final LocalSocket socket=new LocalSocket();public void connect()throws IOException{socket.connect(new LocalSocketAddress("/dev/nemesis.sock",LocalSocketAddress.Namespace.FILESYSTEM));}public void timeout(int millis)throws IOException{socket.setSoTimeout(millis);}public OutputStream output()throws IOException{return socket.getOutputStream();}public InputStream input()throws IOException{return socket.getInputStream();}public void close()throws IOException{socket.close();}}
 static String rpc(String[] args)throws Exception{return rpc(args,4096);}
 static String rpc(String[] args,int limit)throws Exception{return exchange(new AndroidConnection(),args,limit);}
 static String exchange(Connection socket,String[] args)throws Exception{return exchange(socket,args,4096);}
 static String exchange(Connection socket,String[] args,int limit)throws Exception{try{
  // V039/API19 does not create the native FD in setSoTimeout. Connect first.
  socket.connect();socket.timeout(1200);OutputStream out=socket.output();out.write(new byte[]{'N','E','M',1});word(out,0);word(out,args.length);for(String s:args){byte[] b=s.getBytes("UTF-8");if(b.length>=768)throw new IOException("CPU RPC argument");word(out,b.length);out.write(b);}out.flush();InputStream in=socket.input();int code=word(in),length=word(in);if(limit<1||limit>16384||length<0||length>limit)throw new IOException("CPU RPC bounds");byte[] b=new byte[length];for(int offset=0;offset<length;){int n=in.read(b,offset,length-offset);if(n<=0)throw new EOFException();offset+=n;}if(code!=0)throw new IOException("CPU RPC status "+code);return new String(b,"UTF-8");
 }finally{socket.close();}}
}
