package pro.slide

import org.junit.Assert.*
import org.junit.Test

class AudioQueueTest {
    private fun input(i:Int)=AudioWindow(i*10L,i*10L+10,floatArrayOf(i.toFloat()),false)
    @Test fun orderAndFinalWindow(){
        val got=mutableListOf<Long>()
        aheadAudio({true},{_,emit->repeat(80){emit(input(it))}}){got+=it.start}
        assertEquals(List(80){it*10L},got)
    }
    @Test(timeout=3000) fun pauseAndErrors(){
        var n=0
        aheadAudio({n==0},{ok,emit->while(ok())emit(input(1))}){n++}
        assertEquals(1,n)
        val failed=runCatching{aheadAudio({true},{_,_->error("media")}){}}
        assertEquals("media",failed.exceptionOrNull()?.message)
        val failedConsumer=runCatching{aheadAudio({true},{ok,emit->while(ok())emit(input(1))}){error("model")}}
        assertEquals("model",failedConsumer.exceptionOrNull()?.message)
    }
}
