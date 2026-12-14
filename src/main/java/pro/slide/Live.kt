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
import kotlin.math.*

val Project.live get()=uri.startsWith("https://www.youtube.com/")
fun Context.openLecture(link:LectureLink,ms:Long=link.start){
 try{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(link.url(ms))))}
 catch(_:ActivityNotFoundException){message("Open YouTube or install a browser")}
}

private fun Image.frame():Bitmap {
 val plane=planes[0]
 val buffer=plane.buffer
 check(plane.pixelStride==4)
 val bitmap=Bitmap.createBitmap(plane.rowStride/4,height,Bitmap.Config.ARGB_8888)
 bitmap.copyPixelsFromBuffer(buffer)
 val cropped=Bitmap.createBitmap(bitmap,0,0,width,height)
 if(cropped!==bitmap)bitmap.recycle()
 return cropped
}

// A fresh user consent token is required for every session. Optional playback capture is restricted to YouTube media.
fun capture(c:Context,grant:Intent,p:Project,keep:()->Boolean,consume:Consumer){
 val projection=checkNotNull(c.getSystemService(MediaProjectionManager::class.java)
   .getMediaProjection(Activity.RESULT_OK,grant))
 val dims=c.resources.displayMetrics
 val handler=Handler(Looper.getMainLooper())
 val callback=object:MediaProjection.Callback(){
   override fun onStop(){ Processor.pause=true }
 }
 projection.registerCallback(callback,handler)
 try{
   val w=1600;val h=900
   val start=youtubeLink(p.uri)?.start?:0L
   ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,3).use{reader->
     val display=projection.createVirtualDisplay("SlideExtract",w,h,dims.densityDpi,
       DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.surface,null,handler)
     val audio=if(p.voice=="off")null else Playback(c,p,projection)
     try{
       val began=SystemClock.elapsedRealtime()
       var last=0L
       while(keep()){
          val now=SystemClock.elapsedRealtime()
          val elapsed=now-began
          if(elapsed>14400000L)break
          if(elapsed<3500 || now<last){Thread.sleep(90);continue}
          val img=reader.acquireLatestImage()
          if(img==null){Thread.sleep(90);continue}
          val frame=img.use{it.frame()}
          try{
             // Timestamp assumes uninterrupted playback at the selected rate.
             val at=start+((elapsed-3500)*p.speed).toLong()
             last=now+consume(at){size->
                if(size>=w)frame.copy(Bitmap.Config.ARGB_8888,false)
                else Bitmap.createScaledBitmap(frame,size,size*h/w,true)
             }
          }finally{frame.recycle()}
       }
     }finally{audio?.close();display.release()}
   }
 }finally{projection.unregisterCallback(callback);projection.stop()}
}

@Suppress("DEPRECATION")
private class Playback(c:Context,p:Project,projection:MediaProjection):AutoCloseable {
 @Volatile private var stop=false
 private val thread=kotlin.concurrent.thread(name="YouTube playback"){
   val file=c.recording(p)
   var rec:AudioRecord?=null
   try{
     if(c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
        return@thread
     val uid=c.packageManager.getApplicationInfo("com.google.android.youtube",0).uid
     val config=AudioPlaybackCaptureConfiguration.Builder(projection)
       .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUid(uid).build()
     val fmt=AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
       .setChannelMask(AudioFormat.CHANNEL_IN_MONO).setSampleRate(16000).build()
     val input=AudioRecord.Builder().setAudioPlaybackCaptureConfig(config)
       .setAudioFormat(fmt).setBufferSizeInBytes(64000).build()
     rec=input
     val buf=ByteArray(6400)
     val end=SystemClock.elapsedRealtime()+3500
     while(!stop && SystemClock.elapsedRealtime()<end)Thread.sleep(60)
     if(!stop){
       input.startRecording()
       file.outputStream().buffered().use{out->
         while(!stop && file.parentFile!!.usableSpace>100L*1024*1024){
           val n=input.read(buf,0,buf.size,AudioRecord.READ_NON_BLOCKING)
           if(n<0)break
           if(n==0)Thread.sleep(25) else out.write(buf,0,n)
         }
       }
     }
   }catch(_:SecurityException){
     // The user can revoke playback capture between checking and starting.
     file.delete()
     Handler(Looper.getMainLooper()).post{c.message("Audio permission lost · أُلغي إذن الصوت")}
   }catch(_:Exception){file.delete()}finally{rec?.release()}
 }
 override fun close(){stop=true;thread.join(2500)}
}
