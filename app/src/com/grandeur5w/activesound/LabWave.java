package com.grandeur5w.activesound;
import java.io.*;
import java.nio.*;
/** Exact mono decoder; original rate retained. No platform ADPCM dependency. */
final class LabWave {
 NativeStorage nativeOwner;java.nio.ByteBuffer nativePcm;
 void prepareNative(){if(NativeAudio.enabled()&&nativePcm==null){nativeOwner=new NativeStorage(pcm);nativePcm=nativeOwner.buffer;}}
 String identity;final float[] pcm; final int rate; final boolean adpcm;
 LabWave(float[] p,int r,boolean a){pcm=p;rate=r;adpcm=a;}
 static byte[] bytes(InputStream in)throws IOException{try{ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] t=new byte[16384];int n;while((n=in.read(t))>=0){b.write(t,0,n);if(b.size()>64*1024*1024)throw new IOException("WAV too large");}return b.toByteArray();}finally{in.close();}}
 static byte[] exactBytes(InputStream in,int size)throws IOException{if(size<1||size>64*1024*1024)throw new IOException("Asset size limit");try{byte[] result=new byte[size];int offset=0;while(offset<size){int n=in.read(result,offset,size-offset);if(n<0)throw new IOException("Truncated asset");if(n==0){int one=in.read();if(one<0)throw new IOException("Truncated asset");result[offset++]=(byte)one;}else offset+=n;}if(in.read()!=-1)throw new IOException("Asset size changed");return result;}finally{in.close();}}
 static int u16(ByteBuffer b,int p){return b.getShort(p)&65535;}
 static int cc(String s){return s.charAt(0)|s.charAt(1)<<8|s.charAt(2)<<16|s.charAt(3)<<24;}
 int frames(){return pcm!=null?pcm.length:nativePcm.capacity()/4;}
 static LabWave decode(byte[] raw)throws IOException{return decode(raw,false,0,1);}
 /** Bank-only entry: effects and Java reference decoding keep their managed PCM. */
 static LabWave decodeBank(byte[] raw,double ms,double gain)throws IOException{return decode(raw,true,ms,gain);}
 private static LabWave decode(byte[] raw,boolean bank,double ms,double gain)throws IOException{
  ByteBuffer b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);if(raw.length<12||b.getInt(0)!=cc("RIFF")||b.getInt(8)!=cc("WAVE"))throw new IOException("Invalid WAV");
  long end=(b.getInt(4)&0xffffffffL)+8;if(end>raw.length||end<12)throw new IOException("RIFF bounds");int f=-1,fs=0,d=-1,ds=0,fact=-1;
  for(int p=12;p+8<=end;){int n=b.getInt(p+4);if(n<0||p+8L+n>end)throw new IOException("Chunk bounds");int tag=b.getInt(p);if(tag==cc("fmt ")){if(f>=0)throw new IOException("duplicate fmt");f=p+8;fs=n;}if(tag==cc("data")){if(d>=0)throw new IOException("duplicate data");d=p+8;ds=n;}if(tag==cc("fact")&&n>=4)fact=b.getInt(p+8);p+=8+n+(n&1);}
  if(f<0||d<0||fs<16)throw new IOException("Missing WAV format");int tag=u16(b,f),ch=u16(b,f+2),rate=b.getInt(f+4),align=u16(b,f+12),bits=u16(b,f+14);
  if(ch<1||ch>8||rate<1000||rate>384000||align<=0||ds%align!=0)throw new IOException("WAV format unsupported");
  if(tag==2){int[][] coef={{256,0},{512,-256},{0,0},{192,64},{240,0},{460,-208},{392,-232}};int[] adapt={230,230,230,230,307,409,512,614,768,614,512,409,307,230,230,230};
   if(ch!=1||bits!=4||fs<50||align<8||u16(b,f+20)!=7||u16(b,f+18)!=(align-7)*2+2)throw new IOException("ADPCM format");
   for(int i=0;i<7;i++)if(b.getShort(f+22+i*4)!=coef[i][0]||b.getShort(f+24+i*4)!=coef[i][1])throw new IOException("ADPCM coefficients");
   int frames=ds/align*((align-7)*2+2);if(frames<=0||frames>32*1024*1024||fact>=0&&fact!=frames)throw new IOException("ADPCM frame bounds");
   if(bank&&NativeAudio.enabled()&&align<=8192){int fade=Math.min((int)Math.round(rate*ms/1000),frames/4);if(fade<2)fade=0;try{NativeStorage storage=new NativeStorage(raw,d,ds,align,frames,fade,gain);LabWave wave=new LabWave(null,rate,true);wave.nativeOwner=storage;wave.nativePcm=storage.buffer;return wave;}catch(IllegalArgumentException invalid){throw new IOException(invalid.getMessage(),invalid);}}
   float[] pcm=new float[frames];if(NativeAudio.enabled()&&align<=8192){try{NativeAudio.decodeAdpcm(raw,d,ds,align,pcm);}catch(IllegalArgumentException invalid){throw new IOException(invalid.getMessage(),invalid);}return new LabWave(pcm,rate,true);}int out=0;
   for(int p=d;p<d+ds;p+=align){int pred=raw[p]&255;if(pred>=7)throw new IOException("ADPCM predictor");int delta=(short)((raw[p+1]&255)|(raw[p+2]<<8)),a=(short)((raw[p+3]&255)|(raw[p+4]<<8)),z=(short)((raw[p+5]&255)|(raw[p+6]<<8));int c0=coef[pred][0],c1=coef[pred][1];pcm[out++]=z/32768f;pcm[out++]=a/32768f;
    for(int q=p+7;q<p+align;q++)for(int shift=4;shift>=0;shift-=4){int nib=(raw[q]>>shift)&15;int value=(a*c0+z*c1)/256+(nib<8?nib:nib-16)*delta;value=Math.max(-32768,Math.min(32767,value));z=a;a=value;delta=Math.max(16,Math.min(0x7fffffff/768,(adapt[nib]*delta)/256));pcm[out++]=value/32768f;}}
   return new LabWave(pcm,rate,true);
  }
  if(tag==65534&&fs>=40)tag=b.getInt(f+24);int width=bits/8;if((tag!=1&&tag!=3)||width*ch!=align||width<1||width>8)throw new IOException("PCM format");int frames=ds/align;if(frames<1||frames>32*1024*1024)throw new IOException("PCM size");float[] pcm=new float[frames];
  for(int i=0;i<frames;i++){double sum=0;for(int c=0;c<ch;c++){int p=d+i*align+c*width;double v;if(tag==3)v=bits==32?b.getFloat(p):bits==64?b.getDouble(p):Double.NaN;else if(bits==8)v=((b.get(p)&255)-128)/128.0;else if(bits==16)v=b.getShort(p)/32768.0;else if(bits==24)v=((b.get(p)&255)|(b.get(p+1)&255)<<8|b.get(p+2)<<16)/8388608.0;else if(bits==32)v=b.getInt(p)/2147483648.0;else v=Double.NaN;if(Double.isNaN(v)||Double.isInfinite(v)||Math.abs(v)>16)throw new IOException("Invalid PCM sample");sum+=v/ch;}pcm[i]=(float)sum;}
  return new LabWave(pcm,rate,false);
 }
 static float[] seam(float[] p,int rate,double ms,double gain){int fade=Math.min((int)Math.round(rate*ms/1000),p.length/4);if(fade<2)fade=0;float[] out=new float[p.length-fade];if(fade==0){for(int i=0;i<out.length;i++)out[i]=(float)(p[i]*gain);}else{for(int i=0;i<out.length-fade;i++)out[i]=(float)(p[i+fade]*gain);for(int i=0;i<fade;i++){double t=i/(double)(fade-1)*Math.PI/2;out[out.length-fade+i]=(float)((p[p.length-fade+i]*Math.cos(t)+p[i]*Math.sin(t))*gain);}}return out;}
}
