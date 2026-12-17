package pro.slide

import android.content.Context
import android.graphics.*
import android.net.Uri
import java.io.File

// Audio-only Zoom recordings use one searchable chapter per 90 seconds.
// Bounds are shared by speech, captions, the audio player and text export.
fun audioSections(c:Context,p:Project,db:Store){
 val dir=c.folder(p.id)
 require(p.duration in 1..86_400_000){"Audio duration outside 1 ms – 24 h"}
 val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply{typeface=Typeface.MONOSPACE}
 val image=Bitmap.createBitmap(640,240,Bitmap.Config.ARGB_8888)
 try{
   val canvas=Canvas(image)
   for(time in 0L until p.duration step 90_000L){
      val file=File(dir,"audio-$time.jpg")
      canvas.drawColor(Color.rgb(16,47,62))
      pen.color=Color.rgb(139,242,207);pen.textSize=30f
      canvas.drawText("AUDIO   /   "+((time/90000)+1),36f,72f,pen)
      pen.textSize=65f;pen.color=Color.WHITE
      canvas.drawText(stamp(time),34f,169f,pen)
      storeImage(image,file)
      db.write(Slide(project=p.id,time=time,path=file.path,text=stamp(time)))
   }
 }finally{image.recycle()}
 db.save(p.copy(state="Complete",pos=p.duration))
}

data class Caption(val start:Long,val end:Long,val text:String)
private val timing=Regex("""(?:(\d{1,3}):)?(\d{2}):(\d{2})[.,](\d{3})""")
private fun millis(m:MatchResult):Long{
 val g=m.groupValues
 val min=g[2].toLong();val sec=g[3].toLong()
 require(min<60 && sec<60){"Invalid caption time"}
 return (g[1].toLongOrNull()?:0)*3600000+min*60000+sec*1000+g[4].toLong()
}
fun captions(raw:String):List<Caption>{
 val cues=ArrayList<Caption>()
 val markup=Regex("<[^>]{1,250}>")
 val blocks=raw.removePrefix("\uFEFF").replace("\r\n","\n").replace('\r','\n')
    .splitToSequence(Regex("""\n[ \t]*\n+"""))
 for(block in blocks){
    val lines=block.trim().lines()
    if(lines.first().startsWith("NOTE"))continue
    val i=lines.indexOfFirst{"-->" in it}
    if(i<0)continue
    val parts=lines[i].split("-->",limit=2)
    val a=timing.find(parts[0])?:continue
    val b=timing.find(parts[1])?:continue
    val start=millis(a);val end=millis(b)
    val body=lines.drop(i+1).joinToString(" ").replace(markup,"")
       .replace("&gt;",">").replace("&lt;","<").replace("&amp;","&").replace("&nbsp;"," ").trim()
    if(end<=start || body.isEmpty())continue
    require(body.length<=8192 && cues.size<50000){"Caption file too large"}
    val cue=Caption(start,end,body)
    if(cues.lastOrNull()!=cue)cues+=cue
 }
 require(cues.isNotEmpty()){"No VTT / SRT timestamps found"}
 return cues.sortedBy{it.start}
}

fun alignCaptions(items:List<Slide>,duration:Long,cues:List<Caption>,builds:List<Long> = emptyList()):List<Slide>{
 require(items.isNotEmpty() && duration>0)
 require(cues.first().start<duration && cues.last().end<=duration+10_000){"Check captions and recording duration"}
 val starts=chapterStarts(items,builds)
 val assigned=List(items.size){StringBuilder()}
 var i=0
 for(cue in cues){
    if(cue.start>=duration)continue
    while(i<items.lastIndex && starts[i+1]<=cue.start)i++
    val target=assigned[i]
    if(target.isNotEmpty())target.append('\n')
    target.append(cue.text)
    require(target.length<=200000){"Too much text for a single slide"}
 }
 return items.mapIndexed{j,s->
    val transcript=assigned[j].toString()
    s.copy(transcript=transcript,summary=highlights(transcript,s.text),spoken=true)
 }
}
// Position of the first shared frame on the external recording's clock.
fun parseOffset(input:String):Long?{
 val raw=input.trim()
 if(raw.isEmpty())return 0L
 val parts=raw.split(':')
 if(parts.size !in 2..3 || parts.any{it.length !in 1..3 || !it.all(Char::isDigit)})return null
 val values=parts.map{it.toLongOrNull()?:return null}
 if(values.last()>=60 || values.size==3 && values[1]>=60)return null
 return values.fold(0L){total,v->total*60+v}.times(1000L).takeIf{it<86400000L}
}

fun timedExcerpt(cues:List<Caption>,offset:Long,duration:Long):List<Caption>{
 val end=offset+duration
 return cues.filter{it.end>offset && it.start<end}.map{
    it.copy(start=maxOf(0L,it.start-offset),end=minOf(duration,it.end-offset))
 }.also{require(it.isNotEmpty()){"No captions in the selected time range"}}
}
fun attachCaptions(c:Context,p:Project,db:Store,uri:Uri,offset:Long=0):Int{
 val raw=checkNotNull(c.contentResolver.openInputStream(uri)).bufferedReader().use{reader->
   val buf=CharArray(8192)
   val out=StringBuilder()
   while(true){
     val n=reader.read(buf)
     if(n<0)break
     require(n+out.length<=2_000_000){"VTT / SRT too large"}
     out.append(buf,0,n)
   }
   out.toString()
 }
 val cues=captions(raw)
 val items=alignCaptions(db.timeline(p.id),p.duration,
     if(p.screen)timedExcerpt(cues,offset,p.duration)else cues,db.buildTimes(p.id))
 db.replaceCaptions(p.id,items)
 db.save(p.copy(state="Complete"))
 if(p.screen)c.recording(p).delete()
 return items.count{it.transcript.isNotEmpty()}
}
