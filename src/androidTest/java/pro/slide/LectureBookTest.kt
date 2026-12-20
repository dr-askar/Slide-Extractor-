package pro.slide

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LectureBookTest {
    @Test fun exportAndResumeOffline(){
        val c=InstrumentationRegistry.getInstrumentation().targetContext
        val p=Project(uri="pictures",title="Test <script>",duration=0)
        val folder=c.folder(p.id)
        val img=File(folder,"frame.jpg")
        val out=File(folder,"lecture.html")
        val b=Bitmap.createBitmap(640,320,Bitmap.Config.ARGB_8888)
        storeImage(b,img)
        b.recycle()
        val s=Slide(id=1,project=p.id,time=1000L,path=img.path,text="A > B",transcript="محاضرة <script>alert(1)</script>")
        val slides=listOf(s)
        val original=img.readBytes()
        try{
            Processor.pause=false
            val plan=LecturePlan(c,p,slides,"test","Arabic")
            assertEquals(1,plan.missing.size)
            val job=Intent().putExtra("lang","ar").putExtra("snapshot",plan.fingerprint)
            c.lectureBook(p,slides,job,Uri.fromFile(out)){}
            val html=out.readText()
            assertTrue(html.contains("data:image/jpeg;base64,/9j/"))
            assertTrue(html.contains("محاضرة &lt;script&gt;"))
            assertFalse(html.contains("<script>"))
            assertTrue(html.contains("<details open"))
            plan.store(plan.items.single(),"شرح محفوظ")
            assertTrue(LecturePlan(c,p,slides,"test","Arabic").missing.isEmpty())
            assertEquals(1,LecturePlan(c,p,slides,"test","English").missing.size)
            assertEquals(1,LecturePlan(c,p,listOf(s.copy(text="Other")),"test","Arabic").missing.size)
            c.lectureBook(p,slides,job.putExtra("model","test"),Uri.fromFile(out)){}
            assertTrue(out.readText().contains("شرح محفوظ"))
            val automatic=Intent("videoBook").putExtra("model","test").putExtra("lang","ar").putExtra("cap",Int.MAX_VALUE)
            val (uri,status)=c.videoHtml(p,slides,automatic){}
            try{
                assertTrue(status.contains("HTML"))
                assertEquals("text/html",c.contentResolver.getType(uri))
                val saved=c.contentResolver.openInputStream(uri)!!.bufferedReader().use{it.readText()}
                assertTrue(saved.substringBefore("</nav>").contains("شرح محفوظ"))
                assertEquals("شرح محفوظ",c.withLectureDrafts(p,slides,slides).single().currentDraft())
                assertTrue(saved.contains("data:image/jpeg;base64,"))
            }finally{c.contentResolver.delete(uri,null,null)}
            assertArrayEquals(original,img.readBytes())
        }finally{folder.deleteRecursively()}
    }
}
