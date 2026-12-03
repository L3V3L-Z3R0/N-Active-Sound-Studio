#include <jni.h>
#include <math.h>
#include <stdint.h>
#include <string.h>
#include <stdlib.h>
#include <time.h>
#include <stdio.h>
#include <unistd.h>
#include <fcntl.h>
#if defined(__ARM_NEON)
#include <arm_neon.h>
#endif

typedef uint64_t DspFpuState;
static DspFpuState dsp_fpu_begin(void){
#if defined(__arm__)
 uint32_t old;__asm__ volatile("vmrs %0, fpscr":"=r"(old)::"memory");uint32_t next=old|(UINT32_C(1)<<24);__asm__ volatile("vmsr fpscr, %0"::"r"(next):"memory");return old;
#elif defined(__aarch64__)
 uint64_t old;__asm__ volatile("mrs %0, fpcr":"=r"(old)::"memory");uint64_t next=old|(UINT64_C(1)<<24);__asm__ volatile("msr fpcr, %0"::"r"(next):"memory");return old;
#else
 return 0;
#endif
}
static void dsp_fpu_end(DspFpuState old){
#if defined(__arm__)
 uint32_t value=(uint32_t)old;__asm__ volatile("vmsr fpscr, %0"::"r"(value):"memory");
#elif defined(__aarch64__)
 __asm__ volatile("msr fpcr, %0"::"r"(old):"memory");
#else
 (void)old;
#endif
}

/* Loader-prepared owned PCM avoids Java heap pins on the audio thread.
 * Runtime work uses bounded state/output blocks and performs no file/Binder I/O. */
#define PREFIX Java_com_grandeur5w_activesound_NativeAudio_
#define JNI_NAME_(p,n) p##n
#define JNI_NAME(p,n) JNI_NAME_(p,n)
#define EXPORT(n) JNI_NAME(PREFIX,n)
#define RATE 48000
static jint cpu_group_read(jint pid,jint tid){
 if(pid<2||tid<2)return -1;char path[96],b[1024];snprintf(path,sizeof path,"/proc/%d/task/%d/cgroup",pid,tid);int fd=open(path,O_RDONLY);if(fd<0)return -1;ssize_t n=read(fd,b,sizeof b-1);close(fd);if(n<=0||n==(ssize_t)sizeof b-1)return -1;b[n]=0;if(strstr(b,":cpu:/apps\n"))return 1;if(strstr(b,":cpu:/\n"))return 2;return 3;
}
JNIEXPORT jint JNICALL EXPORT(cpuGroup)(JNIEnv *e,jclass owner,jint tid){(void)e;(void)owner;return cpu_group_read(getpid(),tid);}
JNIEXPORT jint JNICALL EXPORT(cpuGroupTask)(JNIEnv *e,jclass owner,jint pid,jint tid){(void)e;(void)owner;return cpu_group_read(pid,tid);}
#define HOP 256
#define N 512
#define BINS 264
#define TN 2048
#define THOP 1024
#define TBINS 1032
#define MAX_VOICES 64
#define MAX_SWEEPS 8
static float fast_cosine[9][N/2],fast_sine[9][N/2];
static double bank_alpha,cosine[N/2],sine[N/2];static int reverse_index[N];
static jfieldID shot_wave,shot_effect,shot_pos,shot_age,shot_duration,shot_gain,shot_role,shot_retire,shot_retire_total,w_buffer,w_rate,fx_volume;
static jfieldID v_info,s_info,v_rate,v_source_rpm,v_buffer,s_buffers[4],c_storage,c_position,c_full_parts,c_tail;
static jfieldID b_voices,b_count,b_author,b_target,b_granular;
static jfieldID v_pcm,v_start,v_end,v_pos,v_weight,v_target,v_step,v_gain,v_pitch,v_min,v_max,v_active,v_aux,v_aux_rate,v_remaining,v_aux_live;
static jfieldID g_sweeps,g_remaining,g_xfade,g_hold;
static jfieldID s_pcm,s_markers,s_rpms,s_thresholds,s_selected,s_continuation,s_mode,s_direction,s_walk,s_rng,s_phase,s_gain,s_target,s_step;
static jfieldID c_parts,c_cursor,c_kr,c_ki,c_hr,c_hi,c_input,c_previous,c_left,c_right,c_r,c_i,c_sr,c_si;

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm,void *reserved){(void)vm;(void)reserved;return JNI_VERSION_1_6;}

/* Scalar ARMv7 libm min/max calls dominated otherwise simple sample loops.
 * Preserve the numeric/NaN fallback; normal finite inputs use comparisons. */
static double maximum(double a,double b){if(isnan(a)||isnan(b))return fmax(a,b);return a>b?a:b;}
static double minimum(double a,double b){if(isnan(a)||isnan(b))return fmin(a,b);return a<b?a:b;}
static double clamp(double x,double lo,double hi){return maximum(lo,minimum(hi,x));}
static void fft(float *r,float *im,int inverse){
 for(int n=0;n<N;n++){int j=reverse_index[n];if(j>n){float t=r[j];r[j]=r[n];r[n]=t;t=im[j];im[j]=im[n];im[n]=t;}}
 for(int len=2;len<=N;len<<=1){int half=len/2,step=N/len;for(int start=0;start<N;start+=len)for(int j=0;j<half;j++){int a=start+j,b=a+half,k=j*step;double co=cosine[k],si=inverse?-sine[k]:sine[k],re=r[b]*co-im[b]*si,ix=r[b]*si+im[b]*co;float ar=r[a],ai=im[a];r[b]=(float)(ar-re);im[b]=(float)(ai-ix);r[a]=(float)(ar+re);im[a]=(float)(ai+ix);}}
 if(inverse)for(int n=0;n<N;n++){r[n]/=N;im[n]/=N;}
}
/* Single-precision butterflies match the float PCM/IR storage; packed twiddles
 * avoid gathers on ARMv7. The original double-twiddle transform is retained for
 * source-kernel preparation and reference comparison. */
/* Four independent radix-4 groups per NEON batch. Preserve each butterfly's
 * multiplies/adds and actual twiddle values, including the near-zero cosine.
 * This replaces only the first two stages after the existing bit reversal. */
