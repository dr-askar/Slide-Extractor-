package pro.slide

import android.content.Context
import android.graphics.*
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import org.json.JSONArray
import java.io.*
import java.util.zip.*
import kotlin.math.*

enum class Format(val label:String,val ext:String,val cols:Int=1,val rows:Int=1){
 HTML("HTML","html"),TXT("TXT","txt"),PDF("PDF","pdf"), STUDY("PDF + Notes","pdf"), DRAFTS("PDF + AI drafts","pdf"),FOUR("2 × 2","pdf",2,2),SIX("3 × 2","pdf",3,2),
 INK("Ink saver","pdf"), CLEAN("Whiteboard","pdf"), MD("Markdown","zip"),ANKI("Anki","apkg")
}

fun export(c:Context,p:Project,list:List<Slide>,format:Format,to:Uri,arabic:Boolean=false,progress:(Int)->Unit){
 require(list.isNotEmpty())
 if(format==Format.HTML){
    val prefs=c.getSharedPreferences("lectureOutput",Context.MODE_PRIVATE)
    val job=android.content.Intent().putExtra("fromVideo",true)
        .putExtra("lang",prefs.getString("lang_"+p.id,if(arabic)"ar" else "en"))
        .putExtra("model",prefs.getString("model_"+p.id,"")).putExtra("cap",0)
    var page=0
    c.lectureBook(p,list,job,to){progress((++page).coerceAtMost(list.size))}
    return
 }
 val tmp=File.createTempFile("slides-",".export",c.cacheDir)
 try {
   tmp.outputStream().buffered().use{out->
     when(format){
        Format.TXT -> {
           val text=out.bufferedWriter()
           text.appendLine(p.title)
           list.forEachIndexed{i,s->
              if(s.transcript.isNotBlank()){
                 text.appendLine().appendLine("["+stamp(s.time)+"]").appendLine(s.transcript)
              }
              progress(i+1)
           }
           text.flush()
        }
        Format.MD -> ZipOutputStream(out).use{zip->
          val md=StringBuilder("# "+p.title+"\n\n")
          list.forEachIndexed{i,s->
             val name="slides/${i+1}.jpg"
             zip.image(name,s)
             val yt=youtubeLink(p.source)
             val at=if(yt==null)"["+stamp(s.time)+"]" else "["+stamp(s.time)+"]("+yt.url(s.time+if(p.live)0 else yt.start)+")"
             md.append("## ${i+1} · $at\n\n![Slide ${i+1}]($name)\n\n")
               .append(s.text.replace("&","&amp;").replace("<","&lt;")).append("\n\n")
               .append(s.note.replace("<","&lt;")).append("\n\n")
             val note=s.approvedNote()
             if(note.isNotBlank())md.append("### Reviewed study note\n\n")
                .append(note.replace("&","&amp;").replace("<","&lt;")).append("\n\n")
             if(s.transcript.isNotBlank())md.append("### Key sentences\n\n")
                .append(s.summary.replace("<","&lt;")).append("\n\n### Transcript\n\n")
                .append(s.transcript.replace("<","&lt;")).append("\n\n")
             progress(i+1)
          }
          zip.entry("Lecture.md",md.toString())
        }
        Format.ANKI -> deck(c,p,list,out,progress)
        else -> {
           val grouped=if(p.lightZoom && format==Format.STUDY)zoomStudyGroups(list) else list
           pdf(c,grouped,format,out,{done->progress((done.toLong()*list.size/grouped.size).toInt())},p.captions,p.title,arabic)
        }
     }
   }
   requireNotNull(c.contentResolver.openOutputStream(to,"wt")).use{dest->tmp.inputStream().use{it.copyTo(dest)}}
 } finally {tmp.delete()}
}

fun ZipOutputStream.entry(name:String,value:String){
 putNextEntry(ZipEntry(name)); write(value.toByteArray()); closeEntry()
}
fun ZipOutputStream.image(name:String,s:Slide){
 putNextEntry(ZipEntry(name))
 val b=rendered(s)
 try{check(b.compress(Bitmap.CompressFormat.JPEG,96,this))}finally{b.recycle()}
 closeEntry()
}

