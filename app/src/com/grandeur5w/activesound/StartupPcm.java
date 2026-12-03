package com.grandeur5w.activesound;
import java.util.concurrent.atomic.AtomicBoolean;
import java.io.IOException;
/** Generate the complete first native buffer before play, retaining every DSP
 * sample in order. No throwaway render/restart and no change to the live queue. */
final class StartupPcm {
 static final int BLOCK_FRAMES=256,FADE_FRAMES=960;
 interface Renderer{void render(short[] output,int frames);}
 interface Output{int write(short[] pcm,int offset,int count);void play();}
 interface Priority{int current();}
 static final int CANCELLED=-1;
 static int fade(short[] pcm,int frames,int position){
  if(frames<0||frames>pcm.length/2||position<0)throw new IllegalArgumentException("PCM fade bounds");
  for(int n=0;n<frames&&position<FADE_FRAMES;n++,position++)for(int ch=0;ch<2;ch++)pcm[n*2+ch]=(short)(pcm[n*2+ch]*(position/(double)FADE_FRAMES));
  return Math.min(FADE_FRAMES,position);
 }
 static int prepare(short[] destination,short[] scratch,AtomicBoolean active,Renderer renderer){
  if(destination==null||destination.length==0||(destination.length&1)!=0||scratch==null||scratch.length<BLOCK_FRAMES*2||active==null||renderer==null)throw new IllegalArgumentException("PCM prime bounds");
  int total=destination.length/2,complete=0,fade=0;
  while(complete<total&&active.get()){
   int frames=Math.min(BLOCK_FRAMES,total-complete);renderer.render(scratch,frames);
   if(!active.get())break;
   fade=fade(scratch,frames,fade);System.arraycopy(scratch,0,destination,complete*2,frames*2);complete+=frames;
  }
  return complete;
 }
 /** Full prefill, then a fresh priority check, then play. Never play a partial
  * buffer or a cancelled/deferred attempt. Actual stream policy remains external. */
 static int start(short[] pcm,AtomicBoolean active,Output output,Priority priority)throws IOException{
  if(pcm==null||pcm.length==0||(pcm.length&1)!=0||active==null||output==null||priority==null)throw new IllegalArgumentException("PCM start bounds");
  int offset=0;while(active.get()&&offset<pcm.length){int count=output.write(pcm,offset,pcm.length-offset);if(count<=0||(count&1)!=0||count>pcm.length-offset)throw new IOException("PCM priming failed");offset+=count;}
  if(!active.get())return CANCELLED;int current=priority.current();if(current!=0)return current;
  if(!active.get())return CANCELLED;output.play();return 0;
 }
 private StartupPcm(){}
}