static int fft_first_stages(float *r,float *im,int size,const float *co,const float *si,int stride,int inverse){
#if defined(__ARM_NEON)
 if(size<16)return 0;
 float32x4_t c0=vdupq_n_f32(co[0]),s0=vdupq_n_f32(si[0]),c1=vdupq_n_f32(co[stride+1]),s1=vdupq_n_f32(si[stride+1]);
 if(inverse){s0=vnegq_f32(s0);s1=vnegq_f32(s1);}
 for(int n=0;n<size;n+=16){
  float32x4x4_t x=vld4q_f32(r+n),y=vld4q_f32(im+n);float32x4_t pr[4],pi[4];
  for(int k=0;k<4;k+=2){float32x4_t re=vsubq_f32(vmulq_f32(x.val[k+1],c0),vmulq_f32(y.val[k+1],s0)),ix=vaddq_f32(vmulq_f32(x.val[k+1],s0),vmulq_f32(y.val[k+1],c0));pr[k]=vaddq_f32(x.val[k],re);pi[k]=vaddq_f32(y.val[k],ix);pr[k+1]=vsubq_f32(x.val[k],re);pi[k+1]=vsubq_f32(y.val[k],ix);}
  for(int k=0;k<2;k++){float32x4_t c=k?c1:c0,s=k?s1:s0,re=vsubq_f32(vmulq_f32(pr[k+2],c),vmulq_f32(pi[k+2],s)),ix=vaddq_f32(vmulq_f32(pr[k+2],s),vmulq_f32(pi[k+2],c));x.val[k]=vaddq_f32(pr[k],re);y.val[k]=vaddq_f32(pi[k],ix);x.val[k+2]=vsubq_f32(pr[k],re);y.val[k+2]=vsubq_f32(pi[k],ix);}
  vst4q_f32(r+n,x);vst4q_f32(im+n,y);
 }return 2;
#else
 (void)r;(void)im;(void)size;(void)co;(void)si;(void)stride;(void)inverse;return 0;
#endif
}
static void fft_fast(float *r,float *im,int inverse){
 for(int n=0;n<N;n++){int j=reverse_index[n];if(j>n){float t=r[j];r[j]=r[n];r[n]=t;t=im[j];im[j]=im[n];im[n]=t;}}
 int stage=fft_first_stages(r,im,N,&fast_cosine[0][0],&fast_sine[0][0],N/2,inverse);for(int len=2<<stage;len<=N;len<<=1,stage++){int half=len/2;for(int start=0;start<N;start+=len){int j=0;
#if defined(__ARM_NEON)
  for(;j+4<=half;j+=4){int a=start+j,b=a+half;float32x4_t co=vld1q_f32(fast_cosine[stage]+j),si=vld1q_f32(fast_sine[stage]+j);if(inverse)si=vnegq_f32(si);float32x4_t br=vld1q_f32(r+b),bi=vld1q_f32(im+b),ar=vld1q_f32(r+a),ai=vld1q_f32(im+a),re=vsubq_f32(vmulq_f32(br,co),vmulq_f32(bi,si)),ix=vaddq_f32(vmulq_f32(br,si),vmulq_f32(bi,co));vst1q_f32(r+b,vsubq_f32(ar,re));vst1q_f32(im+b,vsubq_f32(ai,ix));vst1q_f32(r+a,vaddq_f32(ar,re));vst1q_f32(im+a,vaddq_f32(ai,ix));}
#endif
  for(;j<half;j++){int a=start+j,b=a+half;float co=fast_cosine[stage][j],si=inverse?-fast_sine[stage][j]:fast_sine[stage][j],re=r[b]*co-im[b]*si,ix=r[b]*si+im[b]*co,ar=r[a],ai=im[a];r[b]=ar-re;im[b]=ai-ix;r[a]=ar+re;im[a]=ai+ix;}
 }}if(inverse)for(int n=0;n<N;n++){r[n]/=N;im[n]/=N;}
}
static float tail_cosine[11][TN/2],tail_sine[11][TN/2];static int tail_reverse[TN];
static void fft_tail(float *r,float *im,int inverse){
 for(int n=0;n<TN;n++){int j=tail_reverse[n];if(j>n){float t=r[j];r[j]=r[n];r[n]=t;t=im[j];im[j]=im[n];im[n]=t;}}
 int stage=fft_first_stages(r,im,TN,&tail_cosine[0][0],&tail_sine[0][0],TN/2,inverse);for(int len=2<<stage;len<=TN;len<<=1,stage++){int half=len/2;for(int start=0;start<TN;start+=len){int j=0;
#if defined(__ARM_NEON)
  for(;j+4<=half;j+=4){int a=start+j,b=a+half;float32x4_t co=vld1q_f32(tail_cosine[stage]+j),si=vld1q_f32(tail_sine[stage]+j);if(inverse)si=vnegq_f32(si);float32x4_t br=vld1q_f32(r+b),bi=vld1q_f32(im+b),ar=vld1q_f32(r+a),ai=vld1q_f32(im+a),re=vsubq_f32(vmulq_f32(br,co),vmulq_f32(bi,si)),ix=vaddq_f32(vmulq_f32(br,si),vmulq_f32(bi,co));vst1q_f32(r+b,vsubq_f32(ar,re));vst1q_f32(im+b,vsubq_f32(ai,ix));vst1q_f32(r+a,vaddq_f32(ar,re));vst1q_f32(im+a,vaddq_f32(ai,ix));}
#endif
  for(;j<half;j++){int a=start+j,b=a+half;float co=tail_cosine[stage][j],si=inverse?-tail_sine[stage][j]:tail_sine[stage][j],re=r[b]*co-im[b]*si,ix=r[b]*si+im[b]*co,ar=r[a],ai=im[a];r[b]=ar-re;im[b]=ai-ix;r[a]=ar+re;im[a]=ai+ix;}
 }}if(inverse)for(int n=0;n<TN;n++){r[n]/=TN;im[n]/=TN;}
}
/* The convolver input is real. Pack even/odd samples into a half-size
 * complex transform, then recover the positive spectrum in paired bins.
 * Existing twiddles/reverse tables and scratch suffice; no render allocation. */
static void fft_real_forward(float *r,float *im,int full,const int *reverse,const float *twiddleR,const float *twiddleI){
 int size=full/2;
 for(int n=0;n<size;n++){float even=r[2*n],odd=r[2*n+1];r[n]=even;im[n]=odd;}
 for(int n=0;n<size;n++){int j=reverse[n]>>1;if(j>n){float v=r[j];r[j]=r[n];r[n]=v;v=im[j];im[j]=im[n];im[n]=v;}}
 int stage=fft_first_stages(r,im,size,twiddleR,twiddleI,size,0);for(int len=2<<stage;len<=size;len<<=1,stage++){int half=len/2;const float *cosine=twiddleR+stage*size,*sine=twiddleI+stage*size;for(int start=0;start<size;start+=len){int j=0;
#if defined(__ARM_NEON)
  for(;j+4<=half;j+=4){int a=start+j,b=a+half;float32x4_t co=vld1q_f32(cosine+j),si=vld1q_f32(sine+j),br=vld1q_f32(r+b),bi=vld1q_f32(im+b),ar=vld1q_f32(r+a),ai=vld1q_f32(im+a),re=vsubq_f32(vmulq_f32(br,co),vmulq_f32(bi,si)),ix=vaddq_f32(vmulq_f32(br,si),vmulq_f32(bi,co));vst1q_f32(r+b,vsubq_f32(ar,re));vst1q_f32(im+b,vsubq_f32(ai,ix));vst1q_f32(r+a,vaddq_f32(ar,re));vst1q_f32(im+a,vaddq_f32(ai,ix));}
#endif
  for(;j<half;j++){int a=start+j,b=a+half;float co=cosine[j],si=sine[j],re=r[b]*co-im[b]*si,ix=r[b]*si+im[b]*co,ar=r[a],ai=im[a];r[b]=ar-re;im[b]=ai-ix;r[a]=ar+re;im[a]=ai+ix;}
 }}
 float dc=r[0],nyquist=im[0];r[0]=dc+nyquist;im[0]=0;r[size]=dc-nyquist;im[size]=0;
 const float *co=twiddleR+stage*size,*si=twiddleI+stage*size;
 for(int k=1;k<=size/2;k++){
  float ar=r[k],ai=im[k],br=r[size-k],bi=-im[size-k],er=(ar+br)*.5f,ei=(ai+bi)*.5f,orr=(ai-bi)*.5f,oi=(br-ar)*.5f,re=co[k]*orr-si[k]*oi,ix=co[k]*oi+si[k]*orr;
  r[k]=er+re;im[k]=ei+ix;if(k!=size-k){r[size-k]=er-re;im[size-k]=-ei+ix;}
 }
}
static void prepare_tail_twiddles(void){for(int n=0;n<TN;n++){unsigned x=(unsigned)n,j=0;for(int k=0;k<11;k++){j=(j<<1)|(x&1);x>>=1;}tail_reverse[n]=(int)j;}int stage=0;for(int len=2;len<=TN;len<<=1,stage++)for(int j=0;j<len/2;j++){double angle=-2*3.141592653589793*j/len;tail_cosine[stage][j]=(float)cos(angle);tail_sine[stage][j]=(float)sin(angle);}}
static void prepare_fast_twiddles(void){int stage=0;for(int len=2;len<=N;len<<=1,stage++)for(int j=0;j<len/2;j++){int k=j*(N/len);fast_cosine[stage][j]=(float)cosine[k];fast_sine[stage][j]=(float)sine[k];}}
static double gain_table[16385],gain_mid[3585],gain_high[3585],soft_table[4097];
static double exact_gain(double amplitude){double over=20*log10(fmax(1e-12,amplitude))+4;double reduction=over<=-3?0:over>=3?over*(1.0/16-1):(1.0/16-1)*(over+3)*(over+3)/12;return pow(10,reduction/20);}
static double interp(const double *table,double x){int i=(int)x;return table[i]+(table[i+1]-table[i])*(x-i);}
static double output_gain(double amplitude){if(amplitude<=0.44668359215096315)return 1;double x=amplitude*2048;int i=(int)x;if(i>=16384){if(amplitude<64)return interp(gain_mid,(amplitude-8)*64);if(amplitude<512)return interp(gain_high,(amplitude-64)*8);return exact_gain(amplitude);}return gain_table[i]+(gain_table[i+1]-gain_table[i])*(x-i);}
static double ceiling(double value){double magnitude=fabs(value);if(magnitude<=.7)return value;double x=(magnitude-.7)/.27*512;return copysign(x>=4096?.97:interp(soft_table,x),value);}
/* Output is already ceiling-bounded; truncation plus a correction is floor,
 * including negative fractional values, without an ARMv7 libm call. */