private fun pdf(c:Context,list:List<Slide>,f:Format,out:OutputStream,progress:(Int)->Unit,cc:Boolean,title:String,ar:Boolean){
 PDFBoxResourceLoader.init(c.applicationContext)
 PDDocument(MemoryUsageSetting.setupMixed(8L*1024*1024).setTempDir(c.cacheDir)).use{doc->
    val font=c.assets.open("DejaVuSans.ttf").use{PDType0Font.load(doc,it,true)}
    val support=mutableMapOf<Char,Boolean>()
    val indexPages=List((list.size+21)/22){PDPage(PDRectangle.A4).also{doc.addPage(it)}}
    val starts=mutableListOf<Int>()
    var index=0
    for(group in list.chunked(f.cols*f.rows)){
       repeat(group.size){starts.add(doc.numberOfPages)}
       val single=f.cols==1
       val size=if(single || f.cols==3)PDRectangle(842f,595f) else PDRectangle.A4
       val panel=if(f==Format.STUDY || f==Format.DRAFTS)
           StudyPanel(group.first(),f==Format.DRAFTS,index+1,list.size,cc) else null
       var saved:com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject?=null
       do {
       val page=PDPage(size); doc.addPage(page)
       PDPageContentStream(doc,page).use{stream->
             fun searchable(lines:JSONArray,x:Float,y:Float,h:Float,ratio:Float){
             for(k in 0 until lines.length()){
               val line=lines.getJSONArray(k)
               val logical=line.getString(0).replace(Regex("[\\p{Cc}\\p{Cf}]")," ").trim()
               if(logical.isEmpty()) continue
               val text=pdfGlyphs(logical).map{ch->if(support.getOrPut(ch){
                   runCatching{font.getStringWidth(ch.toString())}.isSuccess
               })ch else ' '}.joinToString("").ifBlank{"?"}
               val fs=max(1f,(line.getInt(4)-line.getInt(2))*ratio*.85f)
               val target=(line.getInt(3)-line.getInt(1))*ratio
               val scale=100000f*target/max(1f,font.getStringWidth(text)*fs)
               val actual=needsActualText(logical,text)
               if(actual){
               val hex=logical.toByteArray(Charsets.UTF_16BE).joinToString(""){it.toUByte().toString(16).padStart(2,'0')}
               stream.appendRawCommands("/Span << /ActualText <FEFF$hex> >> BDC\n")
               }
               stream.beginText()
               stream.setRenderingMode(RenderingMode.NEITHER)
               stream.setFont(font,fs);stream.setHorizontalScaling(scale.coerceIn(5f,800f))
               stream.newLineAtOffset(x+line.getInt(1)*ratio,y+h-line.getInt(4)*ratio+fs*.12f)
               stream.showText(text);stream.endText();if(actual)stream.endMarkedContent()
             }
             }
         val below=panel?.below==true
         val cw=if(panel!=null && !below)515f else (size.width-24)/f.cols
         val ch=if(below)414f else (size.height-24)/f.rows
         group.forEachIndexed{i,s->
           val image=saved?:run {
              val b=printCopy(rendered(s),f)
              try{JPEGFactory.createFromImage(doc,b,.95f)}finally{b.recycle()}
           }
           if(panel!=null)saved=image
           run{
             val left=12+cw*(i%f.cols); val bottom=size.height-12-ch*(i/f.cols+1)
             val notes=if(single)0f else 42f
             val ratio=min((cw-10)/image.width,(ch-10-notes)/image.height)
             val w=image.width*ratio; val h=image.height*ratio
             val x=left+(cw-w)/2; val y=bottom+notes+(ch-notes-h)/2
             stream.drawImage(image,x,y,w,h)
             if(panel!=null)panel.draw{bitmap,boxes->
                stream.drawImage(JPEGFactory.createFromImage(doc,bitmap,.96f),panel.x,panel.y,panel.width,panel.height)
                searchable(boxes,panel.x,panel.y,panel.height,1f/panel.zoom)
             }
             if(!single){
                stream.setLineWidth(.3f)
                for(j in 1..3){
                   stream.moveTo(left+6,bottom+12*j)
                   stream.lineTo(left+cw-6,bottom+12*j);stream.stroke()
                }
             }
             searchable(JSONArray(s.boxes),x,y,h,ratio)
           }
           if(panel?.more!=true)progress(++index)
         }
       }
       } while(panel?.more==true)
    }
    drawContents(doc,indexPages,list,starts,title,ar,f)
    doc.save(out)
 }
}

// Explicit export copies only. Never change stored frames or OCR input.
private fun printCopy(src:Bitmap,f:Format):Bitmap {
 if(f!=Format.INK && f!=Format.CLEAN)return src
 val w=src.width;val h=src.height
 val row=IntArray(w)
 var dark=0;var total=0
 for(y in 0 until h step 12){
    src.getPixels(row,0,w,0,y,w,1)
    for(x in 0 until w step 12){
      total++
      if(Color.red(row[x])+Color.green(row[x])+Color.blue(row[x])<300)dark++
    }
 }
 if(f==Format.INK && dark<total*.55)return src
 val dest=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
 for(y in 0 until h){
   src.getPixels(row,0,w,0,y,w,1)
   for(i in row.indices){
     val px=row[i];val r=Color.red(px);val g=Color.green(px);val b=Color.blue(px)
     if(maxOf(r,g,b)-minOf(r,g,b)>36)continue
     val gray=(r+g+b)/3
     val v=if(f==Format.INK)255-gray else ((gray-50)*255/158).coerceIn(0,255)
     row[i]=Color.rgb(v,v,v)
   }
   dest.setPixels(row,0,w,0,y,w,1)
 }
 src.recycle()
 return dest
}

