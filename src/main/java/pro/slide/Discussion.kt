package pro.slide

import android.content.Context
import android.graphics.*
import java.io.File

private const val DISCUSSION="Discussion"
internal val Slide.discussion get()=flag==DISCUSSION
private val endHeading=Regex("""(?i)^(thank\s*you(?:\s+for\s+(?:your\s+)?(?:attention|listening))?|questions\s*(?:&|and)\s*answers|q\s*&\s*a|شكرا(?: لكم| لحسن الاستماع)?|أسئلة وأجوبة|vielen dank(?: für ihre aufmerksamkeit)?)[!?.؟…\s]*$""")

// Never infer a discussion from duration or a still photograph alone.
internal fun discussionStart(slides:List<Slide>,duration:Long):Long?{
    if(duration<300_000 || slides.any{it.discussion || it.spoken || it.draft.isNotBlank()})return null
    return slides.firstOrNull{s->
        !s.hidden && s.time in duration*2/3..duration-60_000 &&
        s.text.lineSequence().take(4).any{line->
            endHeading.matches(line.replace(Regex("\\p{M}"),"").trim())
        }
    }?.time
}

// Leave at least 45 seconds for the final part. Avoid every existing
// timestamp, including hidden builds targeted by the unique Room index.
internal fun discussionCuts(start:Long,end:Long,occupied:Set<Long>):List<Long>{
    val cuts=mutableListOf<Long>()
    var at=start+120_000L
    while(at<=end-45_000L){
        if(at !in occupied)cuts.add(at)
        at+=120_000L
    }
    return cuts
}

internal fun discussionSections(c:Context,p:Project,db:Store,start:Long){
    val all=db.forExport(p.id).sortedBy{it.time}
    val visible=all.filter{!it.hidden && it.time>=start}
    if(visible.isEmpty() || visible.any{it.spoken || it.draft.isNotBlank()})return
    val times=all.map{it.time}.toHashSet()
    val cards=mutableListOf<Slide>()
    val dir=c.folder(p.id)
    for((i,slide) in visible.withIndex()){
        cards+=slide.copy(flag=DISCUSSION)
        val end=visible.getOrNull(i+1)?.time?:p.duration
        for(at in discussionCuts(slide.time,end,times)){
            val file=File(dir,"discussion-$at.jpg")
            val b=Bitmap.createBitmap(800,360,Bitmap.Config.ARGB_8888)
            try{
                val canvas=Canvas(b)
                canvas.drawColor(Color.rgb(16,47,62))
                val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply{
                    color=Color.rgb(139,242,207);textSize=42f;textAlign=Paint.Align.CENTER
                }
                canvas.drawText("Discussion   /   نقاش المحاضرة",400f,142f,pen)
                pen.color=Color.WHITE;pen.textSize=62f
                canvas.drawText(stamp(at),400f,244f,pen)
                storeImage(b,file)
            }finally{b.recycle()}
            cards+=Slide(project=p.id,time=at,path=file.path,flag=DISCUSSION)
        }
    }
    db.saveDiscussion(cards,all.filter{it.hidden && it.repeatOf>0 && it.time>=start})
}