static jshort pcm16(double x){double scaled=ceiling(x)*32767+.5;int whole=(int)scaled;return (jshort)(whole-(whole>scaled));}
JNIEXPORT jboolean JNICALL EXPORT(initialize)(JNIEnv *e,jclass owner){
 (void)owner;
 jclass b=(*e)->FindClass(e,"com/grandeur5w/activesound/LabDSP$Bank"),v=(*e)->FindClass(e,"com/grandeur5w/activesound/LabDSP$Voice"),g=(*e)->FindClass(e,"com/grandeur5w/activesound/Granular"),s=(*e)->FindClass(e,"com/grandeur5w/activesound/Granular$Sweep"),c=(*e)->FindClass(e,"com/grandeur5w/activesound/PartitionedConvolver");
 if((*e)->ExceptionCheck(e))return JNI_FALSE;
#define F(cls,id,name,type) id=(*e)->GetFieldID(e,cls,name,type);if(!id)return JNI_FALSE
 F(c,c_position,"position","I");
 F(v,v_info,"nativeInfo","Ljava/nio/ByteBuffer;");F(s,s_info,"nativeInfo","Ljava/nio/ByteBuffer;");F(v,v_rate,"rate","I");F(v,v_source_rpm,"rpm","D");
 F(v,v_buffer,"nativePcm","Ljava/nio/ByteBuffer;");F(s,s_buffers[0],"nativePcm","Ljava/nio/ByteBuffer;");F(s,s_buffers[1],"nativeMarkers","Ljava/nio/ByteBuffer;");F(s,s_buffers[2],"nativeRpms","Ljava/nio/ByteBuffer;");F(s,s_buffers[3],"nativeThresholds","Ljava/nio/ByteBuffer;");F(c,c_storage,"nativeStorage","[Ljava/nio/ByteBuffer;");
 F(b,b_voices,"activeVoices","[Lcom/grandeur5w/activesound/LabDSP$Voice;");F(b,b_count,"activeCount","I");F(b,b_author,"authorGain","D");F(b,b_target,"authorTarget","D");F(b,b_granular,"granular","Lcom/grandeur5w/activesound/Granular;");
 F(v,v_pcm,"pcm","[F");F(v,v_start,"start","I");F(v,v_end,"end","I");F(v,v_pos,"pos","D");F(v,v_weight,"weight","D");F(v,v_target,"target","D");F(v,v_step,"step","D");F(v,v_gain,"gain","D");F(v,v_pitch,"pitchScale","D");F(v,v_min,"minStep","D");F(v,v_max,"maxStep","D");F(v,v_active,"active","Z");F(v,v_aux,"auxSmoothing","Z");F(v,v_aux_rate,"auxRate","D");F(v,v_remaining,"auxRemaining","I");F(v,v_aux_live,"auxLive","Z");
 F(g,g_sweeps,"sweeps","[Lcom/grandeur5w/activesound/Granular$Sweep;");F(g,g_remaining,"remaining","I");F(g,g_xfade,"xfade","D");F(g,g_hold,"hold","D");
 F(s,s_pcm,"pcm","[F");F(s,s_markers,"markers","[I");F(s,s_rpms,"rpms","[F");F(s,s_thresholds,"thresholds","[F");F(s,s_selected,"selected","I");F(s,s_continuation,"continuation","I");F(s,s_mode,"holdMode","I");F(s,s_direction,"direction","I");F(s,s_walk,"walkCounter","I");F(s,s_rng,"rng","I");F(s,s_phase,"phase","D");F(s,s_gain,"grainGain","D");F(s,s_target,"targetGrainGain","D");F(s,s_step,"grainStep","D");
 F(c,c_parts,"nativeParts","I");F(c,c_full_parts,"parts","I");F(c,c_tail,"nativeTail","Ljava/nio/ByteBuffer;");F(c,c_cursor,"cursor","I");F(c,c_kr,"kernelReal","[F");F(c,c_ki,"kernelImag","[F");F(c,c_hr,"historyReal","[F");F(c,c_hi,"historyImag","[F");F(c,c_input,"input","[F");F(c,c_previous,"previous","[F");F(c,c_left,"left","[F");F(c,c_right,"right","[F");F(c,c_r,"r","[F");F(c,c_i,"im","[F");F(c,c_sr,"sumR","[F");F(c,c_si,"sumI","[F");
 jclass sh=(*e)->FindClass(e,"com/grandeur5w/activesound/LabMixer$Shot"),w=(*e)->FindClass(e,"com/grandeur5w/activesound/LabWave"),fx=(*e)->FindClass(e,"com/grandeur5w/activesound/LabMixer$Fx");if((*e)->ExceptionCheck(e))return JNI_FALSE;
 F(sh,shot_wave,"wave","Lcom/grandeur5w/activesound/LabWave;");F(sh,shot_effect,"effect","Lcom/grandeur5w/activesound/LabMixer$Fx;");F(sh,shot_pos,"pos","D");F(sh,shot_age,"age","D");F(sh,shot_duration,"duration","D");F(sh,shot_gain,"gain","D");F(sh,shot_role,"role","I");F(sh,shot_retire,"retireRemaining","I");F(sh,shot_retire_total,"retireTotal","I");F(w,w_buffer,"nativePcm","Ljava/nio/ByteBuffer;");F(w,w_rate,"rate","I");F(fx,fx_volume,"volume","D");
#undef F
 bank_alpha=1-exp(-1.0/(.030*RATE));
 for(int n=0;n<N;n++){unsigned x=(unsigned)n,j=0;for(int k=0;k<9;k++){j=(j<<1)|(x&1);x>>=1;}reverse_index[n]=(int)j;}
 for(int n=0;n<N/2;n++){cosine[n]=cos(-2*3.141592653589793*n/N);sine[n]=sin(-2*3.141592653589793*n/N);}
 prepare_fast_twiddles();prepare_tail_twiddles();
 for(int n=0;n<16385;n++)gain_table[n]=exact_gain(n/2048.0);for(int n=0;n<3585;n++){gain_mid[n]=exact_gain(8+n/64.0);gain_high[n]=exact_gain(64+n/8.0);}for(int n=0;n<4097;n++)soft_table[n]=.7+.27*tanh(n/512.0);
 return JNI_TRUE;
}
typedef struct {jobject object;jarray array;float *pcm;int size,start,end,active,aux,remaining,live;double pos,weight,target,step,gain,pitch,min,max,rate;} Voice;
typedef struct {jobject object;jarray arrays[4];float *pcm,*rpms,*thresholds;jint *markers;int pcm_size,length,selected,continuation,mode,direction,walk;uint32_t rng;double phase,gain,target,step;} Sweep;
static int select_grain(Sweep *s,double rpm){int lo=0,hi=s->length-1;while(lo<hi){int m=(lo+hi)/2;if(s->thresholds[m]<=rpm)lo=m+1;else hi=m;}return (int)clamp(lo,1,s->length-2);}
static int random_value(Sweep *s){uint32_t x=s->rng;x^=x<<13;x^=x>>17;x^=x<<5;s->rng=x;return (int)(x&0x7fffffff);}
static double grain_error(Sweep *s,int index,double rpm){return (float)((float)((float)fabsf((float)(s->rpms[index]-(float)rpm))*100)/(float)rpm);}
static void advance(Sweep *s,double rpm,double hold){int old=s->selected;s->continuation=old+1;s->selected=select_grain(s,(float)rpm);
 if(hold>0&&rpm>0){int forward=old+s->direction;if(forward>0&&forward<s->length-1&&grain_error(s,forward,rpm)<hold){s->selected=forward;s->mode=0;}else{int back=old-s->direction;if(back>0&&back<s->length-1){if(grain_error(s,back,rpm)<hold){s->direction=-s->direction;s->selected=back;s->mode=0;}else{s->mode=1;s->direction=rpm>s->rpms[back]?1:-1;}}}}
 if(s->mode==1){if(s->selected==old){s->direction=-1;s->walk=(int)(((uint64_t)random_value(s)+1)%3);s->mode=hold>0?0:2;s->selected=old+s->direction;}}
 else if(s->mode==2){int delta=s->selected-s->continuation;if(delta>6||delta< -6)s->mode=1;else{if(delta>3||s->continuation<2){s->direction=1;s->walk=(int)(((uint64_t)random_value(s)+1)%3);}else if(delta< -3||s->continuation>s->length-2){s->direction=-1;s->walk=(int)(((uint64_t)random_value(s)+1)%3);}s->selected=old+s->direction;}}
}
static double cycle(Sweep *s,int index){/* Bounds are checked by the authenticated loader; retain a guard against corrupted state. */
 if(index<0||index>=s->length)return 0;int start=s->markers[index],end=s->markers[index+1];double p=start+s->phase*(end-start);int whole=(int)p,i=whole<end-1?whole:end-1,next=i+1;if(next>=s->pcm_size)next=s->pcm_size-1;return s->pcm[i]+(s->pcm[next]-s->pcm[i])*(p-whole);
}
static void bad(JNIEnv *e,const char *why){jclass c=(*e)->FindClass(e,"java/lang/IllegalArgumentException");if(c)(*e)->ThrowNew(e,c,why);}
/* The authenticated loader can release the redundant managed float[]. Bounds come
 * from the actual malloc buffer, never from an independently mutable length. */
static int float_buffer(JNIEnv *e,jobject object,jfieldID field,float **pcm){
 jobject buffer=(*e)->GetObjectField(e,object,field);jlong bytes=buffer?(*e)->GetDirectBufferCapacity(e,buffer):-1;float *address=buffer?(*e)->GetDirectBufferAddress(e,buffer):0;
 if(bytes<8||bytes>128*1024*1024||bytes%4||!address){bad(e,"native PCM capacity");return -1;}
 *pcm=address;return (int)(bytes/4);
}
/* Immutable geometry compiled while loading. Voice/sweep objects retain their
 * original PCM NativeStorage owners as well as this small metadata owner.
 * Mutable cursor, weights and grain RNG continue crossing in the original order. */
