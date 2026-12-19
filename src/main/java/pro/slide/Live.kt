package pro.slide

import android.app.Activity
import android.media.*
import java.io.*
import android.content.*
import android.graphics.*
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.ImageReader
import android.media.projection.*
import android.net.Uri
import android.os.*
import android.view.Display
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.*

const val SCREEN_URI="slideextract://screen"
const val YOUTUBE_PACKAGE="com.google.android.youtube"
val Project.screen get()=uri==SCREEN_URI
val Project.live get()=screen || uri.startsWith("https://www.youtube.com/")
val Project.playbackPackage:String? get()=when{
 !live || voice=="off" || soundUri.isNotEmpty()->null
 screen->source.takeIf{it.isNotBlank()}
 else->YOUTUBE_PACKAGE
}

fun Context.openLecture(link:LectureLink,ms:Long=link.start){
 try{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(link.url(ms))))}
 catch(_:ActivityNotFoundException){message("Open YouTube or install a browser")}
}

data class ShareSize(val w:Int,val h:Int)
fun captureSize(width:Int,height:Int):ShareSize{
 require(width>0 && height>0)
 val scale=minOf(1.0,1920.0/max(width,height),sqrt(2_100_000.0/width/height))
 fun even(n:Int)=((n*scale).toInt() and -2).coerceAtLeast(2)
 return ShareSize(even(width),even(height))
}

private fun Image.frame():Bitmap {
 val plane=planes[0]
 val buffer=plane.buffer
 check(plane.pixelStride==4 && plane.rowStride>=width*4)
 val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
 if(plane.rowStride==width*4)bitmap.copyPixelsFromBuffer(buffer)
 else {
    // The last row may not include the usual alignment padding.
    val row=IntArray(width)
    val pixels=buffer.order(java.nio.ByteOrder.nativeOrder()).asIntBuffer()
    for(y in 0 until height){
       pixels.position(y*(plane.rowStride/4))
       pixels.get(row,0,width)
       // RGBA bytes as a native Int have red and blue in the opposite order.
       for(x in row.indices){
          val v=row[x]
          row[x]=(v and 0xff00ff00.toInt()) or ((v and 255) shl 16) or ((v ushr 16) and 255)
       }
       bitmap.setPixels(row,0,width,0,y,width,1)
    }
 }
 return bitmap
}

@Suppress("DEPRECATION")
private fun DisplayManager.realSize():ShareSize {
 val metrics=android.util.DisplayMetrics()
 getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
 return captureSize(metrics.widthPixels,metrics.heightPixels)
}

// Use one user grant and one virtual display. Rotation and app-window changes
// replace only the image queue, never re-use the projection token.
fun capture(c:Context,grant:Intent,p:Project,keep:()->Boolean,consume:Consumer):Long{
 val projection=checkNotNull(c.getSystemService(MediaProjectionManager::class.java)
   .getMediaProjection(Activity.RESULT_OK,grant))
 val manager=c.getSystemService(DisplayManager::class.java)
 val dpi=c.resources.configuration.densityDpi
 val handler=Handler(Looper.getMainLooper())
 val requested=AtomicReference(manager.realSize())
 val callback=object:MediaProjection.Callback(){
   override fun onStop(){ Processor.pause=true }
   override fun onCapturedContentResize(width:Int,height:Int){
      if(width>0 && height>0)requested.set(captureSize(width,height))
   }
 }
 projection.registerCallback(callback,handler)
 try{
   var size=requested.get()
   fun queue()=ImageReader.newInstance(size.w,size.h,PixelFormat.RGBA_8888,3)
   var reader=queue()
   var latest:Bitmap?=null
   try{
     val display=checkNotNull(projection.createVirtualDisplay("SlideExtract",size.w,size.h,dpi,
       DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.surface,null,handler))
     try{
       val start=youtubeLink(p.uri)?.start?:0L
       val begin=SystemClock.elapsedRealtime()+3500L
       val cc=if(p.lightZoom)LiveCc(c,p) else null
       val captions=if(p.screen && p.captions && !p.lightZoom)CaptionStrips(c,p) else null
       val audio=p.playbackPackage?.let{Playback(c,p,projection,it,begin)}
       try{
         var next=begin;var checkSize=0L
         while(keep()){
            val now=SystemClock.elapsedRealtime()
            if(now-begin>14400000L)break
            if(Build.VERSION.SDK_INT<34 && now>=checkSize){
               checkSize=now+1000
               requested.set(manager.realSize())
            }
            val change=requested.get()
            if(size!=change){
               latest?.recycle();latest=null
               size=change
               display.surface=null
               reader.close()
               reader=queue()
               display.resize(size.w,size.h,dpi)
               display.surface=reader.surface
            }
            if(now<next){Thread.sleep(min(100L,next-now));continue}
            // A static presentation may send a single image. Re-evaluate the
            // last visible frame on the debounce timer until another arrives.
            val image=reader.acquireLatestImage()
            if(image!=null){
               latest?.recycle()
               latest=image.use{it.frame()}
            }
            val frame=latest
            if(frame==null){Thread.sleep(90);continue}
            val at=start+((now-begin)*p.speed).toLong()
            if(image!=null){captions?.offer(frame,at);cc?.offer(frame,at)}
            next=now+consume(at){limit->
               val scale=min(1f,limit.toFloat()/max(frame.width,frame.height))
               if(scale>=1)frame.copy(Bitmap.Config.ARGB_8888,false)
               else Bitmap.createScaledBitmap(frame,max(1,(frame.width*scale).toInt()),
                     max(1,(frame.height*scale).toInt()),true)
            }
         }
         return start+((SystemClock.elapsedRealtime()-begin).coerceAtLeast(0)*p.speed).toLong()
       }finally{audio?.close();cc?.close()}
     }finally{display.release()}
   }finally{latest?.recycle();reader.close()}
 }finally{projection.unregisterCallback(callback);projection.stop()}
}

