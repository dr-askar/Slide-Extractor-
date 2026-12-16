package pro.slide

import org.junit.Assert.*
import org.junit.Test

class RuntimePolicyTest {
 @Test fun replay(){
    assertTrue(canReplay(null,false))
    assertTrue(canReplay("speech",false))
    assertTrue(canReplay("read",false))
    assertFalse(canReplay(null,true))
    for(action in listOf("rewrite","pause","export","captions"))assertFalse(canReplay(action,false))
 }
 @Test fun scheduling(){
    assertEquals(5000L,decodeWaitUs(0))
    assertEquals(0L,decodeWaitUs(1))
    assertEquals(0L,decodeWaitUs(6))
    assertEquals(500L,sampleDelay(false,false))
    assertEquals(900L,sampleDelay(false,true))
    assertEquals(sampleDelay(true,false),sampleDelay(true,true))
 }
 @Test fun transitions(){
    for(quick in listOf(false,true)){
       val gate=Gate()
       val detected=mutableListOf<Long>()
       var time=0L
       while(time<9000){
          val state=(time/3000).toInt()
          val image=IntArray(N){i->if(i/W in 30..70 && i%W in (20+70*state)..(65+70*state))10 else 240}
          if(gate.offer(image,time,Region())!=null)detected.add(gate.startedAt)
          time+=sampleDelay(gate.probing,quick)
       }
       assertEquals(listOf(0L,1L,2L),detected.map{it/3000})
    }
 }
 @Test fun ocr(){
   val text="Optic nerve glioma and visual field"
   assertTrue(canSkipEnhancement(true,false,92,text))
   assertFalse(canSkipEnhancement(false,false,92,text))
   assertFalse(canSkipEnhancement(true,true,92,text))
   assertFalse(canSkipEnhancement(true,false,45,text))
   assertFalse(canSkipEnhancement(true,false,92,"IOP 18"))
   assertFalse(canSkipEnhancement(true,false,92,"the words have all been joinedtogetherwithoutspaces"))
 }
}
