package pro.slide
import org.junit.Assert.*
import org.junit.Test

class OutputTest {
 private val slide=Slide(id=1,project=1,time=0,path="",summary="excerpt",text="IOP 18")
 @Test fun explicitChoice(){
    val d=slide.copy(draft="IOP 18",sourceKey=slide.sourceId())
    assertTrue(d.studyCopy(true).contains("IOP 18"))
    assertFalse(d.studyCopy(false).contains("IOP 18"))
    assertFalse(d.copy(text="IOP 19").studyCopy(true).contains("IOP 18"))
    assertFalse(d.copy(draft="IOP 28").studyCopy(true).contains("28"))
    assertTrue(d.copy(approved=true).studyCopy(false).contains("IOP 18"))
 }
 @Test fun medicalVocabulary(){
    assertEquals("optic nerve gliomas",repairLine("optic herve gliomas","Optic Nerve Glioma"))
    assertEquals("optic herve",repairLine("optic herve","nerve"))
 }
 @Test fun mixed(){
    assertEquals("01:12 نيعلا RAPD 50%",pdfGlyphs("01:12 العين RAPD 50%"))
 }
 @Test fun sources(){
    assertTrue(uncertainPair("Clinical example in AML","كلام غير واضح"))
    assertFalse(comparableHeading("Monitoring\nIOP 18 mmHg","Monitoring\nIOP 19 mmHg"))
    assertFalse(comparableHeading("Monitoring\nOD","Monitoring\nOS"))
 }
 @Test fun replayIfAvailable(){
    val f=java.io.File("../study.bin")
    if(!f.isFile)return
    val cache=RecentSlides(true){s->
       val rgb=ByteArray(960*540*3)
       java.io.RandomAccessFile("../rgb.bin","r").use{it.seek((s.id-1)*rgb.size);it.readFully(rgb)}
       IntArray(960*540){i->((rgb[i*3].toInt() and 255) shl 16) or
          ((rgb[i*3+1].toInt() and 255) shl 8) or (rgb[i*3+2].toInt() and 255)}
    }
    val text=java.io.File("../study.tsv").readLines().map{it.split('\t')}.groupBy{it[0].toInt()}
    f.inputStream().buffered().use{input->
       for(i in 0 until 109){
          val a=IntArray(N){input.read().also{check(it>=0)}}
          val body=text[i].orEmpty().filterNot{it[1].toInt()>=266 && it[2].toInt()<34}.joinToString("\n"){it.last()}
          val owner=cache.match(slide.copy(id=i+1L,text=body),a)
          if(owner!=null)println("${i+1} -> ${owner.id}")
       }
    }
 }
}
