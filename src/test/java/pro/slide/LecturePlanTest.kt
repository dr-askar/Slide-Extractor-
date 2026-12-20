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
        val slides=(1L..33L).map{Slide(id=it,project=1,time=it,path="private.jpg",text="A case",transcript="Case $it")}
        val items=lectureInputs(slides)
        val groups=lectureBatches(items)
        assertEquals(listOf(16,16,1),groups.map{it.size})
        assertFalse(groupPrompt(groups.first()).contains("private.jpg"))
        assertEquals(items,groups.flatten())
    }

    private fun sample(count:Int,size:Int=20)=lectureInputs((1L..count.toLong()).map{
        Slide(id=it,project=1,time=it,path="",text="Case $it",transcript="a".repeat(size))
    })
    private fun reply(g:List<NoteInput>)=g.reversed().joinToString(",","[","]"){
        """{"id":"${it.key}","note":"شرح الشريحة ${it.key}"}"""
    }
    @Test fun longInputsStayBounded(){
        val g=lectureBatches(sample(20,4900))
        assertTrue(g.all{groupPrompt(it).length<=16000})
        assertEquals(20,g.flatten().size)
    }
    @Test fun recoverSixthAndContinue(){
        val items=sample(112)
        val groups=lectureBatches(items)
        val saved=mutableSetOf<String>()
        val calls=runLectureBatches(groups,true,6,{g,n,_->if(n==6)"bad" else reply(g)},{i,note->
            assertTrue(note.endsWith(i.key))
            assertTrue(saved.add(i.key))
        })
        assertEquals(9,calls)
        assertEquals(112,saved.size)
    }
    @Test fun languageDuplicateAndCap(){
        val items=sample(3)
        val raw="""[{"id":"s1","note":"شرح صحيح"},{"id":"s2","note":"English only"},{"id":"s3","note":"شرح آخر"},{"id":"s3","note":"شرح مكرر"}]"""
        assertEquals(setOf("s1"),lectureAnswers(items,raw,true).keys)
        assertEquals(1,runLectureBatches(listOf(items),true,0,{_,_,_->raw},{_,_->}))
        val saved=mutableListOf<String>()
        runLectureBatches(listOf(items),true,2,{g,_,again->
            if(again){assertEquals(listOf("s2","s3"),g.map{it.key});reply(g)}else raw
        },{i,_->saved.add(i.key)})
        assertEquals(listOf("s1","s2","s3"),saved)
    }
}