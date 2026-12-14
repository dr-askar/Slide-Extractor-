package pro.slide

import android.net.Uri
import android.graphics.*
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.util.zip.ZipFile
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper

class OfflineTest {
 @Test fun lectureRoundTrip(){
   val inst=InstrumentationRegistry.getInstrumentation()
   val c=inst.targetContext
   val root=File(c.cacheDir,"fixture").apply{mkdirs()}
   val video=File(root,"lecture.mp4")
   inst.context.assets.open("lecture.mp4").use{input->video.outputStream().use{input.copyTo(it)}}
   val p=Project(uri=Uri.fromFile(video).toString(),title="Lecture",duration=9000)
   val db=Library.of(c)
   db.save(p)
   val gate=Gate()
   val slides=mutableListOf<Slide>()
   Reader(c,"eng+ara").use{reader->
     decode(c,p,{true}){ms,frame->
       val tmp=frame(400)
       val diff=gate.offer(signature(tmp),ms,Region())
       tmp.recycle()
       if(diff!=null){
         val b=frame(1920)
         val f=File(root,"$ms.jpg")
         storeImage(b,f)
         val s=reader.scan(b,Slide(project=p.id,time=ms,path=f.path))
         slides.add(db.write(s));b.recycle()
       }
       400L
     }
   }
   assertEquals(3,slides.size)
   assertTrue(slides.last().text.contains("18"))
   assertTrue(db.matches("Glaucoma").isNotEmpty())
   for(fmt in Format.entries){
      val file=File(root,fmt.name+"."+fmt.ext)
      export(c,p,slides,fmt,Uri.fromFile(file)){}
      assertTrue(file.length()>500)
      if(fmt.ext=="pdf")PDDocument.load(file).use{
         assertEquals(if(fmt.cols==1)3 else 1,it.numberOfPages)
         assertTrue(PDFTextStripper().getText(it).contains("18"))
      }else ZipFile(file).use{assertNotNull(it.getEntry(if(fmt==Format.MD)"Lecture.md" else "collection.anki2"))}
   }
   db.clear(p.id);db.remove(p.id)
 }
 @Test fun whisper(){
   val inst=InstrumentationRegistry.getInstrumentation()
   val c=inst.targetContext
   val wav=File(c.cacheDir,"voice.wav")
   inst.context.assets.open("voice.wav").use{input->wav.outputStream().use{input.copyTo(it)}}
   val p=Project(uri=Uri.fromFile(wav).toString(),title="Voice",duration=6500,voice="en")
   val db=Library.of(c)
   db.save(p)
   db.write(Slide(project=p.id,time=0,path="unused"))
   speech(c,p,db,{true}){}
   val s=db.last(p.id)!!
   assertTrue(s.transcript,s.transcript.contains("night",true) || s.transcript.contains("yellow",true))
   assertTrue(s.summary.isNotBlank())
   db.clear(p.id);db.remove(p.id)
 }
}
