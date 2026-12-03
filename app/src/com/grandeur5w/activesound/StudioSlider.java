package com.grandeur5w.activesound;
import android.content.Context;import android.graphics.*;import android.graphics.drawable.GradientDrawable;import android.widget.SeekBar;
/** Allocation-free N-cyan rail, subtle ticks and a machined pill handle. Native touch/accessibility. */
final class StudioSlider extends SeekBar {
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final RectF rect=new RectF();private final float density;private Shader gradient;
 StudioSlider(Context context){super(context);density=getResources().getDisplayMetrics().density;setPadding(dp(12),0,dp(12),0);setMinimumHeight(dp(38));GradientDrawable hit=new GradientDrawable();hit.setColor(Color.TRANSPARENT);hit.setSize(dp(26),dp(30));setThumb(hit);setThumbOffset(dp(13));setProgressDrawable(null);setBackgroundColor(Color.TRANSPARENT);}
 private int dp(int x){return Math.round(x*density);}
 @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){super.onSizeChanged(w,h,oldW,oldH);gradient=new LinearGradient(getPaddingLeft(),0,Math.max(getPaddingLeft()+1,w-getPaddingRight()),0,0xff6f95b7,0xffc7ddef,Shader.TileMode.CLAMP);}
 @Override protected synchronized void onDraw(Canvas canvas){float left=getPaddingLeft(),right=getWidth()-getPaddingRight(),y=getHeight()/2f,x=left+(right-left)*(getMax()==0?0:getProgress()/(float)getMax());float rail=dp(6),radius=rail/2;
  paint.setShader(null);paint.setColor(0xff0b1016);rect.set(left,y-radius-1,right,y+radius+1);canvas.drawRoundRect(rect,radius+1,radius+1,paint);paint.setColor(0xff35414e);rect.set(left,y-radius,right,y+radius);canvas.drawRoundRect(rect,radius,radius,paint);
  paint.setShader(gradient);rect.set(left,y-radius,x,y+radius);canvas.drawRoundRect(rect,radius,radius,paint);paint.setShader(null);
  for(int i=1;i<4;i++){float tick=left+(right-left)*i/4;paint.setColor(tick<x?0x66aacae6:0xff485460);canvas.drawRect(tick,y+dp(9),tick+dp(1),y+dp(12),paint);}
  if(isPressed()){paint.setColor(0x30aacae6);canvas.drawCircle(x,y,dp(18),paint);}paint.setColor(0xff0a1118);rect.set(x-dp(8),y-dp(13),x+dp(8),y+dp(13));canvas.drawRoundRect(rect,dp(6),dp(6),paint);paint.setColor(isPressed()?0xffe9faff:0xffaacae6);rect.inset(dp(1),dp(1));canvas.drawRoundRect(rect,dp(5),dp(5),paint);paint.setColor(0xff376374);canvas.drawRect(x-dp(1),y-dp(5),x+dp(1),y+dp(5),paint);
 }
}
