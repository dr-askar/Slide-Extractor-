package pro.slide

import org.junit.Test
import org.junit.Assert.*

class InsetTest {
 private val s=Slide(id=1,project=1,time=0,path="")
 @Test fun continuousSpeech(){
   val r=s.copy(id=2,time=1000,repeatOf=1,hidden=true)
   val b=s.copy(id=3,time=2000)
   val back=r.copy(id=4,time=3000)
   assertEquals(listOf(listOf(s,r),listOf(b),listOf(back)),speechIntervals(listOf(s,r,b,back)))
 }
 @Test fun corner(){
   fun make(v:Int)=IntArray(N){i->
      val x=i%W;val y=i/W
      when{
        x<266 || y>=31->255
        x<280->if(x%2==0)60 else 110
        else->v
      }
   }
   val a=make(90); val b=make(140)
   val tile=speakerTile(a,b)!!
   assertTrue(sameBody(a,b,tile,"18 mm","18 mm"))
   assertFalse(sameBody(a,b,tile,"18 mm","16 mm"))
   assertNull(speakerTile(a,a))
   assertTrue(darkFrame(IntArray(N),null))
   assertFalse(darkFrame(a,tile))
 }
 @Test fun negativeShiftCannotSkipOverlap(){
   val a=IntArray(N){if(it%W in 50..90 && it/W in 60..90)0 else 255}
   val b=IntArray(N){if(it%W in 48..88 && it/W in 58..88 || it%W in 140..164 && it/W in 42..75)0 else 255}
   assertFalse(repeated(a,b,"",""))
 }
 @Test fun localReplay(){
   val file=java.io.File("../sample.bin")
   if(!file.exists())return
   file.inputStream().buffered().use{input->
     var last:IntArray?=null
     val groups=mutableListOf<Int>()
     val cache=RecentSlides()
     var count=0
     for(i in 1..204){
       val a=IntArray(N){input.read().also{check(it>=0)}}
       val tile=last?.let{speakerTile(it,a)}
       if(tile!=null)count++
       val match=cache.match(s.copy(id=i.toLong()),a)
       if(match==null)groups.add(i) else println("$i -> ${match.id}")
       last=a
     }
     assertTrue(groups.containsAll(listOf(9,12,30,52,58,60,123)))
     println("found $count tiles, retained ${groups.size} pages $groups")
   }
 }
}
