package pro.slide

import org.junit.Assert.*
import org.junit.Test
import java.nio.*
import kotlin.math.sin

class CloudSpeechTest {
    @Test fun routePolicy(){
        val r=GroqRoute(3)
        assertFalse(r.advance("quota",3,false))
        assertFalse(r.advance("429",3,false))
        assertFalse(r.advance("network",0,false))
        assertFalse(r.advance("network",3,true))
        assertFalse(r.advance("400",3,false))
        assertEquals(0,r.index)
        assertTrue(r.advance("401",0,false))
        assertEquals(1,r.index)
        assertTrue(r.advance("network",1,false))
        assertEquals(2,r.index)
        assertFalse(r.advance("403",0,false))
        assertFalse(GroqRoute(1).advance("401",0,false))
        assertTrue(GroqRoute(2).advance("503",1,false))
        assertTrue(audioSlots(true).intersect(audioSlots(false).toSet()).isEmpty())
    }
    @Test fun nextKeyAfterSharedWait(){
        val r=GroqRoute(3)
        assertTrue(r.afterLimit())
        assertEquals(1,r.index)
        assertTrue(r.afterLimit())
        assertFalse(r.afterLimit())
        assertEquals(2,r.index)
        assertFalse(GroqRoute(1).afterLimit())
    }
    @Test fun waitPolicy(){
        val now=10000000000L
        assertEquals(5000L,quotaDelay(List(9){Debit(now-55000,12)},now,10,false))
        assertEquals(-1L,quotaDelay(List(96){Debit(now-3600001,12)},now,10,false))
        assertEquals(0L,quotaDelay(emptyList(),now,25,false))
        assertEquals(2500L,retryDelay("2.5",0))
        assertEquals(-1L,retryDelay("3600",0))
        assertEquals(4000L,retryDelay(null,1))
    }
    @Test fun rollingLimits(){
        val now=10000000000L
        assertTrue(quotaOk(emptyList(),now,25,false))
        assertFalse(quotaOk(List(9){Debit(now,12)},now,10,false))
        assertTrue(quotaOk(List(9){Debit(now-60000,12)},now,10,false))
        assertFalse(quotaOk(List(96){Debit(now-3600001,12)},now,10,false))
        assertFalse(quotaOk(List(69){Debit(now-60001,25)},now,16,false))
        assertTrue(quotaOk(List(69){Debit(now-60001,25)},now,15,false))
        assertTrue(quotaOk(List(96){Debit(now-86400000,25)},now,25,false))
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