#define VOICE_INFO_MAGIC UINT64_C(0x415344564f494331)
#define SWEEP_INFO_MAGIC UINT64_C(0x4153445357504931)
typedef struct {uint64_t magic;size_t bytes;float *pcm;int size,start,end;double gain,pitch,min,max;} VoiceInfo;
typedef struct {uint64_t magic;size_t bytes;float *pcm,*rpms,*thresholds;jint *markers;int size,length;} SweepInfo;
static void *immutable_info(JNIEnv *e,jobject object,jfieldID field,size_t size,uint64_t magic){
 jobject b=(*e)->GetObjectField(e,object,field);jlong capacity=b?(*e)->GetDirectBufferCapacity(e,b):-1;void *p=b?(*e)->GetDirectBufferAddress(e,b):0;
 if(capacity!=(jlong)size||!p||*(uint64_t*)p!=magic){bad(e,"prepared geometry contract");return 0;}return p;
}
JNIEXPORT jobject JNICALL EXPORT(createVoiceInfo)(JNIEnv *e,jclass owner,jobject voice){
 (void)owner;VoiceInfo v={0};v.magic=VOICE_INFO_MAGIC;v.bytes=sizeof v;v.size=float_buffer(e,voice,v_buffer,&v.pcm);if(v.size<0)return 0;v.start=(*e)->GetIntField(e,voice,v_start);v.end=(*e)->GetIntField(e,voice,v_end);v.gain=(*e)->GetDoubleField(e,voice,v_gain);double ratio=(*e)->GetIntField(e,voice,v_rate)/(double)RATE;v.pitch=ratio/(*e)->GetDoubleField(e,voice,v_source_rpm);v.min=ratio*.65;v.max=ratio*1.6;
 if(v.start<0||v.end>v.size||v.end-v.start<2){bad(e,"prepared loop bounds");return 0;}VoiceInfo *p=malloc(sizeof v);if(!p)return 0;*p=v;jobject b=(*e)->NewDirectByteBuffer(e,p,sizeof v);if(!b)free(p);return b;
}
JNIEXPORT jobject JNICALL EXPORT(createSweepInfo)(JNIEnv *e,jclass owner,jobject sweep){
 (void)owner;SweepInfo v={0};v.magic=SWEEP_INFO_MAGIC;v.bytes=sizeof v;v.size=float_buffer(e,sweep,s_buffers[0],&v.pcm);if(v.size<0)return 0;float *markers=0;int nm=float_buffer(e,sweep,s_buffers[1],&markers),nr=float_buffer(e,sweep,s_buffers[2],&v.rpms),nt=float_buffer(e,sweep,s_buffers[3],&v.thresholds);if((*e)->ExceptionCheck(e))return 0;
 if(nr<3||nm!=nr+1||nt!=nr-1){bad(e,"prepared marker bounds");return 0;}v.markers=(jint*)markers;v.length=nr;SweepInfo *p=malloc(sizeof v);if(!p)return 0;*p=v;jobject b=(*e)->NewDirectByteBuffer(e,p,sizeof v);if(!b)free(p);return b;
}
JNIEXPORT void JNICALL EXPORT(bank)(JNIEnv *e,jclass owner,jobject bank,jint frames,jdouble rpm,jdouble target,jdouble smoothing,jdoubleArray output){
 (void)owner;if(frames<1||frames>256||(*e)->GetArrayLength(e,output)<frames){bad(e,"native block bounds");return;}
 if((*e)->PushLocalFrame(e,256)<0)return;DspFpuState fpuSaved=dsp_fpu_begin();
 Voice voices[MAX_VOICES];Sweep sweeps[MAX_SWEEPS];memset(voices,0,sizeof voices);memset(sweeps,0,sizeof sweeps);
 jobjectArray va=(*e)->GetObjectField(e,bank,b_voices);int count=(*e)->GetIntField(e,bank,b_count),ns=0,remaining=0;double author=(*e)->GetDoubleField(e,bank,b_author),author_target=(*e)->GetDoubleField(e,bank,b_target),xfade=0,hold=0;
 if(count<0||count>MAX_VOICES||(count&&(!va||count>(*e)->GetArrayLength(e,va)))){bad(e,"native voice count");goto unpinned;}
 for(int n=0;n<count;n++){Voice *v=&voices[n];v->object=(*e)->GetObjectArrayElement(e,va,n);VoiceInfo *info=immutable_info(e,v->object,v_info,sizeof(VoiceInfo),VOICE_INFO_MAGIC);if(!info)goto unpinned;v->size=float_buffer(e,v->object,v_buffer,&v->pcm);if(v->size<0)goto unpinned;v->start=info->start;v->end=info->end;v->gain=info->gain;v->pitch=info->pitch;v->min=info->min;v->max=info->max;
#define VD(dst,id) v->dst=(*e)->GetDoubleField(e,v->object,id)
#define VI(dst,id) v->dst=(*e)->GetIntField(e,v->object,id)
 VI(remaining,v_remaining);v->active=(*e)->GetBooleanField(e,v->object,v_active);v->aux=(*e)->GetBooleanField(e,v->object,v_aux);v->live=(*e)->GetBooleanField(e,v->object,v_aux_live);
 VD(pos,v_pos);VD(weight,v_weight);VD(target,v_target);VD(step,v_step);VD(rate,v_aux_rate);
#undef VD
#undef VI
 if(v->start<0||v->end>v->size||v->end-v->start<2||v->pos<v->start||v->pos>=v->end){bad(e,"native loop bounds");goto unpinned;}}
 jobject granular=(*e)->GetObjectField(e,bank,b_granular);
 if(granular){jobjectArray ga=(*e)->GetObjectField(e,granular,g_sweeps);ns=(*e)->GetArrayLength(e,ga);remaining=(*e)->GetIntField(e,granular,g_remaining);xfade=(*e)->GetDoubleField(e,granular,g_xfade);hold=(*e)->GetDoubleField(e,granular,g_hold);if(ns>MAX_SWEEPS){bad(e,"native sweep count");goto unpinned;}
  for(int n=0;n<ns;n++){Sweep *s=&sweeps[n];s->object=(*e)->GetObjectArrayElement(e,ga,n);SweepInfo *info=immutable_info(e,s->object,s_info,sizeof(SweepInfo),SWEEP_INFO_MAGIC);if(!info)goto unpinned;s->length=info->length;s->pcm_size=float_buffer(e,s->object,s_buffers[0],&s->pcm);float *markers=0;int nm=float_buffer(e,s->object,s_buffers[1],&markers),nr=float_buffer(e,s->object,s_buffers[2],&s->rpms),nt=float_buffer(e,s->object,s_buffers[3],&s->thresholds);if((*e)->ExceptionCheck(e))goto unpinned;if(nm!=s->length+1||nr!=s->length||nt!=s->length-1){bad(e,"native marker capacity");goto unpinned;}s->markers=(jint*)markers;
#define SI(dst,id) s->dst=(*e)->GetIntField(e,s->object,id)
#define SD(dst,id) s->dst=(*e)->GetDoubleField(e,s->object,id)
 SI(selected,s_selected);SI(continuation,s_continuation);SI(mode,s_mode);SI(direction,s_direction);SI(walk,s_walk);s->rng=(uint32_t)(*e)->GetIntField(e,s->object,s_rng);SD(phase,s_phase);SD(gain,s_gain);SD(target,s_target);SD(step,s_step);
#undef SI
#undef SD
  }}
 /* Direct buffers are prepared by the loader and held by bank objects.
  * No critical-array pins or heap-sized PCM copies on the audio thread. */

 double out[256];
 for(int k=0;k<frames;k++){rpm+=(target-rpm)*smoothing;double sum=0;
  for(int n=0;n<count;n++){Voice *v=&voices[n];if(!v->active)continue;int i=(int)v->pos,next=i+1>=v->end?v->start:i+1;double fraction=v->pos-i,value=v->pcm[i]+(v->pcm[next]-v->pcm[i])*fraction,desired=clamp(rpm*v->pitch,v->min,v->max);
   if(v->aux){v->rate+=(desired-v->rate)*bank_alpha;v->pos+=v->rate;if(v->target>0)v->weight+=(v->target-v->weight)*bank_alpha;else if(v->remaining>0){v->weight+=v->step;if(--v->remaining==0){v->weight=0;v->live=0;}}}else{v->pos+=desired;v->weight+=v->step;}
   if(v->pos>=v->end)v->pos=v->start+fmod(v->pos-v->start,v->end-v->start);/* Java Voice.sample returns float before Bank accumulation. */
   sum+=(float)(value*v->weight*(v->aux?1:v->gain));
  }
  author+=(author_target-author)*bank_alpha;double grain=0;if(granular){if(remaining>0)remaining--;for(int n=0;n<ns;n++){Sweep *s=&sweeps[n];if(remaining==0)s->gain=s->target;else s->gain+=s->step;double blend=xfade>0?minimum(s->phase/xfade,1):1;grain+=(cycle(s,s->selected)*blend+(blend<1?cycle(s,s->continuation)*(1-blend):0))*s->gain;s->phase+=maximum(0,rpm)/(120*RATE);while(s->phase>=1){s->phase--;advance(s,rpm,hold);}}}
  out[k]=sum*author+grain;
 }
 (*e)->SetDoubleArrayRegion(e,output,0,frames,out);
 if((*e)->ExceptionCheck(e))goto unpinned;
 (*e)->SetDoubleField(e,bank,b_author,author);
 for(int n=0;n<count;n++){Voice *v=&voices[n];(*e)->SetDoubleField(e,v->object,v_pos,v->pos);(*e)->SetDoubleField(e,v->object,v_weight,v->weight);(*e)->SetDoubleField(e,v->object,v_aux_rate,v->rate);(*e)->SetIntField(e,v->object,v_remaining,v->remaining);(*e)->SetBooleanField(e,v->object,v_aux_live,v->live?JNI_TRUE:JNI_FALSE);}
 if(granular){(*e)->SetIntField(e,granular,g_remaining,remaining);for(int n=0;n<ns;n++){Sweep *s=&sweeps[n];(*e)->SetIntField(e,s->object,s_selected,s->selected);(*e)->SetIntField(e,s->object,s_continuation,s->continuation);(*e)->SetIntField(e,s->object,s_mode,s->mode);(*e)->SetIntField(e,s->object,s_direction,s->direction);(*e)->SetIntField(e,s->object,s_walk,s->walk);(*e)->SetIntField(e,s->object,s_rng,(jint)s->rng);(*e)->SetDoubleField(e,s->object,s_phase,s->phase);(*e)->SetDoubleField(e,s->object,s_gain,s->gain);}}
unpinned:
 dsp_fpu_end(fpuSaved);(*e)->PopLocalFrame(e,0);
}
JNIEXPORT void JNICALL EXPORT(fftKernels)(JNIEnv *e,jclass owner,jfloatArray real,jfloatArray imag,jint count){
 (void)owner;if(count<1||(*e)->GetArrayLength(e,real)!=count*N||(*e)->GetArrayLength(e,imag)!=count*N){bad(e,"native FFT bounds");return;}
 float *r=(*e)->GetPrimitiveArrayCritical(e,real,0);if(!r)return;float *i=(*e)->GetPrimitiveArrayCritical(e,imag,0);if(i){for(int n=0;n<count;n++)fft(r+n*N,i+n*N,0);(*e)->ReleasePrimitiveArrayCritical(e,imag,i,0);}(*e)->ReleasePrimitiveArrayCritical(e,real,r,0);
}
/* IFFT(L + iR) contains the two real channel outputs in its real/imag
 * components. Reuse existing scratch only after input spectra are in history.
 * Keep each channel's partition accumulation order and every IR coefficient. */
