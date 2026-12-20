package pro.slide
import org.junit.Assert.*
import org.junit.Test
class LecturePlanTest {
    @Test fun rollingCaptions(){
        val text="The patient is here\nThe patient is here today\nThe patient is here today\nIOP 18\nIOP 19"
        assertEquals("The patient is here today\nIOP 18\nIOP 19",lectureClean(text))
    }
    @Test fun longDiscussion(){
        val long="x".repeat(5399)+"👁"+" words ".repeat(1200)
        val split=lectureParts(long)
        assertEquals(long,split.joinToString(""))
        assertTrue(split.all{it.length<=5400 && !it.last().isHighSurrogate()})
    }
    @Test fun boundedRequests(){
        val slides=(1L..11L).map{Slide(id=it,project=1,time=it,path="private.jpg",text="A case",transcript="Case $it")}
        val items=lectureInputs(slides)
        val groups=lectureBatches(items)
        assertEquals(listOf(4,4,3),groups.map{it.size})
        assertFalse(groupPrompt(groups.first()).contains("private.jpg"))
        assertEquals(items,groups.flatten())
    }
}
