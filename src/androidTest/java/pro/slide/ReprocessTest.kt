package pro.slide

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ReprocessTest {
    @Test fun draftsDoNotPreventReversibleGrouping(){
        val c=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Library.of(c)
        val p=Project(uri="pictures",title="Review",duration=6000)
        val dir=c.folder(p.id)
        val img=File(dir,"pic.jpg")
        val b=Bitmap.createBitmap(640,320,Bitmap.Config.ARGB_8888)
        b.eraseColor(android.graphics.Color.WHITE)
        storeImage(b,img);b.recycle()
        db.save(p)
        try{
            for(i in 1..3){
                val s=Slide(project=p.id,time=1000L*i,path=img.path,text="Slide",transcript="Speech $i",draft="Draft $i",flag="Original",approved=i==3)
                db.write(s.copy(sourceKey=s.sourceId()))
            }
            val all=db.forExport(p.id)
            val rows=reviewRows(all,true)
            val cards=reviewCards(rows)
            assertEquals(2,cards.size)
            assertTrue(cards.first().transcript.contains("Speech 1"))
            assertTrue(cards.first().transcript.contains("Speech 2"))
            assertTrue(cards.first().currentDraft().isEmpty())
            assertTrue(cards.last().approved)
            db.applyReview(p.id,all,rows)
            assertEquals(rows,db.forExport(p.id))
            assertEquals(cards,lectureSlides(p,db.forExport(p.id)))
            db.undoReview(p.id)
            assertEquals(all,db.forExport(p.id))
        }finally{db.clear(p.id);db.remove(p.id);dir.deleteRecursively()}
    }
}
