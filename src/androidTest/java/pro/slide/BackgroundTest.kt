package pro.slide

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class BackgroundTest {
 @Test fun localLectureAfterHome(){
    val inst=InstrumentationRegistry.getInstrumentation()
    assumeTrue(Build.VERSION.SDK_INT==30 && Build.HARDWARE in setOf("ranchu","goldfish")
        && inst.context.assets.list("").orEmpty().contains("ci-emulator"))
    val c=inst.targetContext
    val db=Library.of(c)
    val file=File(c.cacheDir,"background-test.mp4")
    inst.context.assets.open("lecture.mp4").use{input->file.outputStream().use{input.copyTo(it)}}
    val p=Project(uri=Uri.fromFile(file).toString(),title="Background QA",duration=9000,collapse=false)
    db.save(p)
    val activity=inst.startActivitySync(Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    try{
       c.startForegroundService(Intent(c,Processor::class.java).putExtra("id",p.id).putExtra("autoHtml",true))
       inst.uiAutomation.executeShellCommand("input keyevent KEYCODE_HOME").close()
       val deadline=SystemClock.elapsedRealtime()+120000
       while(SystemClock.elapsedRealtime()<deadline){
          val state=db.project(p.id)?.state.orEmpty()
          if(state!="Ready" && Processor.running.value==null)break
          SystemClock.sleep(150)
       }
       assertEquals("Complete",db.project(p.id)?.state)
       assertEquals(p.duration,db.project(p.id)?.pos)
       assertTrue(db.timeline(p.id).size>=2)
       val prefs=c.getSharedPreferences("videoHtml",android.content.Context.MODE_PRIVATE)
       val uri=Uri.parse(requireNotNull(prefs.getString("uri_"+p.id,null)){prefs.getString("status_"+p.id,"Missing HTML").orEmpty()})
       try{
           val html=c.contentResolver.openInputStream(uri)!!.bufferedReader().use{it.readText()}
           assertTrue(html.contains("Background QA"))
           assertTrue(html.contains("data:image/jpeg;base64,"))
       }finally{
           c.contentResolver.delete(uri,null,null)
           prefs.edit().remove("uri_"+p.id).remove("status_"+p.id).apply()
       }
       val rows=c.metricsFile(p.id).readLines()
       assertEquals(Metrics.header,rows.first())
       val scan=rows.first{it.startsWith("video,")}.split(",")
       assertEquals(Metrics.header.split(",").size,scan.size)
       assertTrue(scan[7].toLong()>0)
       assertTrue(scan[6].toLong()>0)
       assertTrue(rows.any{it.startsWith("dedup,")})
       rows.forEach{android.util.Log.i("SlideQA",it)}
    }finally{
       inst.runOnMainSync{activity.finish()}
       if(Processor.running.value==null){
          db.clear(p.id);db.remove(p.id);c.folder(p.id).deleteRecursively();file.delete()
       }
    }
 }
}
