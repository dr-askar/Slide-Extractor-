package pro.slide

import android.content.Context
import android.graphics.*
import java.io.File

fun Context.stripDir(p:Project)=File(folder(p.id),"strips")
fun Context.stripFiles(p:Project)=stripDir(p).listFiles().orEmpty().filter{
  it.extension=="jpg" && it.nameWithoutExtension.toLongOrNull()!=null
}.sortedBy{it.nameWithoutExtension.toLong()}

fun captionRegion(r:Region):Region{
 val end=3*H/4
 return if(r.top<end-4)r.copy(bottom=minOf(r.bottom,end)) else Region(bottom=end)
}

// Opt-in OCR of visible captions. Keep only the bottom quarter, at most
// one changed strip per 1.5 s. A storage cap leaves room for slide images.
class CaptionStrips(c:Context,p:Project){
 private val dir=c.stripDir(p).apply{mkdirs()}
 private var next=0L
 private var last:IntArray?=null
 private var used=0L
 private var stopped=false
 fun offer(frame:Bitmap,ms:Long){
   if(stopped || ms<next || frame.height<4)return
   next=ms+1500
   if(used>=300_000_000L || dir.usableSpace<150_000_000L){
      stopped=true;File(dir,"limited").createNewFile();return
   }
   val height=frame.height/4
   val src=Rect(0,frame.height-height,frame.width,frame.height)
   val w=minOf(frame.width,1280)
   val h=maxOf(1,height*w/frame.width)
   val band=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
   try{
      Canvas(band).drawBitmap(frame,src,Rect(0,0,w,h),Paint(Paint.FILTER_BITMAP_FLAG))
      val small=Bitmap.createScaledBitmap(band,256,48,true)
      val current=IntArray(256*48)
      small.getPixels(current,0,256,0,0,256,48)
      if(small!==band)small.recycle()
      val old=last
      var bright=0;var dark=0;var changes=0
      for(i in current.indices){
         val v=Color.green(current[i])
         current[i]=v
         if(v>160)bright++ else if(v<110)dark++
         if(old!=null && kotlin.math.abs(old[i]-v)>45)changes++
      }
      if(bright<15 || dark<15 || old!=null && changes<24)return
      val target=File(dir,"$ms.jpg")
      target.outputStream().buffered().use{check(band.compress(Bitmap.CompressFormat.JPEG,89,it))}
      last=current;used+=target.length()
   }finally{band.recycle()}
 }
}

// Trim repeated text as captions roll through the same two lines.
fun newCaption(before:String,raw:String):String{
 val first=tokens(normalize(before))
 val next=raw.trim().replace(Regex("""\s+""")," ")
 val spans=Regex("""[\p{L}\p{N}][\p{L}\p{M}\p{N}]*(?:[.,]\d+)?""").findAll(next).toList()
 val words=spans.map{normalize(it.value)}
 if(words.isEmpty())return ""
 for(n in minOf(words.size,first.size) downTo 1){
    if(first.takeLast(n)==words.take(n)){
       if(n==words.size)return ""
       if(n==1 && words[0].length<=2)break
       return next.substring(spans[n].range.first)
    }
 }
 return next
}

fun readStrips(c:Context,p:Project,db:Store,crop:String,language:String,keep:()->Boolean,progress:(String)->Unit){
 val items=c.stripFiles(p)
 require(items.isNotEmpty()){"No visible caption strips"}
 val cues=ArrayList<Caption>()
 val dir=c.stripDir(p)
 val selection=File(dir,"selection")
 val marker=language+"\n"+crop
 val reuse=selection.exists() && selection.readText()==marker
 if(!reuse){
    dir.listFiles()?.filter{it.extension=="txt"}?.forEach{it.delete()}
    selection.writeText(marker)
 }
 var previous=""
 Reader(c,language).use{reader->
   for((i,image) in items.withIndex()){
      if(!keep()){db.save(p.copy(state="Captions paused"));return}
      if(i%8==0){
         val label="CC · "+(i+1)+" / "+items.size
         db.save(p.copy(state=label));progress(label)
      }
      val at=image.nameWithoutExtension.toLong()
      val cache=File(dir,"$at.txt")
      val raw=if(cache.exists())cache.readText()else{
         val b=warp(BitmapFactory.decodeFile(image.path)?:continue,crop.quad())
         try{reader.caption(b).also{cache.writeText(it)}}finally{b.recycle()}
      }
      if(raw.isBlank())continue
      val extra=newCaption(previous,raw)
      previous=raw
      if(extra.isNotBlank() && at<p.duration)cues+=Caption(at,minOf(p.duration,at+1500),extra)
   }
 }
 require(cues.isNotEmpty()){"No readable captions. Check crop and language"}
 db.replaceCaptions(p.id,alignCaptions(db.timeline(p.id),p.duration,cues,db.buildTimes(p.id)))
 val limited=File(dir,"limited").exists()
 db.save(p.copy(state=if(limited)"Partial captions · storage limit" else "Complete"))
 dir.deleteRecursively()
}