static void pack_stereo_spectrum(float *lr,float *li,const float *rr,const float *ri,int size){
 for(int k=0;k<=size/2;k++){
  float ar=lr[k],ai=li[k],br=rr[k],bi=ri[k];
  lr[k]=ar-bi;li[k]=ai+br;
  if(k>0&&k<size/2){lr[size-k]=ar+bi;li[size-k]=br-ai;}
 }
}
static void process_convolution(float **a,int parts,int cursor){
 float *r=a[8],*im=a[9],*sr=a[10],*si=a[11];memcpy(r,a[5],HOP*sizeof(float));memcpy(r+HOP,a[4],HOP*sizeof(float));memcpy(a[5],a[4],HOP*sizeof(float));fft_real_forward(r,im,N,reverse_index,&fast_cosine[0][0],&fast_sine[0][0]);memcpy(a[2]+cursor*BINS,r,(N/2+1)*sizeof(float));memcpy(a[3]+cursor*BINS,im,(N/2+1)*sizeof(float));
 for(int ch=0;ch<2;ch++){float *outR=ch?r:sr,*outI=ch?im:si;memset(outR,0,N*sizeof(float));memset(outI,0,N*sizeof(float));for(int p=0;p<parts;p++){int ix=cursor-p;if(ix<0)ix+=parts;float *xr=a[2]+ix*BINS,*xi=a[3]+ix*BINS,*hr=a[0]+(ch*parts+p)*BINS,*hi=a[1]+(ch*parts+p)*BINS;int k=0;
#if defined(__ARM_NEON)
 for(;k<N/2;k+=4){float32x4_t xrv=vld1q_f32(xr+k),xiv=vld1q_f32(xi+k),hrv=vld1q_f32(hr+k),hiv=vld1q_f32(hi+k);float32x4_t re=vsubq_f32(vmulq_f32(xrv,hrv),vmulq_f32(xiv,hiv)),imv=vaddq_f32(vmulq_f32(xrv,hiv),vmulq_f32(xiv,hrv));vst1q_f32(outR+k,vaddq_f32(vld1q_f32(outR+k),re));vst1q_f32(outI+k,vaddq_f32(vld1q_f32(outI+k),imv));}
#endif
 for(;k<=N/2;k++){outR[k]+=xr[k]*hr[k]-xi[k]*hi[k];outI[k]+=xr[k]*hi[k]+xi[k]*hr[k];}}}
 pack_stereo_spectrum(sr,si,r,im,N);fft_fast(sr,si,1);memcpy(a[6],sr+HOP,HOP*sizeof(float));memcpy(a[7],si+HOP,HOP*sizeof(float));
}
typedef struct {uint64_t magic;size_t bytes;int parts,cursor,phase,queueCursor,workStage;float *kr,*ki,*hr,*hi;float input[THOP],previous[THOP],r[TN],im[TN],sr[TN],si[TN],queue[2][4096];} ConvolutionTail;
#define TAIL_MAGIC UINT64_C(0x4153445441494c39)
static void clear_tail(ConvolutionTail *t){t->cursor=t->phase=t->queueCursor=0;t->workStage=-1;memset(t->hr,0,(size_t)t->parts*TBINS*2*sizeof(float));memset(t->input,0,sizeof t->input);memset(t->previous,0,sizeof t->previous);memset(t->r,0,sizeof t->r);memset(t->im,0,sizeof t->im);memset(t->sr,0,sizeof t->sr);memset(t->si,0,sizeof t->si);memset(t->queue,0,sizeof t->queue);}
static ConvolutionTail *get_tail(JNIEnv *e,jobject c){jobject b=(*e)->GetObjectField(e,c,c_tail);if(!b)return 0;jlong capacity=(*e)->GetDirectBufferCapacity(e,b);ConvolutionTail *t=(*e)->GetDirectBufferAddress(e,b);(*e)->DeleteLocalRef(e,b);if(!t||capacity<(jlong)sizeof *t||t->magic!=TAIL_MAGIC||t->bytes!=(size_t)capacity||t->parts<1||t->parts>512){bad(e,"tail plan bounds");return 0;}return t;}
JNIEXPORT jobject JNICALL EXPORT(createConvolutionTail)(JNIEnv *e,jclass owner,jfloatArray left,jfloatArray right,jint offset){
 (void)owner;int frames=(*e)->GetArrayLength(e,left);if(frames!=(*e)->GetArrayLength(e,right)||offset!=2048||frames<=offset){bad(e,"tail IR bounds");return 0;}int parts=(frames-offset+THOP-1)/THOP;if(parts<1||parts>512){bad(e,"tail partitions");return 0;}size_t bytes=sizeof(ConvolutionTail)+(size_t)parts*TBINS*6*sizeof(float);ConvolutionTail *t=calloc(1,bytes);if(!t)return 0;t->magic=TAIL_MAGIC;t->bytes=bytes;t->parts=parts;t->kr=(float*)(t+1);t->ki=t->kr+parts*2*TBINS;t->hr=t->ki+parts*2*TBINS;t->hi=t->hr+parts*TBINS;
 for(int ch=0;ch<2;ch++)for(int p=0;p<parts;p++){memset(t->r,0,sizeof t->r);memset(t->im,0,sizeof t->im);int at=offset+p*THOP,length=frames-at;if(length>THOP)length=THOP;(*e)->GetFloatArrayRegion(e,ch?right:left,at,length,t->r);if((*e)->ExceptionCheck(e)){free(t);return 0;}fft_tail(t->r,t->im,0);memcpy(t->kr+(ch*parts+p)*TBINS,t->r,(TN/2+1)*sizeof(float));memcpy(t->ki+(ch*parts+p)*TBINS,t->im,(TN/2+1)*sizeof(float));}clear_tail(t);jobject buffer=(*e)->NewDirectByteBuffer(e,t,(jlong)bytes);if(!buffer)free(t);return buffer;
}
/* A complete tail remains due five256-frame slots after input completion.
 * Use that existing slack to spread forward FFT, spectral sums and a stereo inverse
 * over four PCM blocks. Kernel order, every IR tap and output timing are unchanged. */
