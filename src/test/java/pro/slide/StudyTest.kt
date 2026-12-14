package pro.slide

import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*

class StudyTest {
 private fun page(dx:Int=0)=IntArray(N){i->
    if(i%W-dx in 40..236 && i/W in 30..90 && i/W%13<3)30 else 235
 }
 private val slide=Slide(id=1,project=1,time=0,path="unused",text="Retina OCT")
 @Test fun smallPointerAndCameraShift(){
   val a=page()
   val b=page(1)
   for(y in 107..112)for(x in 152..158)b[y*W+x]=5
   assertTrue(repeated(a,b,"Retina OCT","Retina OCT"))
   assertTrue(repeated(a,page(-2),"Retina OCT","Retina OCT"))
 }
 @Test fun neverMergeChangedClinicalTerms(){
   for((first,second) in listOf("IOP 18" to "IOP 19","−1.0" to "+1.0",
      "OD" to "OS","ضغط ١٥" to "ضغط ١٨","left" to "right","nicht" to "ok")){
        assertFalse(repeated(page(),page(),first,second))
   }
 }
 @Test fun differentImageWithSameHeading(){
    val b=page()
    for(y in 110..135)for(x in 30..55)b[y*W+x]=85
    assertFalse(repeated(page(),b,"Retina OCT","Retina OCT"))
 }
 @Test fun returnToAnEarlierSlide(){
    val cache=RecentSlides()
    assertNull(cache.match(slide,page()))
    assertNull(cache.match(slide.copy(id=2),IntArray(N){38}))
    assertEquals(1L,cache.match(slide.copy(id=3),page(1))?.id)
    val repeat=slide.copy(id=3,repeatOf=1,hidden=true,time=63000,transcript="Explanation")
    val all=listOf(slide,repeat)
    assertTrue(slide.withRepeats(all).transcript.contains("00:01:03"))
    assertTrue(slide.withRepeats(all).transcript.contains("Explanation"))
    assertTrue(slide.withRepeats(listOf(repeat.copy(hidden=false))).transcript.isBlank())
 }
 @Test fun ignoreTopToolbar(){
    val a=page()
    val b=a.copyOf()
    for(i in 0 until 8*W)b[i]=40
    assertTrue(compare(a,b).changed)
    assertFalse(compare(a,b,Region(top=10)).changed)
 }
 @Test fun zoomBilingual(){
   val s="\uFEFFWEBVTT\r\n\r\n1\r\n00:00:01.100 --> 00:00:03.900\r\n<v A>العين</v> &amp; OCT\r\n\r\n00:07.000 --> 00:12.000 align:start\r\nDr: Hello"
   val c=captions(s)
   assertEquals(2,c.size)
   val out=alignCaptions(listOf(slide,slide.copy(id=2,time=7000)),15000,c)
   assertEquals("العين & OCT",out[0].transcript)
   assertEquals("Dr: Hello",out[1].summary)
   assertTrue(out.all{it.spoken})
   assertThrows(IllegalArgumentException::class.java){alignCaptions(listOf(slide),900,c)}
 }
 @Test fun stayMaskedUntilLayoutSwitch(){
    val l=Layout()
    val a=page()
    val b=page().apply{for(y in 160..175)for(x in 283..315)this[y*W+x]=0}
    repeat(8){l.read(if(it%2==0)a else b)}
    repeat(12){assertFalse(l.read(b).active(310,170))}
    assertTrue(l.read(IntArray(N){0}).active(310,170))
 }
 @Test fun buildsKeepTheirAudio(){
    val list=listOf(slide,slide.copy(id=2,time=40000),slide.copy(id=3,time=70000))
    val builds=listOf(15000L,23000L,50000L)
    assertEquals(listOf(0L,15000L,50000L),chapterStarts(list,builds))
    val result=alignCaptions(list,78000,listOf(Caption(16000,22000,"Topic")),builds)
    assertEquals("Topic",result[1].transcript)
    assertEquals(40000L,result[1].time)
 }
 @Test fun srt(){
   val s="1\n01:13:46,350 --> 01:13:49,200\nHello\nworld"
   assertEquals(Caption(4426350,4429200,"Hello world"),captions(s).single())
   assertThrows(IllegalArgumentException::class.java){captions("WEBVTT\n\nBad")}
 }
 @Test fun splitInQuietGap(){
   val lengths=mutableListOf<Int>()
   val parser=PauseChunks{v,overlap->assertFalse(overlap);lengths+=v.size}
   val input=FloatArray(16000*31){if(it in 16000*18..16000*19)0f else .05f}
   parser.add(input)
   parser.finish()
   assertEquals(2,lengths.size)
   assertTrue(lengths.first() in 18*16000..19*16000)
   assertEquals(input.size,lengths.sum())
 }
 @Test fun silentFramesAndForcedSplit(){
   val lengths=mutableListOf<Int>()
   val parser=PauseChunks{v,overlap->lengths+=v.size-(if(overlap)17600 else 0)}
   parser.add(FloatArray(16000*32));parser.finish()
   assertTrue(lengths.isEmpty())
   parser.add(FloatArray(16000*32){.02f});parser.finish()
   assertEquals(16000*32,lengths.sum())
   assertEquals("Study the retina in detail",joinSpeech("Study the retina","the retina in detail",true))
   assertEquals("تشريح العين مهم",joinSpeech("تشريح العين","العين مهم",true))
 }
 @Test fun filterAndDuration(){
   fun signal(hz:Int):FloatArray{
      val r=VoiceResampler(48000)
      return r.convert(FloatArray(48000){sin(2*PI*hz*it/48000).toFloat()})
   }
   assertTrue(signal(1000).sumOf{abs(it.toDouble())}>9500)
   assertTrue(signal(14000).sumOf{abs(it.toDouble())}<500)
   val r=VoiceResampler(44100)
   assertEquals(16000,(1..100).sumOf{r.convert(FloatArray(441)).size})
 }
}
