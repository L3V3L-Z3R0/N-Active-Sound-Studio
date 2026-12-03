package com.grandeur5w.activesound;

/** Block-only JNI. PCM owners retain malloc buffers; no file or Binder I/O on the audio thread. */
final class NativeAudio {
 static final boolean AVAILABLE;static final String FAILURE;
 static volatile boolean forceJava;
 static {boolean ready=false;String error="";try{String path=System.getProperty("asd.native.path");if(path==null)System.loadLibrary("asd_dsp");else System.load(path);ready=initialize();if(!ready)error="native field contract";}catch(LinkageError e){error=e.toString();}catch(SecurityException e){error=e.toString();}AVAILABLE=ready;FAILURE=error;}
 static boolean enabled(){return AVAILABLE&&!forceJava;}
 private static native boolean initialize();
 static native void stemEnvelope(double[] state,double[] samples,float[] output,int offset,int frames);
 static native void mix(double[] state,double[][] channels,short[] output,int frames,PartitionedConvolver convolver,double[] metrics);
 static native void shots(LabMixer.Shot[] active,int count,double[][] channels,int frames);
 static native java.nio.ByteBuffer createVoiceInfo(LabDSP.Voice voice);
 static native java.nio.ByteBuffer createSweepInfo(Granular.Sweep sweep);
 static native void bank(LabDSP.Bank bank,int frames,double rpm,double target,double smoothing,double[] output);
 static native void decodeAdpcm(byte[] raw,int offset,int bytes,int alignment,float[] output);
 static native java.nio.ByteBuffer decodeBankAdpcm(byte[] raw,int offset,int bytes,int alignment,int frames,int fade,double gain);
 static native double peakPcm(java.nio.ByteBuffer buffer);
 static native void scalePcm(java.nio.ByteBuffer buffer,double factor);
 static native void fftKernels(float[] real,float[] imag,int count);
 static native java.nio.ByteBuffer createConvolutionTail(float[] left,float[] right,int offset);
 static native void convolve(PartitionedConvolver convolver);
 static native java.nio.ByteBuffer allocateFloats(float[] data);
 static native java.nio.ByteBuffer allocateInts(int[] data);
 static native void release(java.nio.ByteBuffer buffer);
 static native int cpuGroup(int ownTid);
 static native int cpuGroupTask(int pid,int tid);
 static void prepare(LabDSP.Bank bank){if(!enabled()||bank.nativePrepared)return;for(LabDSP.Voice v:bank.voices)if(v.nativePcm==null){v.nativeOwner=new NativeStorage(v.pcm);v.nativePcm=v.nativeOwner.buffer;}if(bank.granular!=null)for(Granular.Sweep s:bank.granular.sweeps)if(s.nativePcm==null){s.nativeOwners=new NativeStorage[]{new NativeStorage(s.pcm),new NativeStorage(s.markers),new NativeStorage(s.rpms),new NativeStorage(s.thresholds)};s.nativePcm=s.nativeOwners[0].buffer;s.nativeMarkers=s.nativeOwners[1].buffer;s.nativeRpms=s.nativeOwners[2].buffer;s.nativeThresholds=s.nativeOwners[3].buffer;}for(LabDSP.Voice v:bank.voices)if(v.nativeInfo==null){v.nativeInfoOwner=new NativeStorage(createVoiceInfo(v));v.nativeInfo=v.nativeInfoOwner.buffer;}
 if(bank.granular!=null)for(Granular.Sweep s:bank.granular.sweeps)if(s.nativeInfo==null){s.nativeInfoOwner=new NativeStorage(createSweepInfo(s));s.nativeInfo=s.nativeInfoOwner.buffer;}
 bank.nativePrepared=true;}
 /** Drop only redundant managed PCM after the identical malloc copy is ready. Java fallback loaders retain arrays. */
 static void compactVoice(LabDSP.Voice v){if(!enabled()||v.pcm==null)return;if(v.nativePcm==null){v.nativeOwner=new NativeStorage(v.pcm);v.nativePcm=v.nativeOwner.buffer;}v.pcm=null;}
 static void compactSweep(Granular.Sweep s){if(!enabled()||s.pcm==null)return;if(s.nativePcm==null){s.nativeOwners=new NativeStorage[]{new NativeStorage(s.pcm),new NativeStorage(s.markers),new NativeStorage(s.rpms),new NativeStorage(s.thresholds)};s.nativePcm=s.nativeOwners[0].buffer;s.nativeMarkers=s.nativeOwners[1].buffer;s.nativeRpms=s.nativeOwners[2].buffer;s.nativeThresholds=s.nativeOwners[3].buffer;}s.pcm=null;}
 static LabDSP.Bank compact(LabDSP.Bank b){if(enabled()){prepare(b);for(LabDSP.Voice v:b.voices)compactVoice(v);if(b.granular!=null)for(Granular.Sweep s:b.granular.sweeps)compactSweep(s);b.nativeResident=true;}return b;}
 static long pcmBytes(LabDSP.Bank b){long n=0;for(LabDSP.Voice v:b.voices)n+=v.nativePcm!=null?v.nativePcm.capacity():v.pcm.length*4L;if(b.granular!=null)for(Granular.Sweep s:b.granular.sweeps)n+=s.nativePcm!=null?s.nativePcm.capacity():s.pcm.length*4L;return n;}
 static long managedPcmBytes(LabDSP.Bank b){long n=0;for(LabDSP.Voice v:b.voices)if(v.pcm!=null)n+=v.pcm.length*4L;if(b.granular!=null)for(Granular.Sweep s:b.granular.sweeps)if(s.pcm!=null)n+=s.pcm.length*4L;return n;}
 static native void clearConvolution(PartitionedConvolver c);
 private NativeAudio(){}
}
