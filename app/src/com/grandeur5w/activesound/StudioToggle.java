package com.grandeur5w.activesound;
import android.content.Context;import android.graphics.Canvas;import android.graphics.Paint;import android.graphics.drawable.*;import android.widget.Switch;
/** Native switch semantics and gestures, with the studio's cyan and neutral-black finish. */
final class StudioToggle extends Switch {
 private final Paint knob=new Paint(Paint.ANTI_ALIAS_FLAG);
 StudioToggle(Context context){super(context);setTextOn("");setTextOff("");setSwitchMinWidth(dp(48));setSwitchPadding(dp(12));setThumbTextPadding(0);
  GradientDrawable hit=new GradientDrawable();hit.setColor(android.graphics.Color.TRANSPARENT);hit.setSize(dp(28),dp(28));setThumbDrawable(hit);
  StateListDrawable track=new StateListDrawable();track.addState(new int[]{android.R.attr.state_checked},pill(0xff293e51,0xff8eafcb,52,28));track.addState(new int[]{},pill(0xff262626,0xff4b4b4b,52,28));setTrackDrawable(track);
 }
 @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float right=getWidth()-getPaddingRight(),y=getHeight()/2f;float x=right-dp(isChecked()?14:38);knob.setColor(isChecked()?0xffaacae6:0xffb2b2b2);canvas.drawCircle(x,y,dp(10),knob);knob.setColor(isChecked()?0xffdce9f4:0xffd3d3d3);knob.setStyle(Paint.Style.STROKE);knob.setStrokeWidth(dp(1));canvas.drawCircle(x,y,dp(10),knob);knob.setStyle(Paint.Style.FILL);}
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 GradientDrawable pill(int color,int border,int w,int h){GradientDrawable shape=new GradientDrawable();shape.setColor(color);shape.setCornerRadius(dp(h/2));shape.setStroke(dp(1),border);shape.setSize(dp(w),dp(h));return shape;}
}
