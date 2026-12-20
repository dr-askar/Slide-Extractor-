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
 TXT("TXT","txt"),PDF("PDF","pdf"), STUDY("PDF + Notes","pdf"), DRAFTS("PDF + AI drafts","pdf"),FOUR("2 × 2","pdf",2,2),SIX("3 × 2","pdf",3,2),
 INK("Ink saver","pdf"), CLEAN("Whiteboard","pdf"), MD("Markdown","zip"),ANKI("Anki","apkg")
}

fun export(c:Context,p:Project,list:List<Slide>,format:Format,to:Uri,progress:(Int)->Unit){
 require(list.isNotEmpty())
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
           pdf(c,grouped,format,out,{done->progress((done.toLong()*list.size/grouped.size).toInt())},p.captions)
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

private fun pdf(c:Context,list:List<Slide>,f:Format,out:OutputStream,progress:(Int)->Unit,cc:Boolean){
 PDFBoxResourceLoader.init(c.applicationContext)
 PDDocument(MemoryUsageSetting.setupMixed(8L*1024*1024).setTempDir(c.cacheDir)).use{doc->
    val font=c.assets.open("DejaVuSans.ttf").use{PDType0Font.load(doc,it,true)}
    val support=mutableMapOf<Char,Boolean>()
    var index=0
    for(group in list.chunked(f.cols*f.rows)){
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

// Group only neighboring, unedited Zoom captures for the study copy.
// Keep the database, raw text, order and original timestamps intact.
internal fun zoomStudyGroups(items:List<Slide>):List<Slide>{
    val result=ArrayList<Slide>()
    var anchor:IntArray?=null
    var buffer=StringBuilder()
    var first:Slide?=null
    fun finish(){
        first?.let{result+=it.copy(transcript=buffer.toString())}
        buffer=StringBuilder()
        first=null
        anchor=null
    }
    for(s in items){
        if(s.note.isNotBlank() || s.draft.isNotBlank() || s.approved || s.hidden || s.discussion){
            finish();result+=s;continue
        }
        val bitmap=BitmapFactory.decodeFile(s.path,BitmapFactory.Options().apply{inSampleSize=4})
        if(bitmap==null){finish();result+=s;continue}
        val aspect=bitmap.width.toFloat()/bitmap.height
        val a=try{signature(bitmap)}finally{bitmap.recycle()}
        val region=zoomShare(a,aspect)
        if(region==null || !region.zoomTile){finish();result+=s;continue}
        val old=anchor
        if(old!=null){
            val limit=minOf(zoomBand(old),zoomBand(a),ccTop(old),ccTop(a))
            if(compare(old,a,region.copy(bottom=limit)).changed || s.time<first!!.time)finish()
        }
        if(first==null){first=s;anchor=a}
        if(s.transcript.isNotBlank()){
            if(buffer.isNotEmpty())buffer.append("\n\n")
            buffer.append("[").append(stamp(s.time)).append("] ").append(s.transcript)
        }
    }
    finish()
    return result
}
