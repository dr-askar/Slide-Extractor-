package pro.slide

import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

internal const val LIGHT_ZOOM="slideextract:zoom-cc"
internal val Project.lightZoom get()=screen && captions && source==LIGHT_ZOOM && voice=="off"
internal fun Context.ccLog(p:Project)=File(folder(p.id),"zoom-cc.tsv")
internal fun Context.temporaryAudio(p:Project)=File(folder(p.id),"temporary-audio")

internal fun canReleaseAudio(p:Project,temporary:Boolean,slides:List<Slide>)=
    temporary && p.live && p.soundUri.isEmpty() && slides.isNotEmpty() &&
        slides.all{it.spoken} && slides.any{it.transcript.isNotBlank()}

// Find light characters on a dark caption background, not the entire
// bottom of the slide. A featureless dark bar is not a caption.
internal fun ccBand(dark:IntArray,light:IntArray,width:Int):IntRange?{
    if(width<32 || dark.size!=light.size)return null
    val rows=dark.indices.filter{dark[it]>=width/5 && light[it]>=maxOf(3,width/100)}
    if(rows.size<4)return null
    var first=rows.last()
    for(y in rows.asReversed()){
        if(first-y>maxOf(15,width/36))break
        first=y
    }
    if(rows.last()-first<4)return null
    val pad=maxOf(4,width/85)
    return maxOf(first-pad,0)..minOf(rows.last()+pad,dark.lastIndex)
}

internal fun readCcLog(lines:Sequence<String>,duration:Long):List<Caption>{
    val result=mutableListOf<Caption>()
    for(line in lines){
        val at=line.substringBefore('\t').toLongOrNull()?:continue
        val words=line.substringAfter('\t',"").trim()
        if(at !in 0 until duration || words.isBlank() || at<=(result.lastOrNull()?.start?:-1L))continue
        result+=Caption(at,minOf(at+1500,duration),words)
    }
    return result
}

// Bounded memory. Only recognized text and timestamps reach the journal.
internal class LiveCc(private val c:Context,private val p:Project):AutoCloseable {
    private val pending=ArrayBlockingQueue<Pair<Long,Bitmap>>(2)
    @Volatile private var closed=false
    @Volatile private var count=0
    private var next=0L
    private var warned=false
    private val worker=kotlin.concurrent.thread(name="Zoom captions"){
        try{
            Reader(c,p.language).use{reader->
                c.ccLog(p).bufferedWriter().use{out->
                    var previous=""
                    while(!closed || pending.isNotEmpty()){
                        val (time,band)=pending.poll(150,TimeUnit.MILLISECONDS)?:continue
                        try{
                            val w=band.width;val h=band.height
                            val dark=IntArray(h);val light=IntArray(h);val row=IntArray(w)
                            for(y in 0 until h){
                                band.getPixels(row,0,w,0,y,w,1)
                                for(v in row){
                                    val green=Color.green(v)
                                    if(green<100)dark[y]++ else if(green>185)light[y]++
                                }
                            }
                            val panel=zoomWords(dark,light,w)
                            val lines=panel?:ccBand(dark,light,w)?:continue
                            val left=if(panel!=null)w/9 else 0
                            val area=Bitmap.createBitmap(band,left,lines.first,w-left,lines.last-lines.first+1)
                            val text=try{reader.caption(area)}finally{if(area!==band)area.recycle()}
                            if(text.isBlank())continue
                            val added=newCaption(previous,text)
                            previous=text
                            if(added.isBlank())continue
                            out.write("$time\t$added\n");out.flush()
                            count++
                            Processor.captureAudio.value="CC ✓ $count"
                        }finally{band.recycle()}
                    }
                }
            }
        }catch(_:Exception){Processor.captureAudio.value="CC unavailable · تعذّرت القراءة"}
    }
    fun offer(frame:Bitmap,time:Long){
        if(time<next || frame.height<4)return
        next=time+1250
        if(!warned && time>=18000 && count==0){
            warned=true
            Processor.captureAudio.value="CC ?"
            Handler(Looper.getMainLooper()).post{c.message("CC ? · تأكد من ظهور الترجمة أسفل زوم")}
        }
        if(!worker.isAlive || pending.remainingCapacity()==0)return
        val h=frame.height*2/5
        val w=minOf(frame.width,1280)
        val b=Bitmap.createBitmap(w,maxOf(1,h*w/frame.width),Bitmap.Config.ARGB_8888)
        Canvas(b).drawBitmap(frame,Rect(0,frame.height-h,frame.width,frame.height),Rect(0,0,w,b.height),Paint(Paint.FILTER_BITMAP_FLAG))
        if(!pending.offer(time to b))b.recycle()
    }
    override fun close(){
        closed=true
        worker.join()
        while(true)(pending.poll()?:break).second.recycle()
    }
}
internal fun finishCc(c:Context,p:Project,db:Store){
    val file=c.ccLog(p)
    val items=db.timeline(p.id)
    if(items.isEmpty() || items.any{it.spoken})return
    val cues=if(file.exists())file.useLines{readCcLog(it,p.duration)} else emptyList()
    if(cues.isEmpty()){
        db.save(p.copy(state="Slides only · لم تظهر ترجمة مقروءة"))
        return
    }
    db.replaceCaptions(p.id,alignCaptions(items,p.duration,cues,db.buildTimes(p.id)))
    db.save(p.copy(state="Zoom · CC · "+cues.size+" · "+if(p.language.startsWith("ara"))"قد توجد فجوات" else "Gaps possible"))
    file.delete()
}

// On wide Zoom screens a dark translucent caption panel starts below
// the slide. Avoid OCR of the left toolbar, speaker label and task bar.
// Fall back to the generic reader if the expected geometry is missing.
internal fun zoomWords(dark:IntArray,light:IntArray,w:Int):IntRange? {
    val h=dark.size
    if(h<72 || h!=light.size || w.toFloat()/h !in 4.9f..6.1f)return null
    val start=(h/6..h*2/5).firstOrNull{y->
        dark[y]>w*.88 && dark[y+1]>w*.88 && dark[y-h/16]<w*.73 &&
            (y..y+h/4).count{dark[it]>w*.74}>h/5
    }?:return null
    val ink=(start..h*3/4).filter{light[it]>=maxOf(3,w/220)}
    if(ink.size<5 || ink.first()<start+h/17 || ink.last()-ink.first()<h/28)return null
    return maxOf(start,ink.first()-h/40)..minOf(h-1,ink.last()+h/40)
}
