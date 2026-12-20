package pro.slide

import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Test
import org.junit.Assert.*
import org.junit.Assume.assumeTrue

class ScreenIntegrationTest {
 @Test fun captionStrips(){
    val c=InstrumentationRegistry.getInstrumentation().targetContext
    val p=Project(uri=SCREEN_URI,title="Lecture",duration=10000,language="eng",captions=true)
    val db=Library.of(c)
    db.save(p)
    val b=Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(b)
    val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.WHITE;textSize=54f}
    try{
       val store=CaptionStrips(c,p)
       listOf("Retina lecture","Visual field").forEachIndexed{i,words->
          val at=i*5000L
          db.write(Slide(project=p.id,time=at,path="unused"))
          canvas.drawColor(Color.BLACK)
          canvas.drawText(words,198f,650f,pen)
          store.offer(b,at);store.offer(b,at+2000)
       }
       assertEquals(2,c.stripFiles(p).size)
       readStrips(c,p,db,"","eng",{true}){}
       val out=db.timeline(p.id)
       assertTrue(out.first().transcript,out.first().transcript.contains("Retina",true))
       assertTrue(out.last().transcript,out.last().transcript.contains("Visual",true))
       assertFalse(c.stripDir(p).exists())
    }finally{b.recycle();db.clear(p.id);db.remove(p.id);c.folder(p.id).deleteRecursively()}
 }
 @Test fun linkedRecording(){
   val inst=InstrumentationRegistry.getInstrumentation()
   val c=inst.targetContext
   val m4a=File(c.cacheDir,"linked.m4a")
   inst.context.assets.open("zoom.m4a").use{input->m4a.outputStream().use{input.copyTo(it)}}
   val p=Project(uri=SCREEN_URI,title="Lecture",duration=6600,voice="en",soundUri=Uri.fromFile(m4a).toString())
   val db=Library.of(c)
   try{
      db.save(p)
      db.write(Slide(project=p.id,time=0,path="unused"))
      speech(c,p,db,{true}){}
      val text=db.last(p.id)!!.transcript
      assertTrue(text,text.contains("yellow",true) || text.contains("night",true))
      val vtt=File(c.cacheDir,"linked.vtt")
      vtt.writeText("WEBVTT\n\n00:00:04.100 --> 00:00:05.900\nBefore\n\n00:02:00.500 --> 00:02:07.000\nRetina OCT")
      attachCaptions(c,p,db,Uri.fromFile(vtt),120000L)
      assertEquals("Retina OCT",db.last(p.id)!!.transcript)
   }finally{db.clear(p.id);db.remove(p.id);c.folder(p.id).deleteRecursively();m4a.delete()}
 }

 // This test runs only on a fresh CI emulator populated with synthetic content.
 // No permissions are pre-granted. Exercise the normal system sharing dialog.
 @Test fun liveSystemProjection(){
   val inst=InstrumentationRegistry.getInstrumentation()
   assumeTrue(Build.VERSION.SDK_INT==30 && Build.HARDWARE in setOf("ranchu","goldfish")
      && inst.context.assets.list("").orEmpty().contains("ci-emulator"))
   val c=inst.targetContext
   val db=Library.of(c)
   val automation=inst.uiAutomation
   fun until(desc:String,timeout:Long=15000,test:()->Boolean){
      val end=SystemClock.elapsedRealtime()+timeout
      while(SystemClock.elapsedRealtime()<end){
         if(test())return
         SystemClock.sleep(200)
      }
      fail(desc)
   }
   fun tap(label:String,owner:String){
      until("Missing $label on $owner"){
         val root=automation.rootInActiveWindow?:return@until false
         if(root.packageName?.toString()!=owner)return@until false
         fun locate(node:AccessibilityNodeInfo):Boolean{
            if(node.text?.toString()?.contains(label,true)==true){
               var button:AccessibilityNodeInfo?=node
               while(button!=null){
                  if(button.isClickable && button.isEnabled && button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                     return true
                  button=button.parent
               }
            }
            for(i in 0 until node.childCount){
               val child=node.getChild(i)?:continue
               if(locate(child))return true
            }
            return false
         }
         locate(root)
      }
   }
   ActivityScenario.launch(MainActivity::class.java).use{scenario->
      tap("Audio, YouTube, screen or images",c.packageName)
      tap("Zoom or any app",c.packageName)
      tap("Share screen",c.packageName)
      tap("Start now","com.android.systemui")
      until("Foreground projection did not start"){Processor.running.value!=null}
      val id=checkNotNull(Processor.running.value)
      try{
         fun page(heading:String,background:Int,foreground:Int){
            scenario.onActivity{activity->
               activity.setContentView(TextView(activity).apply{
                  text=heading;gravity=Gravity.CENTER;textSize=40f
                  setBackgroundColor(background);setTextColor(foreground)
               })
            }
         }
         page("Lecture one",Color.WHITE,Color.BLACK)
         SystemClock.sleep(7400)
         page("Lecture two",Color.rgb(25,70,95),Color.WHITE)
         SystemClock.sleep(3300)
         Processor.pause=true
         until("Capture and OCR did not finish",60000){Processor.running.value==null}
         val p=checkNotNull(db.project(id))
         assertTrue(p.screen)
         assertEquals("Complete",p.state)
         assertTrue("duration="+p.duration,p.duration>=5500)
         val slides=db.timeline(id)
         assertTrue("Captured "+slides.size+" slides",slides.size>=2)
         assertTrue(slides.all{File(it.path).length()>500 && it.quality>=0})
         assertFalse(c.recording(p).exists())
      }finally{
         Processor.pause=true
         if(Processor.running.value==null){db.clear(id);db.remove(id);c.folder(id).deleteRecursively()}
      }
   }
 }
}
