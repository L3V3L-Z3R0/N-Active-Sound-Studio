package com.grandeur5w.activesound;
import java.util.LinkedHashMap;import java.util.Map;
/** PCM is read-only; every mixer receives fresh cursors/envelopes. Bound retained PCM, not model count. */
final class PreparedSounds {
 static final long LIMIT=16L*1024*1024;private long bytes,revision=-1;long hits,misses;
 private final LinkedHashMap<String,Object> values=new LinkedHashMap<String,Object>(16,.75f,true);
 synchronized void generation(long current){if(current!=revision){values.clear();bytes=0;revision=current;}}
 synchronized Object get(String key){Object value=values.get(key);if(value==null)misses++;else hits++;return value;}
 synchronized void put(String key,Object value){long size=size(value);if(size>LIMIT)return;Object old=values.remove(key);if(old!=null)bytes-=size(old);while(bytes+size>LIMIT&&!values.isEmpty()){Map.Entry<String,Object> first=values.entrySet().iterator().next();bytes-=size(first.getValue());values.remove(first.getKey());}values.put(key,value);bytes+=size;}
 synchronized long bytes(){return bytes;}
 private static long size(Object value){if(value instanceof LabWave)return ((LabWave)value).pcm.length*4L;return NativeAudio.pcmBytes((LabDSP.Bank)value);}

 static LabDSP.Bank fresh(LabDSP.Bank original){NativeAudio.prepare(original);LabDSP.Bank bank=new LabDSP.Bank();bank.nativePrepared=original.nativePrepared;bank.nativeResident=original.nativeResident;bank.id=original.id;bank.electric=original.electric;bank.idle=original.idle;bank.low=original.low;bank.high=original.high;bank.curveX=original.curveX;bank.curveY=original.curveY;bank.crossfadeWidth=original.crossfadeWidth;bank.sourceSettings=original.sourceSettings;bank.loadResponse=original.loadResponse;bank.granular=original.granular==null?null:original.granular.fresh();bank.voices=new LabDSP.Voice[original.voices.length];bank.activeVoices=new LabDSP.Voice[original.voices.length];for(int i=0;i<bank.voices.length;i++){LabDSP.Voice src=original.voices[i],v=new LabDSP.Voice();v.id=src.id;v.role=src.role;v.pcm=src.pcm;v.nativePcm=src.nativePcm;v.nativeOwner=src.nativeOwner;v.nativeInfoOwner=src.nativeInfoOwner;v.nativeInfo=src.nativeInfo;v.rate=src.rate;v.start=src.start;v.end=src.end;v.pos=v.start;v.rpm=src.rpm;v.gain=src.gain;bank.voices[i]=v;}return bank;}
}
