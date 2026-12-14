package pro.slide

import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream

private val files=mapOf(
 "small-encoder.int8.onnx" to (112442483L to "4cbe7b22fa9026b843b60a68640c747de05bafb1a11b57edc0e66c232d9f33a9"),
 "small-decoder.int8.onnx" to (262226114L to "acad50b5c782696e91b55914cc5ab4f756f1532f76e22aa6fc615f39fb69a8ee"),
 "small-tokens.txt" to (816730L to "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126")
)
fun Context.smallDir()=File(noBackupFilesDir,"whisper-small")
fun Context.smallInstalled()=files.all{(name,v)->File(smallDir(),name).length()==v.first}
fun Context.qualitySpeech()=smallInstalled() && getSharedPreferences("speech",0).getBoolean("quality",true)

@Synchronized
fun installPack(c:Context,uri:Uri,progress:(Int)->Unit){
 if(c.smallInstalled())return
 check(c.noBackupFilesDir.usableSpace>430_000_000L){"Free at least 430 MB"}
 val temp=File(c.noBackupFilesDir,"small.part")
 temp.deleteRecursively();check(temp.mkdirs())
 var written=0L
 try{
    ZipInputStream(requireNotNull(c.contentResolver.openInputStream(uri)).buffered()).use{zip->
       val todo=files.toMutableMap()
       val buf=ByteArray(65536)
       var entries=0
       while(todo.isNotEmpty()){
          val item=checkNotNull(zip.nextEntry){"Incomplete Whisper Small pack"}
          require(++entries<=4)
          if(item.name=="Whisper-LICENSE"){
             var n=0
             while(true){val k=zip.read(buf);if(k<0)break;n+=k;require(n<=4096)}
             continue
          }
          val (length,hash)=requireNotNull(todo.remove(item.name)){"Select Whisper-Small-Offline.zip"}
          val digest=MessageDigest.getInstance("SHA-256")
          var count=0L
          File(temp,item.name).outputStream().use{output->
             while(true){
                val n=zip.read(buf)
                if(n<0)break
                count+=n;require(count<=length)
                digest.update(buf,0,n);output.write(buf,0,n)
                written+=n
                progress((written*100/375485327).toInt())
             }
          }
          check(count==length && digest.digest().joinToString(""){it.toUByte().toString(16).padStart(2,'0')}==hash){"Pack checksum failed"}
       }
    }
    if(c.smallDir().exists())c.smallDir().deleteRecursively()
    check(temp.renameTo(c.smallDir()))
 }finally{temp.deleteRecursively()}
}
