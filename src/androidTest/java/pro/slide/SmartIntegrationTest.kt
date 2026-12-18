package pro.slide

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SmartIntegrationTest {
    @Test fun saveDuringSpeechAndPaginate(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Library.of(context)
        val p=Project(uri="pictures",title="Test",duration=0)
        val img=File(context.cacheDir,"panel.jpg")
        val pdf=File(context.cacheDir,"panel.pdf")
        val bitmap=Bitmap.createBitmap(640,320,Bitmap.Config.ARGB_8888)
        storeImage(bitmap,img)
        bitmap.recycle()
        db.save(p)
        try{
            val initial=db.write(Slide(project=p.id,time=1000L,path=img.path,text="Adenoma"))
            val expected=initial.copy(transcript="تجربة عربية",summary="raw excerpt",spoken=true)
            val note="HeadMarker\n"+"كلمات ثنائية اللغة مع OCT ومعلومات عامة.\n".repeat(75)+"TailMarker"
            assertTrue(db.commitDraft(initial,expected,note,"ar"))
            assertFalse(db.slide(initial.id)!!.spoken)
            db.finishSpeech(listOf(expected))
            val saved=db.slide(initial.id)!!
            assertTrue(saved.spoken)
            assertEquals(note,saved.currentDraft())
            assertFalse(db.commitDraft(initial,expected,"stale reply","en"))
            export(context,p,listOf(saved),Format.DRAFTS,Uri.fromFile(pdf)){}
            PDDocument.load(pdf).use{doc->
                assertTrue(doc.numberOfPages>1)
                val text=PDFTextStripper().getText(doc)
                assertTrue(text.contains("HeadMarker"))
                assertTrue(text.contains("TailMarker"))
                assertFalse(text.contains("raw excerpt"))
            }
            db.write(saved.revised("reviewed",true))
            assertFalse(db.commitDraft(saved,saved,"overwrite","en"))
            val second=db.write(initial.copy(id=0,time=2000L))
            val after=second.copy(spoken=true,transcript="explanation")
            db.finishSpeech(listOf(after))
            assertTrue(db.commitDraft(second,after,"late answer","en"))
            assertEquals("late answer",db.slide(second.id)!!.currentDraft())
        }finally{
            db.clear(p.id);db.remove(p.id)
            img.delete();pdf.delete()
        }
    }
}
