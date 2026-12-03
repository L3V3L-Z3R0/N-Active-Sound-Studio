package com.grandeur5w.activesound;
import android.content.Context;import android.graphics.Bitmap;import android.graphics.BitmapFactory;import android.os.Handler;import android.widget.ImageView;import android.util.LruCache;import java.io.InputStream;import java.util.concurrent.*;
/** Small, cancellable image work: a departed screen cannot keep decoding its entire catalog. */
final class StudioImages {
 private final Context context;private final Handler handler;private volatile int generation;private volatile boolean closed;
 private final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(4*1024*1024){protected int sizeOf(String key,Bitmap bitmap){return bitmap.getByteCount();}};
 private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<Runnable>(16),new ThreadFactory(){public Thread newThread(final Runnable task){return new Thread(new Runnable(){public void run(){android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);task.run();}},"studio-images");}},new ThreadPoolExecutor.DiscardOldestPolicy());
 StudioImages(Context c,Handler h){context=c.getApplicationContext();handler=h;}
 void beginScreen(){generation++;worker.getQueue().clear();}
 void close(){closed=true;beginScreen();worker.shutdownNow();cache.evictAll();}
 int pending(){return worker.getQueue().size();}
 void bind(final ImageView view,final String path,final int width,final int height){
  if(closed||path==null||path.length()==0)return;final Object ticket=new Object();view.setTag(ticket);final int screen=generation;final String key=path+"@"+width+"x"+height;Bitmap hit=cache.get(key);if(hit!=null){view.setImageBitmap(hit);return;}
  worker.execute(new Runnable(){boolean current(){return !closed&&screen==generation&&view.getTag()==ticket;}public void run(){InputStream in=null;try{
   if(!current())return;Bitmap bitmap=cache.get(key);
   if(bitmap==null){in=StudioAssets.open(context,path);BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeStream(in,null,bounds);in.close();in=null;if(!current())return;
    BitmapFactory.Options options=new BitmapFactory.Options();int size=1;while(bounds.outWidth/(size*2)>=width&&bounds.outHeight/(size*2)>=height)size*=2;options.inSampleSize=size;options.inPreferredConfig=Bitmap.Config.RGB_565;
    in=StudioAssets.open(context,path);bitmap=BitmapFactory.decodeStream(in,null,options);if(bitmap==null)return;if(!current()){bitmap.recycle();return;}cache.put(key,bitmap);
   }
   final Bitmap decoded=bitmap;handler.post(new Runnable(){public void run(){if(current())view.setImageBitmap(decoded);}});
  }catch(Exception ignored){}finally{if(in!=null)try{in.close();}catch(Exception ignored){}}}});
 }
}
