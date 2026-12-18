package pro.slide

import org.junit.Assert.*
import org.junit.Test

class ProbeSampleTest {
    private fun tone(n:Int)=FloatArray(n){if(it%32<16).1f else -.1f}
    @Test fun skipSilenceAndStop(){
        val s=ProbeSample()
        s.feed(FloatArray(239999))
        s.feed(floatArrayOf(0f)+tone(240050))
        assertFalse(s.needsInput())
        assertArrayEquals(tone(240000),s.finish(),0f)
    }
    @Test fun shortAndSilent(){
        val s=ProbeSample()
        s.feed(FloatArray(960000))
        assertFalse(s.needsInput())
        assertNull(s.finish())
        val t=ProbeSample()
        t.feed(tone(16000))
        assertNull(t.finish())
        t.feed(tone(48000))
        assertEquals(64000,t.finish()?.size)
    }
    @Test fun onlyComparablePairs(){
        val row=MutableList(24){"0"}
        row[5]="2";row[13]="returned";row[15]="15000";row[16]="8000";row[18]="24000"
        assertNull(probeRatio(row))
        row[17]="15000"
        assertEquals(3.0,probeRatio(row)!!,0.001)
        row[13]="paused"
        assertNull(probeRatio(row))
        assertNull(probeRatio(emptyList()))
    }
}
