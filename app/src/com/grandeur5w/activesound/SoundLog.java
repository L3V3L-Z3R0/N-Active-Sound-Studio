package com.grandeur5w.activesound;
import android.content.Context;
import android.os.SystemClock;
import java.io.*;
import java.util.ArrayDeque;
import org.json.JSONObject;
/** Encode each event once. The disk worker only copies immutable UTF-8 byte arrays. */
final class SoundLog {
 private final Context context;
 private static final java.util.concurrent.ThreadPoolExecutor IO=new java.util.concurrent.ThreadPoolExecutor(1,1,0,java.util.concurrent.TimeUnit.MILLISECONDS,new java.util.concurrent.ArrayBlockingQueue<Runnable>(1),new java.util.concurrent.ThreadFactory(){public Thread newThread(Runnable r){Thread t=new Thread(r,"asd-runtime-log");t.setDaemon(true);return t;}},new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());
 private static volatile SoundLog latest;
 private static final byte[] COMMA={','},DIAGNOSTICS=utf8("],\"diagnostics\":["),END=utf8("]}");
 private File directory,temp,target;private boolean resolved;private byte[] savedImportant;
 private final ArrayDeque<byte[]> recent=new ArrayDeque<byte[]>(),important=new ArrayDeque<byte[]>();
 final String file;private final byte[] prefix;
 private static byte[] utf8(String s){try{return s.getBytes("UTF-8");}catch(java.io.UnsupportedEncodingException impossible){throw new AssertionError(impossible);}}
 SoundLog(Context c){context=c;file="engine-"+System.currentTimeMillis()+"-"+System.nanoTime()+".jsonl";prefix=utf8("{\"session\":"+JSONObject.quote(file)+",\"events\":[");latest=this;}
 synchronized void text(String event,String text){JSONObject data=new JSONObject();try{data.put("text",text);}catch(Exception ignored){}event(event,data);}
 synchronized void event(String event,JSONObject data){try{
  JSONObject record=new JSONObject();record.put("event",event).put("data",data).put("elapsed_ns",SystemClock.elapsedRealtimeNanos()).put("wall_ms",System.currentTimeMillis()).put("version","0.10.24-runtime");
  String line=record.toString();byte[] encoded=utf8(line);
  if(event.startsWith("port_output_")||event.startsWith("port_priority_")||event.equals("rev_guard_state")){important.addLast(encoded);while(important.size()>24)important.removeFirst();}
  // Full ordinary state remains in current.json. Avoid duplicating its large payload through logcat.
  if(!event.equals("runtime_state"))android.util.Log.i("ASD_RUNTIME",line);
  recent.addLast(encoded);while(recent.size()>32)recent.removeFirst();if(latest!=this)return;
  final byte[][] lines=recent.toArray(new byte[recent.size()][]),milestones=important.toArray(new byte[important.size()][]);
  IO.execute(new Runnable(){public void run(){writeSnapshot(lines,milestones);}});
 }catch(Exception ignored){}}
 /** No encoders, strings, combined document buffers or per-write allocations here. */
 static void writeBytes(OutputStream out,byte[] prefix,byte[][] lines,byte[][] milestones,boolean diagnostics)throws IOException{
  out.write(prefix);for(int i=0;i<lines.length;i++){if(i>0)out.write(COMMA);out.write(lines[i]);}
  if(diagnostics){out.write(DIAGNOSTICS);for(int i=0;i<milestones.length;i++){if(i>0)out.write(COMMA);out.write(milestones[i]);}}out.write(END);
 }
 private void writeSnapshot(byte[][] lines,byte[][] milestones){try{
  if(latest!=this)return;
  if(!resolved){resolved=true;File base=context.getExternalFilesDir(null);if(base!=null){directory=new File(base,"runtime");temp=new File(directory,"current.tmp");target=new File(directory,"current.json");}}
  if(directory==null)return;if(!directory.isDirectory()&&!directory.mkdirs()){android.util.Log.w("ASD_RUNTIME","runtime directory unavailable");return;}
  FileOutputStream out=new FileOutputStream(temp);try{writeBytes(out,prefix,lines,milestones,true);}finally{out.close();}
  if(latest!=this){temp.delete();return;}if(!temp.renameTo(target))temp.delete();
  if(milestones.length>0&&savedImportant!=milestones[milestones.length-1]){File lastTemp=new File(directory,"output-last.tmp"),last=new File(directory,"output-last.json");try{FileOutputStream critical=new FileOutputStream(lastTemp);try{writeBytes(critical,prefix,milestones,milestones,false);}finally{critical.close();}if(lastTemp.renameTo(last))savedImportant=milestones[milestones.length-1];else lastTemp.delete();}catch(IOException ignored){lastTemp.delete();}}
 }catch(Exception e){android.util.Log.w("ASD_RUNTIME","snapshot write failed: "+e.getClass().getSimpleName());}}
}