static void tail_accumulate(ConvolutionTail *t,int ch,int first,int end,float *sr,float *si){
 for(int p=first;p<end;p++){int ix=t->cursor-p;if(ix<0)ix+=t->parts;float *xr=t->hr+ix*TBINS,*xi=t->hi+ix*TBINS,*hr=t->kr+(ch*t->parts+p)*TBINS,*hi=t->ki+(ch*t->parts+p)*TBINS;int k=0;
#if defined(__ARM_NEON)
  for(;k<TN/2;k+=4){float32x4_t xrv=vld1q_f32(xr+k),xiv=vld1q_f32(xi+k),hrv=vld1q_f32(hr+k),hiv=vld1q_f32(hi+k);float32x4_t re=vsubq_f32(vmulq_f32(xrv,hrv),vmulq_f32(xiv,hiv)),iv=vaddq_f32(vmulq_f32(xrv,hiv),vmulq_f32(xiv,hrv));vst1q_f32(sr+k,vaddq_f32(vld1q_f32(sr+k),re));vst1q_f32(si+k,vaddq_f32(vld1q_f32(si+k),iv));}
#endif
  for(;k<=TN/2;k++){sr[k]+=xr[k]*hr[k]-xi[k]*hi[k];si[k]+=xr[k]*hi[k]+xi[k]*hr[k];}
 }
}
static void tail_publish_stereo(ConvolutionTail *t,int slots){
 pack_stereo_spectrum(t->sr,t->si,t->r,t->im,TN);fft_tail(t->sr,t->si,1);
 for(int n=0;n<THOP;n++){int at=(((t->queueCursor+slots)*HOP)+n)&4095;t->queue[0][at]+=t->sr[THOP+n];t->queue[1][at]+=t->si[THOP+n];}
}
static void tail_step(ConvolutionTail *t){
 int split=(t->parts+1)/2;
 if(t->workStage==0){
  memcpy(t->r,t->previous,THOP*sizeof(float));memcpy(t->r+THOP,t->input,THOP*sizeof(float));memcpy(t->previous,t->input,THOP*sizeof(float));fft_real_forward(t->r,t->im,TN,tail_reverse,&tail_cosine[0][0],&tail_sine[0][0]);memcpy(t->hr+t->cursor*TBINS,t->r,(TN/2+1)*sizeof(float));memcpy(t->hi+t->cursor*TBINS,t->im,(TN/2+1)*sizeof(float));
  memset(t->sr,0,sizeof t->sr);memset(t->si,0,sizeof t->si);tail_accumulate(t,0,0,split,t->sr,t->si);
 }else if(t->workStage==1){tail_accumulate(t,0,split,t->parts,t->sr,t->si);}
 else if(t->workStage==2){memset(t->r,0,sizeof t->r);memset(t->im,0,sizeof t->im);tail_accumulate(t,1,0,split,t->r,t->im);}
 else if(t->workStage==3){tail_accumulate(t,1,split,t->parts,t->r,t->im);tail_publish_stereo(t,2);t->cursor=(t->cursor+1)%t->parts;}
 if(++t->workStage==4)t->workStage=-1;
}
static void process_hybrid(float **a,int parts,int cursor,ConvolutionTail *t){
 process_convolution(a,parts,cursor);if(!t)return;
 memcpy(t->input+t->phase*HOP,a[4],HOP*sizeof(float));if(++t->phase==4){t->phase=0;t->workStage=0;}
 if(t->workStage>=0)tail_step(t);
 int at=t->queueCursor*HOP;for(int n=0;n<HOP;n++)for(int ch=0;ch<2;ch++){a[6+ch][n]+=t->queue[ch][at+n];t->queue[ch][at+n]=0;}t->queueCursor=(t->queueCursor+1)&15;
}
JNIEXPORT void JNICALL EXPORT(convolve)(JNIEnv *e,jclass owner,jobject c){
 (void)owner;if((*e)->PushLocalFrame(e,20)<0)return;DspFpuState fpuSaved=dsp_fpu_begin();
 jobjectArray storage=(*e)->GetObjectField(e,c,c_storage);float *a[12];int parts=(*e)->GetIntField(e,c,c_parts),cursor=(*e)->GetIntField(e,c,c_cursor),sizes[12]={parts*2*BINS,parts*2*BINS,parts*BINS,parts*BINS,HOP,HOP,HOP,HOP,N,N,N,N};
 for(int k=0;k<12;k++){jobject buffer=(*e)->GetObjectArrayElement(e,storage,k);a[k]=buffer?(*e)->GetDirectBufferAddress(e,buffer):0;if(!a[k]||(*e)->GetDirectBufferCapacity(e,buffer)!=(jlong)sizes[k]*4){bad(e,"native convolution buffers");goto done;}}
 jfloatArray input=(*e)->GetObjectField(e,c,c_input);(*e)->GetFloatArrayRegion(e,input,0,HOP,a[4]);if((*e)->ExceptionCheck(e))goto done;
 ConvolutionTail *tail=get_tail(e,c);if((*e)->ExceptionCheck(e))goto done;process_hybrid(a,parts,cursor,tail);
 jfloatArray left=(*e)->GetObjectField(e,c,c_left),right=(*e)->GetObjectField(e,c,c_right);(*e)->SetFloatArrayRegion(e,left,0,HOP,a[6]);(*e)->SetFloatArrayRegion(e,right,0,HOP,a[7]);
 done:dsp_fpu_end(fpuSaved);(*e)->PopLocalFrame(e,0);
}
JNIEXPORT void JNICALL EXPORT(clearConvolution)(JNIEnv *e,jclass owner,jobject c){
 (void)owner;ConvolutionTail *tail=get_tail(e,c);if((*e)->ExceptionCheck(e))return;if(tail)clear_tail(tail);jobjectArray storage=(*e)->GetObjectField(e,c,c_storage);for(int k=2;k<12;k++){jobject buffer=(*e)->GetObjectArrayElement(e,storage,k);void *ptr=(*e)->GetDirectBufferAddress(e,buffer);jlong size=(*e)->GetDirectBufferCapacity(e,buffer);if(ptr&&size>0)memset(ptr,0,(size_t)size);(*e)->DeleteLocalRef(e,buffer);}(*e)->DeleteLocalRef(e,storage);
}

JNIEXPORT jobject JNICALL EXPORT(allocateFloats)(JNIEnv *e,jclass owner,jfloatArray data){
 (void)owner;jsize len=(*e)->GetArrayLength(e,data);if(len<1||len>32*1024*1024){bad(e,"native allocation bounds");return 0;}float *p=malloc((size_t)len*4);if(!p)return 0;(*e)->GetFloatArrayRegion(e,data,0,len,p);if((*e)->ExceptionCheck(e)){free(p);return 0;}jobject b=(*e)->NewDirectByteBuffer(e,p,(jlong)len*4);if(!b)free(p);return b;
}
JNIEXPORT jobject JNICALL EXPORT(allocateInts)(JNIEnv *e,jclass owner,jintArray data){
 (void)owner;jsize len=(*e)->GetArrayLength(e,data);if(len<1||len>32*1024*1024){bad(e,"native allocation bounds");return 0;}jint *p=malloc((size_t)len*4);if(!p)return 0;(*e)->GetIntArrayRegion(e,data,0,len,p);if((*e)->ExceptionCheck(e)){free(p);return 0;}jobject b=(*e)->NewDirectByteBuffer(e,p,(jlong)len*4);if(!b)free(p);return b;
}
JNIEXPORT void JNICALL EXPORT(release)(JNIEnv *e,jclass owner,jobject buffer){(void)owner;free((*e)->GetDirectBufferAddress(e,buffer));}