internal fun zoomStudyGroups(items:List<Slide>)=reviewCards(reviewRows(items,true))


internal fun contentsTitle(s:Slide,note:String,ar:Boolean,index:Int):String{
    val title=sequenceOf(note,s.readableText(),s.transcript).flatMap{it.lineSequence()}
        .map{it.replace(Regex("""[\p{Cc}\p{Cf}\s]+""")," ").trim().trimStart('#','*',' ','-')}
        .firstOrNull{line->line.count{it.isLetter()}>=3 && !line.contains("://") && !line.contains("zoom.us",true)}
        ?:return if(ar)"الشريحة $index" else "Slide $index"
    return if(title.length<=78)title else title.take(75).trimEnd().trimEnd{it.isHighSurrogate()}+"…"
}

private fun drawContents(doc:PDDocument,pages:List<PDPage>,slides:List<Slide>,starts:List<Int>,title:String,ar:Boolean,f:Format){
    val w=PDRectangle.A4.width
    val h=PDRectangle.A4.height
    val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    val ink=Color.rgb(21,51,65)
    val green=Color.rgb(0,104,91)
    for((n,page) in pages.withIndex()){
        val bitmap=Bitmap.createBitmap((w*2).toInt(),(h*2).toInt(),Bitmap.Config.ARGB_8888)
        try{
            val canvas=Canvas(bitmap)
            canvas.scale(2f,2f)
            canvas.drawColor(Color.WHITE)
            fun label(s:String,x:Float,y:Float,sz:Float,width:Float,right:Boolean=false,bold:Boolean=false,color:Int=ink){
                paint.color=color;paint.textSize=sz;paint.isFakeBoldText=bold
                paint.textAlign=if(right)Paint.Align.RIGHT else Paint.Align.LEFT
                var text=s.replace('\n',' ').take(180)
                if(paint.measureText(text)>width){
                    val k=paint.breakText(text,true,width-paint.measureText("…"),null)
                    text=text.take(k).trimEnd{it.isHighSurrogate()}+"…"
                }
                canvas.drawText(text,x,y,paint)
            }
            val edge=if(ar)w-32 else 32f
            label(if(ar)"فهرس المحاضرة" else "Lecture contents",edge,49f,21f,w-150,ar,true,green)
            label("${n+1} / ${pages.size}",if(ar)32f else w-32,49f,11f,85f,!ar)
            label(title,edge,75f,12f,w-64,ar)
            label(if(ar)"الصفحة" else "Page",w-32,102f,10f,55f,true,true,green)
            label(if(ar)"الشريحة  ·  الوقت" else "Slide  ·  Time",32f,102f,10f,106f,false,true,green)
            for(i in n*22 until min(slides.size,(n+1)*22)){
                val y=111f+31f*(i%22)
                val s=slides[i]
                if(i%2==0){
                    paint.color=Color.rgb(239,247,246)
                    canvas.drawRect(25f,y,w-25f,y+31f,paint)
                }
                val note=if(f==Format.DRAFTS)s.currentDraft() else if(f==Format.STUDY)s.approvedNote() else ""
                val line=contentsTitle(s,note,ar,i+1)
                val rtl=android.text.TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(line,0,line.length)
                label((i+1).toString(),32f,y+20f,10f,26f,false,true,green)
                label(stamp(s.time),62f,y+20f,10f,67f)
                label(line,if(rtl)w-85 else 133f,y+20f,11f,w-218,rtl)
                label((starts[i]+1).toString(),w-32,y+20f,11f,40f,true,true,green)
                val target=com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination()
                target.setPage(doc.getPage(starts[i]))
                val link=com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink()
                link.setRectangle(PDRectangle(25f,h-y-31f,w-50f,31f))
                link.setDestination(target)
                val border=com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary()
                border.setWidth(0f);link.setBorderStyle(border)
                page.annotations.add(link)
            }
            PDPageContentStream(doc,page).use{it.drawImage(JPEGFactory.createFromImage(doc,bitmap,.93f),0f,0f,w,h)}
        }finally{bitmap.recycle()}
    }
}
