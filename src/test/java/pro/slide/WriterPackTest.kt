package pro.slide

import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.util.concurrent.CancellationException

class WriterPackTest {
   private val original=WriterPack.ORIGINAL
   private val newer=WriterPack.NEWER

   @Test fun exactByteCountAndRevision(){
       assertEquals(1107409472L,original.bytes)
       assertEquals(1280835840L,newer.bytes)
       for(pack in WriterPack.entries){
          assertTrue(pack.sha.matches(Regex("[a-f0-9]{64}")))
          assertTrue(pack.url.startsWith("https://huggingface.co/unsloth/"))
          assertTrue(pack.url.endsWith("/"+pack.fileName+"?download=true"))
       }
   }

   private fun problem(text:String,meta:PackInfo=PackInfo()):PackError=
     assertThrows(PackError::class.java){
        copyPack(text.byteInputStream(),ByteArrayOutputStream(),original,meta,{true}){}
     }
   @Test fun badHeadersAndEmptyFiles(){
       assertEquals(ImportProblem.EMPTY,problem("").issue)
       for(content in listOf("PK_zip","<html>","version https://git-lfs.github.com/spec/v1","%PDF")){
          assertEquals(ImportProblem.NOT_GGUF,problem(content).issue)
       }
   }
   @Test fun exactReadCountOverridesRoundedOrClaimedSize(){
       val f=problem("GGUFabcdef",PackInfo("Qwen3-1.7B-Q4_K_M.gguf",original.bytes))
       assertEquals(10L,f.actualBytes)
       assertEquals(ImportProblem.SHORT,f.issue)
       assertEquals(original,f.expected)
       val d=problem("GGUF",PackInfo("Qwen3.5-2B-Q4_K_M (1).gguf"))
       assertEquals(newer,d.expected)
       assertEquals(4L,d.actualBytes)
   }
   @Test fun fragmentedStreamsAndCancellation(){
       val data="GGUFdata".toByteArray()
       val source=object:ByteArrayInputStream(data){
          override fun read(b:ByteArray,off:Int,len:Int)=super.read(b,off,1)
       }
       val target=ByteArrayOutputStream()
       val failed=assertThrows(PackError::class.java){
          copyPack(source,target,newer,PackInfo(),{true}){}
       }
       assertEquals(ImportProblem.SHORT,failed.issue)
       assertArrayEquals(data,target.toByteArray())
       assertThrows(CancellationException::class.java){
          copyPack(data.inputStream(),ByteArrayOutputStream(),original,PackInfo(),{false}){}
       }
   }
}
