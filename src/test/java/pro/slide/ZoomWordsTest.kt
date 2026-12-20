package pro.slide
import org.junit.Assert.*
import org.junit.Test
class ZoomWordsTest {
 @Test fun panel(){
    val d=IntArray(240){if(it in 80..179)1200 else 320}
    val l=IntArray(240){if(it in 112..127)60 else 0}
    assertEquals(106..133,zoomWords(d,l,1280))
    assertNull(zoomWords(d,IntArray(240),1280))
    assertNull(zoomWords(d,l,400))
 }
}
