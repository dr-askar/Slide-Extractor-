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
 PDF("PDF","pdf"),FOUR("2 × 2","pdf",2,2),SIX("3 × 2","pdf",3,2),
 MD("Markdown","zip"),ANKI("Anki","apkg")
}

fun export(c:Context,p:Project,list:List<Slide>,format:Format,to:Uri,progress:(Int)->Unit){
 require(list.isNotEmpty())
 val tmp=File.createTempFile("slides-",".export",c.cacheDir)
 try {
   tmp.outputStream().buffered().use{out->
     when(format){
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
             progress(i+1)
          }
          zip.entry("Lecture.md",md.toString())
        }
        Format.ANKI -> deck(c,p,list,out,progress)
        else -> pdf(c,list,format,out,progress)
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

private fun pdf(c:Context,list:List<Slide>,f:Format,out:OutputStream,progress:(Int)->Unit){
 PDFBoxResourceLoader.init(c.applicationContext)
 PDDocument(MemoryUsageSetting.setupMixed(8L*1024*1024).setTempDir(c.cacheDir)).use{doc->
    val font=c.assets.open("DejaVuSans.ttf").use{PDType0Font.load(doc,it,true)}
    val support=mutableMapOf<Char,Boolean>()
    var index=0
    for(group in list.chunked(f.cols*f.rows)){
       val single=f==Format.PDF
       val size=if(single || f.cols==3)PDRectangle(842f,595f) else PDRectangle.A4
       val page=PDPage(size); doc.addPage(page)
       PDPageContentStream(doc,page).use{stream->
         val cw=(size.width-24)/f.cols; val ch=(size.height-24)/f.rows
         group.forEachIndexed{i,s->
           val b=rendered(s)
           try{
             val left=12+cw*(i%f.cols); val bottom=size.height-12-ch*(i/f.cols+1)
             val notes=if(single)0f else 42f
             val ratio=min((cw-10)/b.width,(ch-10-notes)/b.height)
             val w=b.width*ratio; val h=b.height*ratio
             val x=left+(cw-w)/2; val y=bottom+notes+(ch-notes-h)/2
             stream.drawImage(JPEGFactory.createFromImage(doc,b,.95f),x,y,w,h)
             if(!single){
                stream.setLineWidth(.3f)
                for(j in 1..3){
                   stream.moveTo(left+6,bottom+12*j)
                   stream.lineTo(left+cw-6,bottom+12*j);stream.stroke()
                }
             }
             val lines=JSONArray(s.boxes)
             for(k in 0 until lines.length()){
               val line=lines.getJSONArray(k)
               val logical=line.getString(0).replace(Regex("[\\p{Cc}\\p{Cf}]")," ").trim()
               if(logical.isEmpty()) continue
               val text=logical.map{ch->if(support.getOrPut(ch){
                   runCatching{font.getStringWidth(ch.toString())}.isSuccess
               })ch else ' '}.joinToString("").ifBlank{"?"}
               val fs=max(1f,(line.getInt(4)-line.getInt(2))*ratio*.85f)
               val target=(line.getInt(3)-line.getInt(1))*ratio
               val scale=100000f*target/max(1f,font.getStringWidth(text)*fs)
               val hex=logical.toByteArray(Charsets.UTF_16BE).joinToString(""){it.toUByte().toString(16).padStart(2,'0')}
               stream.appendRawCommands("/Span << /ActualText <FEFF$hex> >> BDC\n")
               stream.beginText()
               stream.setRenderingMode(RenderingMode.NEITHER)
               stream.setFont(font,fs);stream.setHorizontalScaling(scale.coerceIn(5f,800f))
               stream.newLineAtOffset(x+line.getInt(1)*ratio,y+h-line.getInt(4)*ratio+fs*.12f)
               stream.showText(text);stream.endText();stream.endMarkedContent()
             }
           } finally {b.recycle()}
           progress(++index)
         }
       }
    }
    doc.save(out)
 }
}
