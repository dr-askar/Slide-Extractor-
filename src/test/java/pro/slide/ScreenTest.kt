package pro.slide

import org.junit.Test
import org.junit.Assert.*

class ScreenTest {
 private val p=Project(uri=SCREEN_URI,title="Lecture",duration=0)
 @Test fun noYouTubeLinkRequired(){
    assertTrue(p.screen)
    assertTrue(p.live)
    assertNull(p.playbackPackage)
    assertNull(p.copy(voice="en").playbackPackage)
    assertEquals("org.example.player",p.copy(voice="de",source="org.example.player").playbackPackage)
    assertNull(p.copy(voice="de",source="org.example.player",soundUri="content://recording").playbackPackage)
    val yt=p.copy(uri="https://www.youtube.com/watch?v=abcdefgh_12",voice="en")
    assertTrue(yt.live)
    assertFalse(yt.screen)
    assertEquals(YOUTUBE_PACKAGE,yt.playbackPackage)
    assertFalse(p.copy(uri="content://storage/1").live)
 }
 @Test fun windowSize(){
    assertEquals(ShareSize(1920,1080),captureSize(3840,2160))
    assertEquals(ShareSize(1080,1920),captureSize(2160,3840))
    assertEquals(ShareSize(860,640),captureSize(861,641))
    val square=captureSize(1920,1920)
    assertTrue(square.w*square.h<=2_100_000)
    assertEquals(square.w,square.h)
 }
 @Test fun projectionOfStillSlide(){
    val static=IntArray(N){245}
    val g=Gate()
    assertNull(g.offer(static,0,Region()))
    assertNotNull(g.offer(static,720,Region()))
    assertNull(g.offer(static,15000,Region()))
 }
 @Test fun subtitleRegionDoesNotTriggerSlides(){
    val screen=IntArray(N){245}
    val cc=screen.clone()
    for(y in 150..166)for(x in 30..200)cc[y*W+x]=10
    assertTrue(compare(screen,cc).changed)
    assertFalse(compare(screen,cc,captionRegion(Region())).changed)
    for(y in 40..56)for(x in 30..200)cc[y*W+x]=10
    assertTrue(compare(screen,cc,captionRegion(Region())).changed)
 }
 @Test fun subtitleRoll(){
    assertEquals("next sentence",newCaption("first line\nsecond line","second line\nnext sentence"))
    assertEquals("",newCaption("فحص الشبكية","فَحْص الشَّبَكِيَّة"))
    assertEquals("العين اليمنى",newCaption("فحص الشبكية","فحص الشبكية العين اليمنى"))
    assertEquals("",newCaption("Complete","Complete!"))
 }
 @Test fun offsets(){
    assertEquals(0L,parseOffset(""))
    assertEquals(3723000L,parseOffset("01:02:03"))
    assertEquals(750000L,parseOffset("١٢:٣٠"))
    assertNull(parseOffset("17:78"))
    assertNull(parseOffset("invalid"))
    val excerpt=timedExcerpt(listOf(Caption(400,2000,"x"),Caption(10000,16000,"a"),
      Caption(18000,23000,"b"),Caption(32000,35000,"z")),12000,9000)
    assertEquals(listOf(Caption(0,4000,"a"),Caption(6000,9000,"b")),excerpt)
    assertThrows(IllegalArgumentException::class.java){timedExcerpt(excerpt,30000,5000)}
 }
 @Test fun silentPlayback(){
   assertFalse(audiblePcm(ByteArray(4096),4096))
   val pcm=ByteArray(4096){if(it%2==0)0 else -2}
   assertTrue(audiblePcm(pcm,4096))
   assertFalse(audiblePcm(pcm,12))
 }
}
