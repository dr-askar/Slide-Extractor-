package pro.slide
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class DiscussionTest {
    private val sample=Slide(id=1,project=1,time=750000,path="",text="Thank You.\ncontact")
    @Test fun closingSlide(){
        assertEquals(750000L,discussionStart(listOf(sample),900000))
        assertEquals(750000L,discussionStart(listOf(sample.copy(text="شكراً لكم")),900000))
        assertNull(discussionStart(listOf(sample.copy(text="Thank you for referral")),900000))
        assertNull(discussionStart(listOf(sample.copy(time=120000)),900000))
        assertNull(discussionStart(listOf(sample.copy(spoken=true)),900000))
        assertNull(discussionStart(listOf(sample.copy(text="Question #2")),900000))
    }
    @Test fun boundaries(){
        assertEquals(listOf(120000L,360000L),discussionCuts(0,490000,setOf(240000L)))
        assertTrue(discussionCuts(0,150000,emptySet()).isEmpty())
        val part=sample.copy(flag="Discussion",transcript="Question about timing")
        assertTrue(NoteInput(part,part).ocr.isEmpty())
        assertEquals(part.transcript,NoteInput(part,part).speech)
        assertFalse(sample.readableText().isEmpty())
    }
    @Test fun portraitSpeaker(){
        val bounds=WebinarBounds()
        fun image(change:Boolean,landscape:Boolean=false,extra:Boolean=false)=IntArray(N){i->
            val x=i%W;val y=i/W
            when{
                x in 22..239->240
                extra && x in 262..315 && y in 76..102->185
                x in (if(landscape)262 else 278)..303 && y<36->if(change && x in 280..287 && y<15)85 else 210
                x in 263..302 && y in 30..35->200
                else->0
            }
        }
        assertEquals(full,bounds.read(image(false),1.955f))
        val crop=bounds.read(image(true),1.955f)
        assertNotNull(crop);assertNotEquals(full,crop)
        assertEquals(crop,bounds.read(image(false,true),1.955f))
        assertEquals(full,bounds.read(image(false,true,true),1.955f))
    }
    @Test fun replayDetachedCamera(){
        val dir=System.getenv("SLIDE_LACRIMAL_SAMPLE")?:return
        val frames=File(dir,"raw").inputStream().buffered()
        val bounds=WebinarBounds()
        val gate=Gate()
        val kept=mutableListOf<Int>()
        val visible=mutableListOf<Int>()
        frames.use{stream->
            val bytes=ByteArray(N)
            for(i in 1..129){
                java.io.DataInputStream(stream).readFully(bytes)
                val a=IntArray(N){bytes[it].toInt() and 255}
                for(k in 0..3){
                    val box=bounds.read(a,1760f/900)?:full
                    val area=if(box==full)Region() else Region((box[0]*W).toInt()+3,(box[2]*W).toInt()-3,top=2,bottom=H-2)
                    if(k==3 && box==full)visible+=i
                    if(gate.offer(a,1200L*i+k*280,area)!=null)kept+=i
                }
            }
        }
        println("Replay kept=$kept full=$visible")
        assertEquals(1,kept.count{it in 94..127})
        assertTrue(kept.containsAll(listOf(44,45,46,47,48,49,85,86,87,88,89,92,93,94,128)))
    }
}
