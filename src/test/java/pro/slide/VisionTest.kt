package pro.slide

import org.junit.Test
import org.junit.Assert.*

class VisionTest {
 private val paper=IntArray(N){245}
 private fun block(x:Int,y:Int,w:Int,h:Int)=paper.clone().apply{
    for(i in y until y+h) for(j in x until x+w)this[i*W+j]=10
 }
 @Test fun floatingCameraDoesNotAdvanceDarkSlide(){
   val deck=FloatingDeck()
   fun image(face:Int)=IntArray(N){i->
      val x=i%W;val y=i/W
      when{
         x in 250..313 && y in 26..59->face
         x in 66..253 && y in 20..153->26
         else->0
      }
   }
   val a=image(100);val b=image(196)
   assertTrue(compare(a,b).changed)
   val box=checkNotNull(deck.detect(a,1.67f))
   val one=deck.forGate(a,box)
   val two=deck.forGate(b,checkNotNull(deck.detect(b,1.67f)))
   assertFalse(compare(one,two,box).changed)
   for(y in 148..151)for(x in 8..108)two[y*W+x]=220
   assertFalse(compare(one,two,box).changed)
   for(y in 64..73)for(x in 170..178)two[y*W+x]=220
   assertTrue(compare(one,two,box).changed)
   assertNull(deck.detect(paper,1.67f))
   assertNull(FloatingDeck().detect(image(0),1.67f))
   assertEquals(196,b[30*W+255])
 }
 @Test fun captionCrossesQuarter(){
    val cc=CaptionBoundary()
    val a=paper.clone()
    for(y in 115..155)for(x in 50..270)a[y*W+x]=25
    for(y in listOf(120,121,122,123,136,137,138,139))for(x in 90..210 step 4)a[y*W+x]=245
    val b=a.clone()
    for(y in 120..123)for(x in 90..210)b[y*W+x]=if(x%3==0)245 else 25
    assertTrue(compare(a,b,Region(bottom=135)).changed)
    assertTrue(cc.read(a)<120)
    cc.accepted()
    val r=Region(bottom=cc.read(b))
    assertFalse(compare(a,b,r).changed)
    for(y in 54..61)for(x in 100..114)b[y*W+x]=0
    assertTrue(compare(a,b,r).changed)
    assertEquals(135,ccTop(paper))
    assertEquals(135,ccTop(block(90,115,40,9)))
 }
 @Test fun screen(){
   val a=IntArray(N){i->if(i%W in 42..276 && i/W in 24..160)230 else 25}
   val q=screenCorners(a)!!
   assertEquals(42f/W,q[0],.02f)
   assertEquals(160f/H,q[5],.03f)
   assertNull(screenCorners(paper))
 }
 @Test fun identical(){assertFalse(compare(paper,paper).changed)}
 @Test fun cursor(){assertFalse(compare(paper,block(30,40,3,3)).changed)}
 @Test fun mask(){
    val cam=block(285,161,31,18)
    assertTrue(compare(paper,cam).changed)
    assertFalse(compare(paper,cam,Region(mask=1L shl 63)).changed)
 }
 @Test fun detectMovingCorner(){
    val l=Layout()
    repeat(10){l.read(if(it%2==0)paper else block(285,161,31,18))}
    assertFalse(l.read(paper).active(310,170))
 }
 @Test fun debounce(){
    val g=Gate()
    val b=block(60,30,90,25)
    assertNull(g.offer(paper,0,Region()))
    assertNotNull(g.offer(paper,700,Region()))
    assertNull(g.offer(b,800,Region()))
    assertNull(g.offer(paper,900,Region()))
    assertNull(g.offer(b,1000,Region()))
    assertNotNull(g.offer(b,1750,Region()))
    assertNull(g.offer(b,2500,Region()))
 }
 @Test fun build(){
    val d=compare(paper,block(45,76,108,8))
    assertTrue(buildAllowed("Glaucoma care","Glaucoma care laser",d))
    assertFalse(buildAllowed("IOP 18 mmHg","IOP 28 mmHg now",d))
    assertFalse(buildAllowed("RNFL OCT","RNFL OCT",d))
 }
 @Test fun search(){assertEquals("العين",normalize("الْعَين"))}
 @Test fun youtube(){
   val id="abcdefgh_12"
   assertEquals(LectureLink(id,83000),youtubeLink("Lecture https://youtu.be/$id?si=abc&t=1m23s"))
   assertEquals(LectureLink(id),youtubeLink("https://m.youtube.com/watch?v=$id&list=abc"))
   assertEquals(LectureLink(id),youtubeLink("youtube.com/shorts/$id"))
   assertEquals(LectureLink(id),youtubeLink("https://www.youtube.com/live/$id"))
   assertNull(youtubeLink("https://notyoutube.com/watch?v=$id"))
   assertNull(youtubeLink("https://youtube.com.example.org/watch?v=$id"))
   assertNull(youtubeLink("https://youtube.com/watch?v=short"))
 }
 @Test fun screenshot(){
   val a=IntArray(N){i->if(i/W in 60..119)245 else 12}
   for(i in 65..85)a[i*W+146]=0
   val q=panel(a,9f/16f)
   assertEquals(q,panel(a,1f))
   assertEquals(60f/H,q[1],.015f)
   assertEquals(120f/H,q[5],.015f)
   assertEquals(full,panel(paper,1.77f))
 }
 @Test fun keySentences(){
   val source="IOP was 18 mmHg. The pressure was checked twice. IOP follow-up is important. Short break."
   val result=highlights(source,"IOP and pressure")
   assertTrue(result.lines().all{it in source})
   assertTrue(result.length<source.length)
   assertTrue(result.contains("IOP"))
 }
}