// Only opt-in, UID-scoped media playback. No microphone or call recording.
@Suppress("DEPRECATION")
private class Playback(c:Context,p:Project,projection:MediaProjection,app:String,begin:Long):AutoCloseable {
 @Volatile private var stop=false
 private val thread=kotlin.concurrent.thread(name="Lecture playback"){
   val file=c.recording(p)
   var rec:AudioRecord?=null
   var audible=false
   var warned=false
   fun alert(){
      Processor.captureAudio.value="No audio · لا صوت"
      if(warned)return
      warned=true
      Handler(Looper.getMainLooper()).post{c.message("No audio yet · لم يصل صوت. تحقق من التطبيق أو استخدم تسجيل الجهاز")}
   }
   try{
     if(c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
        return@thread
     val uid=c.packageManager.getApplicationInfo(app,0).uid
     check(uid!=c.applicationInfo.uid)
     val config=AudioPlaybackCaptureConfiguration.Builder(projection)
       .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
       .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
       .addMatchingUsage(AudioAttributes.USAGE_GAME)
       .addMatchingUid(uid).build()
     val fmt=AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
       .setChannelMask(AudioFormat.CHANNEL_IN_MONO).setSampleRate(16000).build()
     val input=AudioRecord.Builder().setAudioPlaybackCaptureConfig(config)
       .setAudioFormat(fmt).setBufferSizeInBytes(64000).build()
     rec=input
     val buf=ByteArray(6400)
     while(!stop && SystemClock.elapsedRealtime()<begin)Thread.sleep(35)
     if(!stop){
       input.startRecording()
       file.outputStream().buffered().use{out->
         while(!stop && file.parentFile!!.usableSpace>100L*1024*1024){
           if(!audible && !warned && SystemClock.elapsedRealtime()-begin>12000)alert()
           val n=input.read(buf,0,buf.size,AudioRecord.READ_NON_BLOCKING)
           if(n<0)break
           if(n==0){Thread.sleep(25);continue}
           if(!audible && audiblePcm(buf,n)){audible=true;Processor.captureAudio.value="Audio ✓"}
           out.write(buf,0,n)
         }
       }
     }
   }catch(_:SecurityException){
     if(!audible)file.delete()
     Handler(Looper.getMainLooper()).post{c.message("Audio permission lost · أُلغي إذن الصوت")}
   }catch(_:Exception){alert()}finally{
     rec?.release()
     if(!audible)file.delete()
   }
 }
 override fun close(){stop=true;thread.join(2500)}
}
fun audiblePcm(buf:ByteArray,count:Int):Boolean{
 var loud=0
 for(i in 0 until count-1 step 2){
   val sample=(buf[i].toInt() and 255) or (buf[i+1].toInt() shl 8)
   if(abs(sample)>100 && ++loud>=12)return true
 }
 return false
}
