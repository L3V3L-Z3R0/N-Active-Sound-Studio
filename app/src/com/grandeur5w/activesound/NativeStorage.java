package com.grandeur5w.activesound;
import java.nio.ByteBuffer;
/** Owns malloc memory, including on API19 where allocateDirect is backed by a Java byte[].
 * Every voice/sweep clone retains this owner; release runs after the last clone is collected. */
final class NativeStorage {
 final ByteBuffer buffer;
 NativeStorage(ByteBuffer owned){buffer=owned;if(buffer==null)throw new OutOfMemoryError("Native convolution plan");}
 NativeStorage(byte[] raw,int offset,int bytes,int alignment,int frames,int fade,double gain){buffer=NativeAudio.decodeBankAdpcm(raw,offset,bytes,alignment,frames,fade,gain);if(buffer==null)throw new OutOfMemoryError("Native decoded PCM");}
 NativeStorage(float[] data){buffer=NativeAudio.allocateFloats(data);if(buffer==null)throw new OutOfMemoryError("Native PCM");}
 NativeStorage(int[] data){buffer=NativeAudio.allocateInts(data);if(buffer==null)throw new OutOfMemoryError("Native markers");}
 @Override protected void finalize()throws Throwable{try{if(buffer!=null)NativeAudio.release(buffer);}finally{super.finalize();}}
}
