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
 @Test fun noteReviewAndSearch(){
   System.loadLibrary("slidenotes")
   val c=InstrumentationRegistry.getInstrumentation().targetContext
   val db=Library.of(c)
   val p=Project(uri="pictures",title="Review",duration=0)
   val img=File(c.cacheDir,"source.jpg")
   val picture=Bitmap.createBitmap(640,320,Bitmap.Config.ARGB_8888)
   storeImage(picture,img)
   picture.recycle()
   db.save(p)
   try{
      val original=db.write(Slide(project=p.id,time=0,path=img.path,text="OCT",transcript="spoken words"))
      val candidate=db.write(original.copy(draft="Editedstudytext",sourceKey=original.sourceId()))
      fun md(s:Slide):String{
         val file=File(c.cacheDir,"study.zip")
         export(c,p,listOf(s),Format.MD,Uri.fromFile(file)){}
         return ZipFile(file).use{it.getInputStream(it.getEntry("Lecture.md")).reader().readText()}
      }
      assertFalse(md(candidate).contains("Editedstudytext"))
      assertFalse(db.matches("editedstudytext").contains(candidate.id))
      val accepted=db.write(candidate.revised(candidate.draft,true))
      assertTrue(md(accepted).contains("Editedstudytext"))
      assertTrue(md(accepted).contains("spoken words"))
      assertTrue(db.matches("editedstudytext").contains(accepted.id))
      val changed=db.write(accepted.copy(transcript="corrected"))
      assertFalse(changed.approved)
      assertFalse(md(changed).contains("Editedstudytext"))
      assertFalse(db.matches("editedstudytext").contains(accepted.id))
   }finally{db.clear(p.id);db.remove(p.id)}
 }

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
      if(fmt==Format.HTML){
         val html=file.readText()
         assertTrue(html.contains("id='contents'"))
         assertTrue(html.contains("href='#s0'"))
         assertTrue(html.contains("id=\"s0\""))
         continue
      }
      if(fmt==Format.TXT){assertTrue(file.readText().contains(p.title)); continue}
      assertTrue(file.length()>500)
      if(fmt.ext=="pdf")PDDocument.load(file).use{
         assertEquals(if(fmt.cols==1)4 else 2,it.numberOfPages)
         assertEquals(3,it.getPage(0).annotations.size)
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
 @Test fun zoomAndCaptions(){
   val inst=InstrumentationRegistry.getInstrumentation()
   val c=inst.targetContext
   val m4a=File(c.cacheDir,"zoom.m4a")
   inst.context.assets.open("zoom.m4a").use{input->m4a.outputStream().use{input.copyTo(it)}}
   val p=Project(uri=Uri.fromFile(m4a).toString(),title="Zoom",duration=6900,
      voice="en",audioOnly=true,ocr=false)
   val db=Library.of(c)
   db.save(p)
   audioSections(c,p,db)
   speech(c,p,db,{true}){}
   val spoken=db.timeline(p.id).single()
   assertTrue(spoken.transcript,spoken.transcript.contains("night",true) || spoken.transcript.contains("yellow",true))
   val vtt=File(c.cacheDir,"Zoom.vtt")
   vtt.writeText("WEBVTT\n\n1\n00:00:01.100 --> 00:00:03.900\nالعين OCT")
   assertEquals(1,attachCaptions(c,p,db,Uri.fromFile(vtt)))
   val updated=db.timeline(p.id)
   assertEquals("العين OCT",updated.single().transcript)
   assertTrue(db.matches("العين").contains(updated.single().id))
   val text=File(c.cacheDir,"Transcript.txt")
   export(c,p,updated,Format.TXT,Uri.fromFile(text)){}
   assertTrue(text.readText().contains("[00:00:00]\nالعين OCT"))
   db.clear(p.id);db.remove(p.id);c.folder(p.id).deleteRecursively()
 }
 @Test fun capturedFramesAndResume(){
   val c=InstrumentationRegistry.getInstrumentation().targetContext
   val p=Project(uri="https://www.youtube.com/watch?v=abcdefgh_12",title="Playback",duration=12000,language="eng")
   val db=Library.of(c)
   db.save(p)
   val image=Bitmap.createBitmap(900,506,Bitmap.Config.ARGB_8888)
   val canvas=Canvas(image)
   val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.BLACK;textSize=54f}
   for(i in 0..2){
      canvas.drawColor(Color.WHITE)
      canvas.drawText("Retina Lecture",66f,112f,paint)
      canvas.drawText(if(i==1)"Macula 30" else "Glaucoma 18",66f,250f,paint)
      val f=File(c.folder(p.id),"slide-$i.jpg")
      storeImage(image,f)
      db.write(Slide(project=p.id,time=i*4000L,path=f.path,quality=-1))
   }
   image.recycle()
   var ticks=0
   readCaptured(c,p,db,{ticks++==0}){}
   assertEquals(2,db.pendingOcr(p.id))
   readCaptured(c,p,db,{true}){}
   assertEquals(0,db.pendingOcr(p.id))
   hideRepeats(db,p.id)
   val timeline=db.timeline(p.id)
   assertEquals(2,timeline.count{!it.hidden})
   assertEquals(timeline.first().id,timeline.last().repeatOf)
   db.clear(p.id);db.remove(p.id);c.folder(p.id).deleteRecursively()
 }
 @Test fun lowContrastText(){
    val c=InstrumentationRegistry.getInstrumentation().targetContext
    val b=Bitmap.createBitmap(800,450,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(b)
    canvas.drawColor(Color.rgb(54,54,54))
    val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(107,107,107);textSize=48f}
    canvas.drawText("Retina Lecture",60f,130f,pen)
    canvas.drawText("OCT 18",60f,250f,pen)
    Reader(c,"eng").use{reader->
       val s=reader.scan(b,Slide(project=1,time=0,path="test"),true)
       assertTrue(s.text,s.text.contains("Retina",true) && s.text.contains("18"))
       assertTrue(s.boxes.length>4)
    }
    b.recycle()
 }
 @Test fun optionalPackAndPlayback(){
    val inst=InstrumentationRegistry.getInstrumentation()
    val c=inst.targetContext
    val name="Whisper-Small-Offline.zip"
    org.junit.Assume.assumeTrue(inst.context.assets.list("").orEmpty().contains(name))
    val pack=File(c.cacheDir,name)
    val db=Library.of(c)
    val p=Project(uri="https://www.youtube.com/watch?v=abcdefgh_12",title="Playback",duration=6800,voice="en")
    val pref=c.getSharedPreferences("speech",0)
    val wasInstalled=c.smallInstalled()
    val old=pref.getBoolean("quality",true)
    try{
       inst.context.assets.open(name).use{input->pack.outputStream().use{input.copyTo(it)}}
       installPack(c,Uri.fromFile(pack)){}
       pref.edit().putBoolean("quality",true).commit()
       assertTrue(c.qualitySpeech())
       pack.delete()
       val wav=inst.context.assets.open("voice.wav").use{it.readBytes()}
       // Native 16 kHz PCM in the same format as permitted playback capture.
       val start=wav.toString(Charsets.ISO_8859_1).indexOf("data")+8
       assertTrue(start>=12)
       c.recording(p).outputStream().use{it.write(wav,start,wav.size-start)}
       db.save(p)
       db.write(Slide(project=p.id,time=0,path="unused"))
       speech(c,p,db,{true}){}
       val text=db.last(p.id)!!.transcript
       assertTrue(text,text.contains("yellow",true) || text.contains("night",true))
       assertFalse(c.recording(p).exists())
    }finally{
       db.clear(p.id);db.remove(p.id);c.folder(p.id).deleteRecursively()
       if(!wasInstalled)c.smallDir().deleteRecursively()
       pref.edit().putBoolean("quality",old).commit()
       pack.delete()
    }
 }
 @Test fun mixedArabicSlide(){
    val inst=InstrumentationRegistry.getInstrumentation()
    val b=inst.context.assets.open("mixed.png").use{BitmapFactory.decodeStream(it)}!!
    Reader(inst.targetContext,"eng+ara+deu").use{reader->
       val s=reader.scan(b,Slide(project=1,time=0,path="unused"))
       val text=normalize(s.text)
       assertTrue(text,text.contains("ضغط") && text.contains("الفحص"))
       assertTrue(text,text.contains("18") && text.contains("retinal") && text.contains("makula"))
       assertTrue(s.boxes,org.json.JSONArray(s.boxes).length()>=5)
    }
    b.recycle()
 }
 @Test fun germanScreenshot(){
    val c=InstrumentationRegistry.getInstrumentation().targetContext
    val b=Bitmap.createBitmap(900,1600,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(b)
    canvas.drawColor(Color.BLACK)
    val pen=Paint(Paint.ANTI_ALIAS_FLAG)
    pen.color=Color.WHITE
    canvas.drawRect(0f,520f,900f,1026f,pen)
    pen.color=Color.BLACK
    pen.textSize=62f
    canvas.drawText("Netzhaut und Makula",60f,720f,pen)
    canvas.drawText("Visus 18",60f,850f,pen)
    val file=File(c.cacheDir,"crop.png")
    file.outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
    b.recycle()
    val db=Library.of(c)
    val id=pictures(c,listOf(Uri.fromFile(file),Uri.fromFile(file)),"deu+eng",db)
    assertTrue(db.last(id)!!.repeatOf>0)
    assertEquals(1,db.timeline(id).count{!it.hidden})
    val s=db.last(id)!!
    assertTrue(s.crop.quad()[1] in .29f.. .36f)
    assertTrue(s.text,s.text.contains("Makula",true))
    db.clear(id);db.remove(id);c.folder(id).deleteRecursively()
 }
}
