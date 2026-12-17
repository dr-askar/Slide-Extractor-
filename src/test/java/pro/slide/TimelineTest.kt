package pro.slide
import org.junit.Assert.*
import org.junit.Test

class TimelineTest {
 @Test fun noPromptInUnreviewedPdf(){
   val s=Slide(project=1,time=0,path="",text="Dr. Example")
   val value=s.copy(draft="Only the rewrite, in the source language /no_think",sourceKey=s.sourceId())
   assertFalse(value.studyCopy(true).contains("no_think"))
 }
 @Test fun fastCuts(){
    val starts=(0L until 60000 step 5000).toList()
    val sizes=mutableListOf<Int>()
    var count=0
    val chunks=AcousticTimeline{_,_,samples,_->count++;sizes.add(samples.size)}
    repeat(600){index->
       val data=FloatArray(1600){.05f}
       chunks.add(index*100L,data)
    }
    chunks.finish()
    assertEquals(3,count)
    assertEquals(12,starts.size)
    assertEquals(400000,sizes.first())
 }

 private fun slice(start:Long,end:Long,text:String,overlap:Boolean=false)=
    SpeechSlice(1,0,start,end,text,overlap,"base","de")
 @Test fun alignOnce(){
    val clips=listOf(slice(0,10000,"First point. Last point."),slice(9000,14000,"Last point. More detail.",true))
    val lines=alignSpeech(listOf(0L,4800L,9800L),clips,"en")
    assertEquals(listOf("First point.","Last point.","More detail."),lines)
 }
 @Test fun languageAndArtifacts(){
    val x=slice(0,5000,"Das ist ein langer Vortrag.")
    assertNull(dominantSpeech(listOf(x,x)))
    assertEquals("de",dominantSpeech(listOf(x,x,x)))
    assertEquals("",cleanAudio("[BLANK_AUDIO]"))
    assertTrue(suspicious("Моги","de"))
    assertTrue(suspicious("نتازو","de"))
    assertFalse(suspicious("فحص OCT و RAPD","ar"))
    assertTrue(suspicious("أطباء أطباء أطباء أطباء","ar"))
    assertTrue(alignSpeech(listOf(0L),listOf(x.copy(raw="نتازو")),"de").single().startsWith("⚠"))
 }
 @Test fun silentAndGap(){
    val windows=mutableListOf<Pair<Long,Long>>()
    val audio=AcousticTimeline(1.5){a,b,_,_->windows.add(a to b)}
    audio.add(6000,FloatArray(16000){.1f})
    audio.add(9000,FloatArray(16000){.1f})
    audio.finish()
    assertEquals(listOf(6000L to 7500L,9000L to 10500L),windows)
 }
 @Test fun detachedPanelProtectsChanges(){
    val frame=IntArray(N){i->when{
       i%W in 236..315 && i/W in 30..75->60
       i%W<210 && i/W in 30..140->150
       else->255
    }}
    val changed=frame.clone()
    for(y in 34..62)for(x in 244..267)changed[y*W+x]=170
    assertNotNull(sideMotion(frame,changed))
    changed[75*W+123]=0
    assertNull(sideMotion(frame,changed))
    assertNull(detached(IntArray(N){255}))
    assertFalse(repeated(frame,frame,"OD - 18","OD 18"))
 }
}
