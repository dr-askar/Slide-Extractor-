package pro.slide

import org.junit.Assert.*
import org.junit.Test

class ZoomShareTest {
    private fun frame(top:Int,face:Int)=IntArray(N){i->
        val x=i%W
        val y=i/W
        when {
            x in 251..313 && y in 7..57 -> face
            x !in 35..283 -> 0
            y in top..161 -> 36
            else -> 232
        }
    }
    @Test fun changingSpeakerAndSubtitleHeight(){
        val a=frame(132,170)
        val b=frame(124,34)
        val cc=CaptionBoundary()
        cc.read(a)
        cc.accepted()
        val r=checkNotNull(zoomShare(b,2.16f)).copy(bottom=cc.read(b))
        assertTrue(r.zoomTile)
        assertFalse(compare(a,b,r).changed)
        for(y in 103..122)b.fill(24,y*W+75,y*W+215)
        assertFalse(compare(a,b,r).changed)
        for(y in 70..84)b.fill(40,y*W+115,y*W+167)
        assertTrue(compare(a,b,r).changed)
        assertNull(zoomShare(a,0.46f))
        assertNull(zoomShare(IntArray(N){190},2.16f))
    }
}
