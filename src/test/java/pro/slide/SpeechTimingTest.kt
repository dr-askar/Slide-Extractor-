package pro.slide
import org.junit.Assert.*
import org.junit.Test

class SpeechTimingTest {
 @Test fun rates(){
    assertEquals(120L,secondsPerMinute(listOf("30000","60000"),0))
    assertNull(secondsPerMinute(listOf("0","0"),0))
    assertNull(secondsPerMinute(emptyList(),15))
 }
 @Test fun splitWithoutDoubleCounting(){
    val t=SpeechTiming()
    t.add(0,0,false,16000,600,1)
    t.add(1,1,false,32000,4000,1)
    t.add(2,2,false,8000,900,1)
    t.add(1,0,true,1600,200,1)
    t.add(0,0,true,3200,500,1)
    assertEquals(listOf<Long>(1,1000,600,2000,4000,500,900,300,700,0),t.fields(-1))
    assertEquals(SpeechTiming.columns.split(",").size,t.fields(0).size)
 }
}
