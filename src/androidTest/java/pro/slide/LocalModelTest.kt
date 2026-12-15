package pro.slide

import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Test
import org.junit.Assert.*
import org.junit.Assume.assumeTrue

// Explicit opt-in on a fresh CI emulator, with artificial study material only.
// No models ship inside the app or test APK.
class LocalModelTest {
 @Test fun importAndRewrite(){
    val inst=InstrumentationRegistry.getInstrumentation()
    assumeTrue(InstrumentationRegistry.getArguments().getString("writer")=="true" &&
       Build.HARDWARE in setOf("ranchu","goldfish") && inst.context.assets.list("").orEmpty().contains("ci-emulator"))
    val c=inst.targetContext
    val input=File(c.filesDir,"test-writer.gguf")
    assertFalse(c.hasWriter())
    assertEquals(WRITER_BYTES,input.length())
    val db=Library.of(c)
    val p=Project(uri="pictures",title="OCT • متابعة الفحص",duration=0,state="Complete")
    val file=File(c.cacheDir,"study-slide.jpg")
    val image=Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(image)
    canvas.drawColor(Color.rgb(20,48,62))
    val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(137,237,204);textSize=33f}
    canvas.drawText("OPHTHALMOLOGY     /     OCT",82f,118f,pen)
    pen.color=Color.WHITE
    pen.textSize=76f
    canvas.drawText("Follow-up examination",82f,282f,pen)
    pen.textSize=46f
    canvas.drawText("IOP OD 18 mmHg   •   OS 14 mmHg",82f,435f,pen)
    canvas.drawText("OCT: RNFL",82f,516f,pen)
    storeImage(image,file)
    image.recycle()
    db.save(p)
    val raw=db.write(Slide(project=p.id,time=0,path=file.path,text="IOP OD 18 mmHg · OS 14 mmHg. OCT: RNFL",
      transcript="The lecturer compared the OCT with last year's scan and reported no change in the left eye.",spoken=true))
    val automation=inst.uiAutomation
    fun tap(label:String){
       val end=SystemClock.elapsedRealtime()+12000
       fun search(node:AccessibilityNodeInfo):Boolean{
          if(node.text?.toString()?.contains(label)==true){
             var action:AccessibilityNodeInfo?=node
             while(action!=null){
                if(action.isClickable && action.isEnabled && action.performAction(AccessibilityNodeInfo.ACTION_CLICK))return true
                action=action.parent
             }
          }
          for(i in 0 until node.childCount)if(node.getChild(i)?.let(::search)==true)return true
          return false
       }
       while(SystemClock.elapsedRealtime()<end){
          if(automation.rootInActiveWindow?.let(::search)==true)return
          SystemClock.sleep(200)
       }
       fail("Missing control "+label)
    }
    fun capture(name:String){
       inst.waitForIdleSync()
       SystemClock.sleep(1400)
       check(automation.rootInActiveWindow?.packageName==c.packageName)
       val picture=checkNotNull(automation.takeScreenshot())
       File(c.cacheDir,name).outputStream().use{out->picture.compress(Bitmap.CompressFormat.PNG,100,out)}
       picture.recycle()
    }
    try{
       importWriter(c,Uri.fromFile(input),{true}){}
       assertTrue(c.hasWriter())
       input.delete()
       writeNotes(c,p,db,0,"ar",{true}){}
       val s=checkNotNull(db.slide(raw.id))
       assertEquals(raw.text,s.text)
       assertEquals(raw.transcript,s.transcript)
       assertTrue("No draft: "+db.project(p.id)?.state,s.currentDraft().startsWith(raw.text))
       assertTrue(s.draft,s.draft.count{it in '\u0621'..'\u064A'}>8)
       assertTrue(s.approvedNote().isEmpty())
       ActivityScenario.launch(MainActivity::class.java).use{
          tap("عربي")
          capture("Library.png")
          tap("OCT")
          tap("00:00:00")
          capture("Study.png")
       }
       // Change display settings only between activities. On Android 11 a
       // density change can invalidate the accessibility tree mid-navigation.
       fun display(command:String){
          android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use{it.readBytes()}
          SystemClock.sleep(1200)
       }
       try{
          display("wm size 640x1280")
          display("wm density 320")
          ActivityScenario.launch(MainActivity::class.java).use{capture("Compact.png")}
       }finally{
          display("wm density reset")
          display("wm size reset")
       }
    }finally{
       db.clear(p.id);db.remove(p.id)
       file.delete();input.delete();c.writerFile().delete()
    }
 }
}
