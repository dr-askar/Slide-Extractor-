package pro.slide

import org.junit.Assert.*
import org.junit.Test
import java.nio.*
import kotlin.math.sin

class CloudSpeechTest {
    @Test fun fourRounds(){
        for(n in listOf(1,2,3,4,25,100))for(reason in listOf("429","401","403","503","network")){
            val r=GroqRoute(n)
            val actual=mutableListOf<Int>()
            repeat(n*4){
                actual+=r.index
                assertEquals(it/n+1,r.round)
                assertEquals(it<n*4-1,r.canRetry(reason,false))
                if(r.canRetry(reason,false))r.next()
            }
            assertEquals(List(n*4){it%n},actual)
            assertEquals(if(n==1)0 else n*4-1,r.switches)
            r.beginClip()
            assertEquals(1,r.round)
            assertTrue(r.canRetry(reason,false))
        }
        val route=GroqRoute(3)
        assertFalse(route.canRetry("network",true))
        assertFalse(route.canRetry("quota",false))
        assertFalse(route.canRetry("400",false))
        val keys=(1..100).map{Credential("id$it",audioName(false,it),GROQ,"test$it")}+
            Credential("paid","Paid",GROQ,"paid-test")
        assertEquals(100,audioOrder(keys,false,"id99",true).size)
        assertEquals(listOf("id99","id100","id1"),audioOrder(keys,false,"id99",true).take(3).map{it.id})
        assertEquals("Free 4",audioOrder(keys,false,"id4",false).single().name)
        assertTrue(audioOrder(keys,false,"paid",true).isEmpty())
        assertEquals("paid",audioOrder(keys,true,"paid",true).single().id)
    }
    @Test fun waitPolicy(){
        assertEquals(2500L,retryDelay("2.5",0))
        assertEquals(3600000L,retryDelay("3600",0))
        assertEquals(4000L,retryDelay(null,1))
    }
    @Test fun rollingLimits(){
        val now=10000000000L
        assertTrue(quotaOk(emptyList(),now,25,false))
        assertTrue(quotaOk(List(9){Debit(now,12)},now,10,false))
        assertTrue(quotaOk(List(96){Debit(now,25)},now,25,false))
        assertTrue(quotaOk(List(7000){Debit(now,25)},now,25,false))
        assertFalse(quotaOk(List(6912){Debit(now,25)},now,10,true))
        assertTrue(quotaOk(List(6912){Debit(now-30L*86400000,25)},now,10,true))
        assertFalse(quotaOk(emptyList(),now,26,true))
    }
    @Test fun packet(){
        val bytes=groqBody("test",floatArrayOf(-1f,0f,.5f,1f),"ar")
        val body=bytes.toString(Charsets.ISO_8859_1)
        assertTrue(body.contains("name=\"language\"\r\n\r\nar\r\n"))
        assertTrue(body.contains("whisper-large-v3-turbo"))
        assertTrue(body.endsWith("\r\n--test--\r\n"))
        val i=body.indexOf("RIFF")
        val buffer=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(44,buffer.getInt(i+4))
        assertEquals(16000,buffer.getInt(i+24))
        assertEquals(8,buffer.getInt(i+40))
        assertEquals(-32767,buffer.getShort(i+44).toInt())
        assertFalse(groqBody("b",floatArrayOf(1f),"auto").decodeToString().contains("language"))
        assertEquals("",groqText("""{"text":" "}"""))
        assertEquals("الشرح",groqText("""{"text":" الشرح "}"""))
        assertTrue(runCatching{groqText("""{"error":"quota"}""")}.isFailure)
    }
    @Test fun liveAndFinalUseIdenticalWindows(){
        fun run(finish:Boolean):List<String>{
            val blocks=mutableListOf<String>()
            val clock=AcousticTimeline(1.25){start,end,a,overlap->
                blocks.add("$start/$end/${a.contentHashCode()}/$overlap")
            }
            repeat(620){i->
                clock.add(7000L+125*i,FloatArray(1600){(.3*sin((i*1600+it)*0.07)).toFloat()})
            }
            if(finish)clock.finish()
            return blocks
        }
        val live=run(false)
        val final=run(true)
        assertTrue(live.size>=2)
        assertEquals(live,final.take(live.size))
        assertEquals(live.size+1,final.size)
    }
}