static double filter_sample(double *f,double x){double y=f[0]*x+f[5];f[5]=f[1]*x-f[3]*y+f[6];f[6]=f[2]*x-f[4]*y;return y;}
JNIEXPORT void JNICALL EXPORT(mix)(JNIEnv *e,jclass owner,jdoubleArray state,jobjectArray channels,jshortArray output,jint frames,jobject conv,jdoubleArray metrics){
 (void)owner;int length=(*e)->GetArrayLength(e,state);if(length<49||length>512||frames<1||frames>256||(*e)->GetArrayLength(e,output)<frames*2){bad(e,"mix block bounds");return;}if((*e)->PushLocalFrame(e,24)<0)return;DspFpuState fpuSaved=dsp_fpu_begin();
 double stats[5]={0,0,1,0,0};
 double s[512],in[4][256];jshort out[512];(*e)->GetDoubleArrayRegion(e,state,0,length,s);for(int k=0;k<4;k++){jdoubleArray channel=(*e)->GetObjectArrayElement(e,channels,k);if((*e)->GetArrayLength(e,channel)<frames){bad(e,"mix channel bounds");goto done;}(*e)->GetDoubleArrayRegion(e,channel,0,frames,in[k]);}
 if((*e)->ExceptionCheck(e))goto done;int count0=(int)s[19],count1=(int)s[20];if(count0<0||count1<0||35+(count0+count1+2)*7!=length){bad(e,"mix filters");goto done;}
 float *a[12]={0};ConvolutionTail *tail=0;int fullParts=0,parts=0,cursor=0,position=0;if(conv){tail=get_tail(e,conv);if((*e)->ExceptionCheck(e))goto done;fullParts=(*e)->GetIntField(e,conv,c_full_parts);jobjectArray storage=(*e)->GetObjectField(e,conv,c_storage);parts=(*e)->GetIntField(e,conv,c_parts);cursor=(*e)->GetIntField(e,conv,c_cursor);position=(*e)->GetIntField(e,conv,c_position);int sizes[12]={parts*2*BINS,parts*2*BINS,parts*BINS,parts*BINS,HOP,HOP,HOP,HOP,N,N,N,N};for(int k=0;k<12;k++){jobject buffer=(*e)->GetObjectArrayElement(e,storage,k);a[k]=(*e)->GetDirectBufferAddress(e,buffer);if(!a[k]||(*e)->GetDirectBufferCapacity(e,buffer)!=(jlong)sizes[k]*4){bad(e,"mix convolution buffers");goto done;}}}
 for(int n=0;n<frames;n++){
  s[0]+=(s[8]-s[0])*s[22];s[2]+=(s[10]-s[2])*s[21];for(int k=0;k<3;k++)s[4+k]+=(s[12+k]-s[4+k])*s[21];s[3]+=(s[11]-s[3])*s[21];for(int k=0;k<3;k++)s[15+k]+=(s[32+k]-s[15+k])*s[21];
  double x=in[0][n]*s[4]+in[1][n]*s[5]+in[2][n]*s[6]+in[3][n],y0=x*s[26],y1=x*s[29];int at=35;
  for(int k=0;k<count0;k++,at+=7)y0=filter_sample(s+at,y0);for(int k=0;k<count1;k++,at+=7)y1=filter_sample(s+at,y1);
  double dry=(y0*s[27]+x*s[28])*(1-s[2])+(y1*s[30]+x*s[31])*s[2],left=dry,right=dry;
  if(conv){double wet=(in[0][n]*s[15]+in[1][n]*s[16]+in[2][n]*s[17])*s[3];if(fabs(wet)>1e-10)s[7]=fullParts*256+1024;if(s[7]>0){s[7]--;left+=filter_sample(s+at,a[6][position])*s[18];right+=filter_sample(s+at+7,a[7][position])*s[18];a[4][position]=(float)wet;if(++position==HOP){position=0;struct timespec c0,c1;clock_gettime(CLOCK_MONOTONIC,&c0);process_hybrid(a,parts,cursor,tail);clock_gettime(CLOCK_MONOTONIC,&c1);stats[0]+=(double)(c1.tv_sec-c0.tv_sec)*1e9+(c1.tv_nsec-c0.tv_nsec);cursor=(cursor+1)%parts;}}}
  left=left*s[0]*s[9];right=right*s[0]*s[9];double wanted=output_gain(maximum(fabs(left),fabs(right)));s[1]+=(wanted-s[1])*(wanted<s[1]?s[23]:s[24]);double amplitude=maximum(fabs(left*s[1]),fabs(right*s[1]));if(amplitude>stats[1])stats[1]=amplitude;if(s[1]<stats[2])stats[2]=s[1];if(amplitude>.7)stats[3]++;if(amplitude>.97)stats[4]++;out[n*2]=pcm16(left*s[1]);out[n*2+1]=pcm16(right*s[1]);
 }
 if(conv){(*e)->SetIntField(e,conv,c_cursor,cursor);(*e)->SetIntField(e,conv,c_position,position);jfloatArray left=(*e)->GetObjectField(e,conv,c_left),right=(*e)->GetObjectField(e,conv,c_right);(*e)->SetFloatArrayRegion(e,left,0,HOP,a[6]);(*e)->SetFloatArrayRegion(e,right,0,HOP,a[7]);}
 if((*e)->GetArrayLength(e,metrics)!=5){bad(e,"mix metrics bounds");goto done;}(*e)->SetDoubleArrayRegion(e,metrics,0,5,stats);
 (*e)->SetDoubleArrayRegion(e,state,0,length,s);(*e)->SetShortArrayRegion(e,output,0,frames*2,out);
 done:dsp_fpu_end(fpuSaved);(*e)->PopLocalFrame(e,0);
}

/* One-shot envelopes and interpolation share the same operation order as the
 * Java reference, but run as one block so transient voices cannot monopolize
 * the API19 interpreter. PCM is allocated by the loader, never here. */
JNIEXPORT void JNICALL EXPORT(shots)(JNIEnv *e,jclass owner,jobjectArray active,jint count,jobjectArray channels,jint frames){
 (void)owner;if(count<0||count>18||frames<1||frames>256||(*e)->GetArrayLength(e,active)<count||(*e)->GetArrayLength(e,channels)!=4){bad(e,"shot block bounds");return;}if((*e)->PushLocalFrame(e,80)<0)return;DspFpuState fpuSaved=dsp_fpu_begin();
 typedef struct {jobject object;float *pcm;int length,role,rate,retire,total;double pos,age,duration,gain,volume;} ActiveShot;
 ActiveShot shots[18];double pcm[4][256];jdoubleArray channel[4];
 for(int k=0;k<4;k++){channel[k]=(*e)->GetObjectArrayElement(e,channels,k);if(!channel[k]||(*e)->GetArrayLength(e,channel[k])<frames){bad(e,"shot channel bounds");goto done;}(*e)->GetDoubleArrayRegion(e,channel[k],0,frames,pcm[k]);}
 if((*e)->ExceptionCheck(e))goto done;
 for(int k=0;k<count;k++){ActiveShot *s=shots+k;s->object=(*e)->GetObjectArrayElement(e,active,k);if(!s->object){bad(e,"shot object");goto done;}jobject w=(*e)->GetObjectField(e,s->object,shot_wave),fx=(*e)->GetObjectField(e,s->object,shot_effect);if(!w||!fx){bad(e,"shot source");goto done;}jobject buffer=(*e)->GetObjectField(e,w,w_buffer);if(!buffer){bad(e,"unprepared shot PCM");goto done;}s->pcm=(*e)->GetDirectBufferAddress(e,buffer);jlong bytes=(*e)->GetDirectBufferCapacity(e,buffer);if(!s->pcm||bytes<8||bytes>128*1024*1024||bytes%4){bad(e,"shot PCM bounds");goto done;}s->length=(int)(bytes/4);s->rate=(*e)->GetIntField(e,w,w_rate);s->role=(*e)->GetIntField(e,s->object,shot_role);s->retire=(*e)->GetIntField(e,s->object,shot_retire);s->total=(*e)->GetIntField(e,s->object,shot_retire_total);s->pos=(*e)->GetDoubleField(e,s->object,shot_pos);s->age=(*e)->GetDoubleField(e,s->object,shot_age);s->duration=(*e)->GetDoubleField(e,s->object,shot_duration);s->gain=(*e)->GetDoubleField(e,s->object,shot_gain);s->volume=(*e)->GetDoubleField(e,fx,fx_volume);if(s->rate<1000||s->rate>384000||s->pos<0||!isfinite(s->pos)||s->age<0||!isfinite(s->age)||s->duration<=0||!isfinite(s->duration)){bad(e,"shot state");goto done;}}
 for(int n=0;n<frames;n++)for(int k=count-1;k>=0;k--){ActiveShot *s=shots+k;if(s->age>=s->duration||s->pos>=s->length-1||(s->total>0&&s->retire<=0)){if(s->total>0)s->retire=0;continue;}int i=(int)s->pos;double frac=s->pos-i,attack=fmin(.0015,s->duration/4),release=fmin(.035,s->duration/3),env=fmin(1,fmin(s->age/attack,(s->duration-s->age)/release));if(s->total>0){double t=s->retire/(double)s->total;env*=t*t*(3-2*t);s->retire--;}double value=(s->pcm[i]+(s->pcm[i+1]-s->pcm[i])*frac)*s->gain*s->volume*.7*fmax(0,env);int role=s->role==1?0:s->role==2?1:3;pcm[role][n]+=value;s->age+=1.0/RATE;s->pos+=s->rate/(double)RATE;}
 for(int k=0;k<count;k++){(*e)->SetDoubleField(e,shots[k].object,shot_pos,shots[k].pos);(*e)->SetDoubleField(e,shots[k].object,shot_age,shots[k].age);(*e)->SetIntField(e,shots[k].object,shot_retire,shots[k].retire);}for(int k=0;k<4;k++)(*e)->SetDoubleArrayRegion(e,channel[k],0,frames,pcm[k]);
 done:dsp_fpu_end(fpuSaved);(*e)->PopLocalFrame(e,0);
}

