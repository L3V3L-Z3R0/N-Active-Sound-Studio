package com.grandeur5w.activesound;
/** Fixed block state for view filters, IR return, master smoothing and stereo limiting. */
final class NativeMix {
 final double[] metrics=new double[5];long totalConvolutionNs,maxConvolutionNs,softSamples,overCeilingSamples;double peakBeforeCeiling,transientPeakBeforeCeiling,bedPeakBeforeCeiling,minCompression=1;
 final VehicleSoundView view;final VehicleSoundView.Filter[] filters;final double[] state;
 NativeMix(VehicleSoundView v){view=v;int count=v.chains[0].filters.length+v.chains[1].filters.length+2;filters=new VehicleSoundView.Filter[count];int n=0;for(VehicleSoundView.Chain ch:v.chains)for(VehicleSoundView.Filter f:ch.filters)filters[n++]=f;filters[n++]=v.postLeft;filters[n]=v.postRight;state=new double[35+7*count];if(state.length>512)throw new IllegalArgumentException("view filter count");}
 void render(LabMixer m,double[][] channels,short[] out,int frames){
  double[] s=state;s[0]=m.smoothedMaster;s[1]=m.compressorGain;s[2]=view.blend;s[3]=view.excitation;for(int r=0;r<3;r++){s[4+r]=view.smoothGains[r];s[12+r]=view.targetGains[r];s[15+r]=view.smoothSends[r];s[32+r]=view.targetSends[r];}s[7]=view.tailFrames;s[8]=m.muted?0:m.master;s[9]=m.outputGain;s[10]=view.interior?1:0;s[11]=view.targetExcitation;s[18]=view.wetGain[1];s[19]=view.chains[0].filters.length;s[20]=view.chains[1].filters.length;s[21]=VehicleSoundView.ALPHA;s[22]=OutputDynamics.MASTER_ALPHA;s[23]=m.fastTransientEnvelope?OutputDynamics.TRANSIENT_ATTACK_ALPHA:OutputDynamics.ATTACK_ALPHA;s[24]=OutputDynamics.RELEASE_ALPHA;s[25]=view.postLeft==null?0:1;
  for(int i=0;i<2;i++){VehicleSoundView.Chain c=view.chains[i];s[26+i*3]=c.pre;s[27+i*3]=c.wet;s[28+i*3]=c.dry;}
  for(int i=0;i<filters.length;i++){VehicleSoundView.Filter f=filters[i];int at=35+i*7;if(f==null){s[at]=1;for(int j=1;j<7;j++)s[at+j]=0;}else{s[at]=f.b0;s[at+1]=f.b1;s[at+2]=f.b2;s[at+3]=f.a1;s[at+4]=f.a2;s[at+5]=f.z1;s[at+6]=f.z2;}}
  NativeAudio.mix(s,channels,out,frames,view.convolution,metrics);totalConvolutionNs+=(long)metrics[0];maxConvolutionNs=Math.max(maxConvolutionNs,(long)metrics[0]);peakBeforeCeiling=Math.max(peakBeforeCeiling,metrics[1]);if(m.fastTransientEnvelope)transientPeakBeforeCeiling=Math.max(transientPeakBeforeCeiling,metrics[1]);else bedPeakBeforeCeiling=Math.max(bedPeakBeforeCeiling,metrics[1]);minCompression=Math.min(minCompression,metrics[2]);softSamples+=(long)metrics[3];overCeilingSamples+=(long)metrics[4];
  m.smoothedMaster=s[0];m.compressorGain=s[1];view.blend=s[2];view.excitation=s[3];for(int r=0;r<3;r++){view.smoothGains[r]=s[4+r];view.smoothSends[r]=s[15+r];}view.tailFrames=(int)s[7];for(int i=0;i<filters.length;i++)if(filters[i]!=null){filters[i].z1=s[35+i*7+5];filters[i].z2=s[35+i*7+6];}
 }
}
