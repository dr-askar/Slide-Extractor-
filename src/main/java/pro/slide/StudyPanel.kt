package pro.slide

import android.graphics.*
import android.text.*
import android.text.style.*
import org.json.JSONArray

// Notes use Android shaping for RTL, plus a separate searchable PDF text layer.
// Continue at the exact line boundary on a new page instead of clipping the tail.
internal class StudyPanel(s:Slide,drafts:Boolean,number:Int,total:Int,cc:Boolean=false) {
    private val info=s.studyNote(drafts)
    private val raw=s.transcript.trim()
    private val fullText=raw.isNotEmpty() && !drafts
    private val heading=when {
        !fullText -> info.title
        cc && info.arabic -> "ترجمة الشاشة المحفوظة · قد تنقص كلمات"
        cc -> "Saved on-screen captions · gaps possible"
        info.arabic -> "التفريغ المحفوظ"
        else -> "Saved transcript"
    }
    private val reviewed=if(fullText)s.approvedNote() else ""
    private var body=listOf(if(fullText)raw else info.body,
        if(reviewed.isBlank() || reviewed==raw)"" else (if(info.arabic)"ملاحظة مراجعة\n" else "Reviewed note\n")+reviewed,s.note).filter{it.isNotBlank()}.joinToString("\n\n")
    private val meta=(if(s.discussion) (if(info.arabic)"نقاش المحاضرة  ·  " else "Discussion  ·  ") else "")+"$number / $total     ·     "+stamp(s.time)
    private var part=0
    val below=body.length<=310 && body.count{it=='\n'}<=4 && info.warning.isEmpty()
    val x=if(below)17f else 532f
    val y=17f
    val width=if(below)808f else 293f
    val height=if(below)148f else 561f
    val zoom=3
    val more get()=body.isNotEmpty()

    fun draw(write:(Bitmap,JSONArray)->Unit){
        part++
        val bmp=Bitmap.createBitmap(width.toInt()*zoom,height.toInt()*zoom,Bitmap.Config.ARGB_8888)
        try{
            val canvas=Canvas(bmp)
            canvas.drawColor(Color.rgb(245,248,249))
            val accent=Color.rgb(12,101,103)
            val amber=Color.rgb(142,67,13)
            val pad=36
            val usable=bmp.width-2*pad
            val boxes=JSONArray()
            val label=if(part==1)meta else "$meta    ·    +$part"
            val header=listOf(label,heading,info.warning).filter{it.isNotEmpty()}.joinToString("\n")
            val full=SpannableString("$header\n$body")
            val begin=header.length+1
            fun style(span:Any,a:Int,b:Int)=full.setSpan(span,a,b,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            style(ForegroundColorSpan(accent),0,header.length)
            style(StyleSpan(Typeface.BOLD),0,header.length)
            style(AbsoluteSizeSpan(28),0,label.length)
            if(info.warning.isNotEmpty()){
                val from=header.length-info.warning.length
                style(ForegroundColorSpan(amber),from,header.length)
                style(AbsoluteSizeSpan(31),from,header.length)
            }
            val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{textSize=39f;color=Color.rgb(24,44,55)}
            val limit=bmp.height-pad*2
            fun layout()=StaticLayout.Builder.obtain(full,0,full.length,paint,usable)
                .setLineSpacing(6f,1f).setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR).build()
            var lines=layout()
            while(lines.height>limit && paint.textSize>30f){paint.textSize-=1f;lines=layout()}
            var bottom=0
            var end=0
            for(j in 0 until lines.lineCount){
                if(lines.getLineBottom(j)>limit)break
                bottom=lines.getLineBottom(j)
                end=lines.getLineEnd(j)
                val value=full.subSequence(lines.getLineStart(j),end).toString().trim()
                if(value.isNotEmpty())boxes.put(JSONArray().put(value).put(pad+lines.getLineLeft(j).toInt())
                    .put(pad+lines.getLineTop(j)).put(pad+lines.getLineRight(j).toInt())
                    .put(pad+lines.getLineBaseline(j)))
            }
            check(body.isEmpty() || end>begin)
            body=body.drop((end-begin).coerceAtLeast(0))
            canvas.drawRect(0f,0f,bmp.width.toFloat(),8f,Paint().apply{color=if(info.warning.isBlank())accent else amber})
            canvas.translate(pad.toFloat(),pad.toFloat())
            canvas.clipRect(0,0,usable,bottom)
            lines.draw(canvas)
            write(bmp,boxes)
        }finally{bmp.recycle()}
    }
}
