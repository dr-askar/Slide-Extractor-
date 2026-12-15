package pro.slide

import android.graphics.*
import android.net.Uri
import android.content.ContentValues
import android.provider.MediaStore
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
    val original=WriterPack.ORIGINAL
    val newer=WriterPack.NEWER
    val next=File(c.filesDir,"test-next.gguf")
    assertEquals(original.bytes,input.length())
    assertEquals(newer.bytes,next.length())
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
          val root=automation.rootInActiveWindow
          if(root!=null && root.packageName==c.packageName && search(root))return
          SystemClock.sleep(200)
       }
       fail("Missing control "+label+" in "+automation.rootInActiveWindow?.packageName)
    }
    fun shell(command:String){
       android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use{it.readBytes()}
    }
    // AOSP DocumentsUI handles taps in RecyclerView, and may expose only
    // the tile rather than its filename to accessibility services.
    fun chooseDownload():Boolean{
       val service=automation.serviceInfo
       service.flags=service.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
       automation.serviceInfo=service
       fun locate(node:AccessibilityNodeInfo):Rect?{
          val label=node.text?.toString().orEmpty()+" "+node.contentDescription?.toString().orEmpty()
          if(label.contains("Qwen3",true)){
             val rect=Rect()
             node.getBoundsInScreen(rect)
             if(!rect.isEmpty)return rect
          }
          for(i in 0 until node.childCount){
             val result=node.getChild(i)?.let(::locate)
             if(result!=null)return result
          }
          return null
       }
       var attempts=0
       val end=SystemClock.elapsedRealtime()+24000
       while(SystemClock.elapsedRealtime()<end){
          SystemClock.sleep(650)
          val root=automation.rootInActiveWindow?:continue
          if(attempts>0 && (root.packageName?.toString()==c.packageName || c.hasWriter()))return true
          if(root.packageName?.toString()!="com.android.documentsui")continue
          val rect=locate(root)
          val picture=automation.takeScreenshot()?:continue
          // Only the fresh API 30 Pixel 4 CI fixture has the known one-file
          // grid. Screen centre of that first thumbnail is (298, 925).
          val fixture=Build.VERSION.SDK_INT==30 && picture.width==1080 && picture.height==2280
          if(attempts==0){
             File(c.cacheDir,"Picker.png").outputStream().use{out->picture.compress(Bitmap.CompressFormat.PNG,100,out)}
          }
          picture.recycle()
          if(rect==null && !fixture)continue
          if(automation.rootInActiveWindow?.packageName?.toString()!="com.android.documentsui")continue
          val command=when{
             attempts==0 && rect!=null->"input tap ${rect.centerX()} ${rect.centerY()}"
             attempts<=1 && fixture->"input tap 298 925"
             attempts==2 && fixture->"input tap 320 1210"
             attempts==3->"input keyevent KEYCODE_DPAD_DOWN KEYCODE_ENTER"
             else->"input keyevent KEYCODE_ENTER"
          }
          android.util.Log.i("PickerTest","Attempt $attempts, bounds $rect, $command")
          shell(command)
          attempts++
          SystemClock.sleep(1200)
       }
       return c.hasWriter()
    }
    fun capture(name:String){
       inst.waitForIdleSync()
       SystemClock.sleep(1400)
       check(automation.rootInActiveWindow?.packageName==c.packageName)
       val picture=checkNotNull(automation.takeScreenshot())
       File(c.cacheDir,name).outputStream().use{out->picture.compress(Bitmap.CompressFormat.PNG,100,out)}
       picture.recycle()
    }
    val download=checkNotNull(c.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
       ContentValues().apply{
          put(MediaStore.MediaColumns.DISPLAY_NAME,original.fileName)
          put(MediaStore.MediaColumns.MIME_TYPE,"application/octet-stream")
          put(MediaStore.MediaColumns.RELATIVE_PATH,"Download/")
          put(MediaStore.MediaColumns.IS_PENDING,1)
       }))
    try{
       // Use the system Downloads provider and the actual picker, not file://.
       checkNotNull(c.contentResolver.openOutputStream(download)).use{out->
          input.inputStream().use{assertEquals(original.bytes,it.copyTo(out,131072))}
       }
       // Keep the length at exactly 1,107,409,472 but corrupt one byte.
       // The old release used the same message for this and an early EOF.
       java.io.RandomAccessFile(input,"rw").use{
          it.seek(original.bytes-1)
          val last=it.readUnsignedByte()
          it.seek(original.bytes-1)
          it.writeByte(last xor 1)
       }
       val invalid=assertThrows(PackError::class.java){
          importWriter(c,Uri.fromFile(input),original,{true}){}
       }
       assertEquals(ImportProblem.DIGEST,invalid.issue)
       assertEquals(original.bytes,invalid.actualBytes)
       assertFalse(c.hasWriter())
       assertFalse(File(c.noBackupFilesDir,"writer.part").exists())
       input.delete()
       c.contentResolver.update(download,ContentValues().apply{
          put(MediaStore.MediaColumns.IS_PENDING,0)
       },null,null)
       val pickerWorked=ActivityScenario.launch(MainActivity::class.java).use{
          tap("Models")
          tap("Local writing model")
          tap("Select local GGUF")
          val selected=chooseDownload()
          if(selected){
             val deadline=SystemClock.elapsedRealtime()+90000
             while(!c.hasWriter() && SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(300)
             capture("Verified.png")
          }else{
             automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
             SystemClock.sleep(500)
          }
          selected && c.activeWriter()==original
       }
       // If UI automation fails, still exercise both engines before reporting
       // the UI failure below, to keep native and provider failures distinct.
       if(!pickerWorked)assertEquals(original,importWriter(c,download,original,{true}){})
       assertTrue(c.hasWriter())
       writeNotes(c,p,db,0,"ar",{true}){}
       val s=checkNotNull(db.slide(raw.id))
       assertEquals(raw.text,s.text)
       assertEquals(raw.transcript,s.transcript)
       assertTrue("No draft: "+db.project(p.id)?.state,s.currentDraft().startsWith(raw.text))
       assertTrue(s.draft,s.draft.count{it in '\u0621'..'\u064A'}>8)
       assertTrue(s.approvedNote().isEmpty())
       // Deliberately leave the original profile selected. Content identifies
       // the newer weights automatically. Switching keeps both private copies.
       assertEquals(newer,importWriter(c,Uri.fromFile(next),original,{true}){})
       next.delete()
       assertEquals(newer,c.activeWriter())
       assertTrue(original.installed(c))
       db.write(raw)
       writeNotes(c,p,db,raw.id,"ar",{true}){}
       val second=checkNotNull(db.slide(raw.id))
       assertTrue(second.draft,second.currentDraft().startsWith(raw.text))
       assertTrue(second.draft,second.draft.count{it in '\u0621'..'\u064A'}>8)
       assertTrue(second.approvedNote().isEmpty())
       c.selectWriter(original)
       assertEquals(original,c.activeWriter())
       c.selectWriter(newer)
       ActivityScenario.launch(MainActivity::class.java).use{
          tap("عربي")
          tap("النماذج")
          tap("نموذج الصياغة المحلي")
          capture("Models.png")
       }
       ActivityScenario.launch(MainActivity::class.java).use{
          capture("Library.png")
          tap("OCT")
          tap("00:00:00")
          capture("Study.png")
       }
       // Change display settings only between activities. On Android 11 a
       // density change can invalidate the accessibility tree mid-navigation.
       fun display(command:String){
          shell(command)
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
       assertTrue("Downloads UI did not complete, direct content URI import succeeded",pickerWorked)
    }finally{
       db.clear(p.id);db.remove(p.id)
       c.contentResolver.delete(download,null,null)
       file.delete();input.delete();next.delete()
       WriterPack.entries.forEach{it.file(c).delete()}
    }
 }
}
