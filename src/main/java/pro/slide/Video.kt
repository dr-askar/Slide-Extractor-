package pro.slide

import android.content.Context
import android.graphics.*
import android.media.*
import android.net.Uri
import kotlin.math.*

val full=listOf(0f,0f,1f,0f,1f,1f,0f,1f)
fun String.quad()=split(",").mapNotNull{it.toFloatOrNull()}.takeIf{it.size==8}?:full

fun warp(b:Bitmap,points:List<Float>):Bitmap {
 if(points==full) return b
 val src=FloatArray(8){points[it]*(if(it%2==0)b.width else b.height)}
 fun dist(i:Int,j:Int)=hypot(src[i]-src[j],src[i+1]-src[j+1])
 val w=max(dist(0,2),dist(4,6)).roundToInt().coerceIn(2,b.width)
 val h=max(dist(2,4),dist(6,0)).roundToInt().coerceIn(2,b.height)
 val dst=floatArrayOf(0f,0f,w.toFloat(),0f,w.toFloat(),h.toFloat(),0f,h.toFloat())
 val m=Matrix()
 if(!m.setPolyToPoly(src,0,dst,0,4)) return b
 val out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
 Canvas(out).drawBitmap(b,m,Paint(Paint.FILTER_BITMAP_FLAG))
 b.recycle()
 return out
}

fun preview(c:Context,p:Project,ms:Long,size:Int=1280):Bitmap {
 val retriever=MediaMetadataRetriever()
 try{
   retriever.setDataSource(c,Uri.parse(p.uri))
   return requireNotNull(retriever.getScaledFrameAtTime(ms*1000,
      MediaMetadataRetriever.OPTION_CLOSEST,size,size)){"Cannot read frame"}
 } finally {retriever.release()}
}

fun signature(b:Bitmap):IntArray {
 // Low-pass before the final reduction so fine text does not alias into
 // isolated high-contrast pixels when the camera moves slightly.
 val half=if(b.width>=W*3 && b.height>=H*3)Bitmap.createScaledBitmap(b,W*2,H*2,true) else b
 val tmp=Bitmap.createScaledBitmap(half,W,H,true)
 if(half!==b && half!==tmp)half.recycle()
 val a=IntArray(N)
 tmp.getPixels(a,0,W,0,0,W,H)
 if(tmp!==b) tmp.recycle()
 for(i in a.indices){
   val v=a[i]
   a[i]=((v shr 16 and 255)*77+(v shr 8 and 255)*150+(v and 255)*29) shr 8
 }
 return a
}

private fun Image.rgb(limit:Int,rotation:Int):Bitmap{
 val rect=cropRect
 val scale=min(1.0,limit.toDouble()/max(rect.width(),rect.height()))
 val w=max(2,(rect.width()*scale).toInt()); val h=max(2,(rect.height()*scale).toInt())
 val dst=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
 val row=IntArray(w)
 val buffers=planes.map{it.buffer}
 val strides=planes.map{it.rowStride}
 val steps=planes.map{it.pixelStride}
 fun read(k:Int,x:Int,y:Int):Int{
   val buf=buffers[k]
   return buf.get(buf.position()+strides[k]*y+steps[k]*x).toInt() and 255
 }
 for(y in 0 until h){
   val j=rect.top+y*rect.height()/h
   if(limit==400){
      // The gate consumes luma only. Avoid UV plane reads and RGB
      // reconstruction for all analysis thumbnails. Stored slides stay RGB.
      for(x in 0 until w){
         val i=rect.left+x*rect.width()/w
         val gray=((298*(read(0,i,j)-16)+128) shr 8).coerceIn(0,255)
         row[x]=Color.rgb(gray,gray,gray)
      }
      dst.setPixels(row,0,w,0,y,w,1)
      continue
   }
   for(x in 0 until w){
      val i=rect.left+x*rect.width()/w
      val l=298*(read(0,i,j)-16)
      val u=read(1,i/2,j/2)-128; val v=read(2,i/2,j/2)-128
      row[x]=Color.rgb(((l+409*v+128) shr 8).coerceIn(0,255),
         ((l-100*u-208*v+128) shr 8).coerceIn(0,255),
         ((l+516*u+128) shr 8).coerceIn(0,255))
   }
   dst.setPixels(row,0,w,0,y,w,1)
 }
 if(rotation==0) return dst
 return Bitmap.createBitmap(dst,0,0,w,h,Matrix().apply{postRotate(rotation.toFloat())},true)
   .also{if(it!==dst)dst.recycle()}
}

typealias Consumer=(Long,(Int)->Bitmap)->Long

// The frame supplier is valid only inside consume. No codec-owned buffers escape.
fun decode(c:Context,p:Project,keep:()->Boolean,consume:Consumer){
 val e=MediaExtractor()
 var codec:MediaCodec?=null
 var next=p.pos
 var insideConsumer=false
 try{
   e.setDataSource(c,Uri.parse(p.uri),null)
   val track=(0 until e.trackCount).first{
      e.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/")==true
   }
   e.selectTrack(track)
   val fmt=e.getTrackFormat(track)
   val rot=fmt.getInteger(MediaFormat.KEY_ROTATION,0)
   fmt.setInteger(MediaFormat.KEY_ROTATION,0)
   fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
   val d=MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
   codec=d; d.configure(fmt,null,null,0); d.start()
   e.seekTo(next*1000,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
   var end=false; val info=MediaCodec.BufferInfo()
   var idle=0
   while(keep()){
      var queued=0
      while(!end && queued<6){
        val i=d.dequeueInputBuffer(0)
        if(i<0)break
        queued++
        run{
          val size=e.readSampleData(d.getInputBuffer(i)!!.apply{clear()},0)
          if(size<0){d.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);end=true}
          else {d.queueInputBuffer(i,0,size,e.sampleTime,0);e.advance()}
        }
      }
      val i=d.dequeueOutputBuffer(info,decodeWaitUs(queued))
      if(i<0){if(queued==0)check(++idle<2000) else idle=0;continue}
      idle=0
      try{
        val ms=info.presentationTimeUs/1000
        if(ms>=next && info.size>0){
           val img=checkNotNull(d.getOutputImage(i))
           img.use{
              check(img.format==ImageFormat.YUV_420_888)
              insideConsumer=true
              next=ms+consume(ms){size->img.rgb(size,rot)}
              insideConsumer=false
           }
        }
        if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0) break
      } finally {d.releaseOutputBuffer(i,false)}
   }
   if(next==p.pos && p.duration-next>1000) error("No decoded images")
   return
 } catch(ex:Exception){
   if(insideConsumer)throw ex
   if(ex !is MediaCodec.CodecException && ex !is IllegalStateException &&
       ex !is IllegalArgumentException && ex !is java.io.IOException &&
       ex !is NoSuchElementException && ex !is IndexOutOfBoundsException) throw ex
 } finally { runCatching{codec?.release()};e.release() }
 // Vendor codec or container did not provide accessible YUV buffers.
 val fallback=MediaMetadataRetriever()
 try{
   fallback.setDataSource(c,Uri.parse(p.uri))
   while(next<p.duration && keep()){
     val t=next
     next+=consume(t){size->requireNotNull(fallback.getScaledFrameAtTime(
       t*1000,MediaMetadataRetriever.OPTION_CLOSEST,size,size))}
   }
 } finally {fallback.release()}
}