/* Loader-only MS ADPCM decoding. Same integer predictor, adaptation and saturation
 * as the Java reference; bounded per-block copies and no critical-array pins. */
static int decode_adpcm_block(const unsigned char *b,int align,float *pcm){
 static const int coef[7][2]={{256,0},{512,-256},{0,0},{192,64},{240,0},{460,-208},{392,-232}};
 static const int adapt[16]={230,230,230,230,307,409,512,614,768,614,512,409,307,230,230,230};
 int pred=b[0];if(pred>=7)return -1;
  int delta=(int16_t)(b[1]|b[2]<<8),a=(int16_t)(b[3]|b[4]<<8),z=(int16_t)(b[5]|b[6]<<8),n=0;pcm[n++]=z/32768.f;pcm[n++]=a/32768.f;
  for(int q=7;q<align;q++)for(int shift=4;shift>=0;shift-=4){int nib=(b[q]>>shift)&15;int value=(a*coef[pred][0]+z*coef[pred][1])/256+(nib<8?nib:nib-16)*delta;
   if(value< -32768)value=-32768;else if(value>32767)value=32767;z=a;a=value;delta=adapt[nib]*delta/256;if(delta<16)delta=16;else if(delta>INT32_MAX/768)delta=INT32_MAX/768;pcm[n++]=value/32768.f;}
 return n;
}
JNIEXPORT void JNICALL EXPORT(decodeAdpcm)(JNIEnv *e,jclass owner,jbyteArray raw,jint offset,jint bytes,jint align,jfloatArray output){
 (void)owner;if(!raw||!output||offset<0||bytes<0||align<8||align>8192||bytes%align||offset>(*e)->GetArrayLength(e,raw)-bytes){bad(e,"ADPCM input bounds");return;}
 int64_t frames=(int64_t)(bytes/align)*((align-7)*2+2);if(frames<1||frames!=(*e)->GetArrayLength(e,output)){bad(e,"ADPCM output bounds");return;}
 jbyte data[8192];jfloat pcm[16384];int out=0;
 for(int at=0;at<bytes;at+=align){(*e)->GetByteArrayRegion(e,raw,offset+at,align,data);if((*e)->ExceptionCheck(e))return;
  int n=decode_adpcm_block((const unsigned char*)data,align,pcm);if(n<0){bad(e,"ADPCM predictor");return;}
  (*e)->SetFloatArrayRegion(e,output,out,n,pcm);if((*e)->ExceptionCheck(e))return;out+=n;
 }
}

/* Per-stem envelopes use the original Java operation order, with no per-sample VM crossings. */
JNIEXPORT void JNICALL EXPORT(stemEnvelope)(JNIEnv *e,jclass owner,jdoubleArray state,jdoubleArray samples,jfloatArray output,jint offset,jint frames){
 (void)owner;if(!state||!samples||!output||frames<1||frames>256||offset<0||(*e)->GetArrayLength(e,state)!=8||(*e)->GetArrayLength(e,samples)<frames||offset>(*e)->GetArrayLength(e,output)-frames){bad(e,"stem envelope bounds");return;}
 double s[8],in[256];float out[256];(*e)->GetDoubleArrayRegion(e,state,0,8,s);(*e)->GetDoubleArrayRegion(e,samples,0,frames,in);if((*e)->ExceptionCheck(e))return;for(int i=0;i<8;i++)if(!isfinite(s[i])){bad(e,"stem finite state");return;}if(s[6]<0||s[6]>2880||(s[7]!=0&&s[7]!=1)){bad(e,"stem state bounds");return;}DspFpuState saved=dsp_fpu_begin();double sum=0;int remaining=(int)s[6];
 for(int n=0;n<frames;n++){s[0]+=(s[3]-s[0])*bank_alpha;s[1]+=(s[4]-s[1])*bank_alpha;if(s[4]==0&&s[1]<1e-12)s[1]=0;sum+=s[0];s[2]+=(s[5]-s[2])*bank_alpha;if(s[5]==0&&s[2]<1e-12)s[2]=0;double value=s[7]==0?0:in[n];double shift=remaining>0?1-.18*sin((1-remaining--/2880.0)*3.141592653589793):1;value*=s[2]*.42*shift;if(fabs(value)>.85)value=copysign(fmin(.9799999,.85+.13*tanh((fabs(value)-.85)/.13)),value);out[n]=(float)value;}
 s[6]=remaining;s[7]=sum;dsp_fpu_end(saved);(*e)->SetDoubleArrayRegion(e,state,0,8,s);(*e)->SetFloatArrayRegion(e,output,offset,frames,out);
}

/* The authenticated bank loader can decode and seam into owned native memory.
 * No large managed float[] is created. The original decoder remains the effects/
 * reference path. Java validates the RIFF format and all seven coefficients first. */
static int seam_bank_pcm(float *pcm,int frames,int fade,double gain){
 if(!pcm||frames<1||fade<0||fade>frames/4||(fade!=0&&fade<2)||!isfinite(gain))return -1;
 float *prefix=fade?malloc((size_t)fade*sizeof(float)):0;if(fade&&!prefix)return 0;if(fade)memcpy(prefix,pcm,(size_t)fade*sizeof(float));int samples=frames-fade;
 for(int n=0;n<samples-fade;n++)pcm[n]=(float)(pcm[n+fade]*gain);
 if(fade){for(int n=0;n<fade;n++){double t=n/(double)(fade-1)*3.141592653589793/2;pcm[samples-fade+n]=(float)((pcm[frames-fade+n]*cos(t)+prefix[n]*sin(t))*gain);}free(prefix);}
 for(int n=0;n<samples;n++)if(!isfinite(pcm[n]))return -1;return 1;
}
JNIEXPORT jobject JNICALL EXPORT(decodeBankAdpcm)(JNIEnv *e,jclass owner,jbyteArray raw,jint offset,jint bytes,jint align,jint frames,jint fade,jdouble gain){
 (void)owner;int length=raw?(*e)->GetArrayLength(e,raw):0;
 if(offset<0||bytes<=0||offset>length||bytes>length-offset||align<8||align>8192||bytes%align||frames<1||frames>32*1024*1024||fade<0||fade>frames/4||(fade!=0&&fade<2)||!isfinite(gain)||(uint64_t)(bytes/align)*(uint64_t)((align-7)*2+2)!=(uint64_t)frames){bad(e,"native bank ADPCM bounds");return 0;}
 float *pcm=malloc((size_t)frames*sizeof(float));if(!pcm)return 0;jbyte block[8192];int out=0;
 for(int at=0;at<bytes;at+=align){(*e)->GetByteArrayRegion(e,raw,offset+at,align,block);if((*e)->ExceptionCheck(e)){free(pcm);return 0;}int n=decode_adpcm_block((const unsigned char*)block,align,pcm+out);if(n<0){free(pcm);bad(e,"ADPCM predictor");return 0;}out+=n;}
 int samples=frames-fade,seamed=seam_bank_pcm(pcm,frames,fade,gain);if(seamed<=0){free(pcm);if(seamed<0)bad(e,"native bank PCM finite");return 0;}
 if(fade){float *trimmed=realloc(pcm,(size_t)samples*sizeof(float));if(!trimmed){free(pcm);return 0;}pcm=trimmed;}
 jobject buffer=(*e)->NewDirectByteBuffer(e,pcm,(jlong)samples*4);if(!buffer)free(pcm);return buffer;
}
static float *checked_pcm(JNIEnv *e,jobject buffer,int *frames){
 jlong bytes=buffer?(*e)->GetDirectBufferCapacity(e,buffer):-1;float *pcm=buffer?(*e)->GetDirectBufferAddress(e,buffer):0;
 if(!pcm||bytes<4||bytes>128*1024*1024||bytes%4){bad(e,"native PCM buffer bounds");return 0;}*frames=(int)(bytes/4);return pcm;
}
JNIEXPORT jdouble JNICALL EXPORT(peakPcm)(JNIEnv *e,jclass owner,jobject buffer){
 (void)owner;int count=0;float *pcm=checked_pcm(e,buffer,&count);if(!pcm)return 0;double peak=0;for(int n=0;n<count;n++){if(!isfinite(pcm[n])){bad(e,"native PCM finite");return 0;}double v=fabs(pcm[n]);if(v>peak)peak=v;}return peak;
}
JNIEXPORT void JNICALL EXPORT(scalePcm)(JNIEnv *e,jclass owner,jobject buffer,jdouble scale){
 (void)owner;if(!isfinite(scale)){bad(e,"native PCM scale");return;}int count=0;float *pcm=checked_pcm(e,buffer,&count);if(!pcm)return;for(int n=0;n<count;n++){float value=(float)(pcm[n]*scale);if(!isfinite(value)){bad(e,"native PCM finite");return;}pcm[n]=value;}
}
