package pro.slide
import org.junit.Test
import org.junit.Assume.assumeTrue
import java.io.File
import java.io.DataInputStream

class ReplayTest {
 @Test fun exportedFrames(){
   val dir=System.getenv("SLIDE_REPLAY")
   assumeTrue(dir!=null)
   val lines=File(dir,"ocr.txt").readLines()
   var prior:IntArray?=null
   val layout=Layout(webinar=true);var auto=0;var full=0;var roi=0;var rejected=0
   DataInputStream(File(dir,"sample.bin").inputStream().buffered()).use{input->
      val bytes=ByteArray(N)
      lines.forEachIndexed{i,line->
         input.readFully(bytes)
         val current=IntArray(N){bytes[it].toInt() and 255}
         val r=layout.read(current)
         prior?.let{a->
            if(compare(a,current,r).changed)auto++
            if(compare(a,current).changed)full++
            if(compare(a,current,Region(right=232)).changed)roi++
            else if(!repeated(a,a,lines[i-1],line))rejected++
         }
         prior=current
      }
      check(input.read()==-1)
   }
   println("pairs=${lines.size-1} auto=$auto full=$full roi=$roi unchangedRejectedWithIdenticalPixels=$rejected")
 }
}
