package com.grandeur5w.activesound;

/** Same compressor curve, interpolated; expensive math runs only during initialization. */
final class OutputDynamics {
 static final double MASTER_ALPHA=1-Math.exp(-1/(.025*LabDSP.RATE));
 static final double ATTACK_ALPHA=1-Math.exp(-1/(.003*LabDSP.RATE));
 static final double TRANSIENT_ATTACK_ALPHA=1-Math.exp(-1/(.0006*LabDSP.RATE));
 static final double RELEASE_ALPHA=1-Math.exp(-1/(.12*LabDSP.RATE));
 static final double KNEE_START=Math.pow(10,-7.0/20),SCALE=2048;
 private static final double[] GAIN=new double[16385];
 private static final double[] MID=new double[3585],HIGH=new double[3585],SOFT=new double[4097];
 static {for(int i=0;i<GAIN.length;i++)GAIN[i]=exact(i/SCALE);for(int i=0;i<MID.length;i++){MID[i]=exact(8+i/64.0);HIGH[i]=exact(64+i/8.0);}for(int i=0;i<SOFT.length;i++)SOFT[i]=.7+.27*Math.tanh(i/512.0);}
 static double exact(double amplitude){
  double over=20*Math.log10(Math.max(1e-12,amplitude))+4;
  double reduction=over<=-3?0:over>=3?over*(1.0/16-1):(1.0/16-1)*(over+3)*(over+3)/12;
  return Math.pow(10,reduction/20);
 }
 static double gain(double amplitude){
  if(amplitude<=KNEE_START)return 1;
  double x=amplitude*SCALE;int i=(int)x;
  if(i>=GAIN.length-1){if(amplitude<64)return interpolate(MID,(amplitude-8)*64);if(amplitude<512)return interpolate(HIGH,(amplitude-64)*8);return exact(amplitude);}
  return GAIN[i]+(GAIN[i+1]-GAIN[i])*(x-i);
 }
 static double interpolate(double[] table,double x){int i=(int)x;return table[i]+(table[i+1]-table[i])*(x-i);}
 /** Identical ceiling curve within a fraction of one PCM16 step; no per-sample tanh. */
 static double ceiling(double value){double magnitude=Math.abs(value);if(magnitude<=.7)return value;double x=(magnitude-.7)/.27*512;return Math.copySign(x>=4096?.97:interpolate(SOFT,x),value);}
}
