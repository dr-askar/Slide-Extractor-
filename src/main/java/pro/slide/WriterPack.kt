package pro.slide

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.*
import java.security.MessageDigest
import java.util.concurrent.CancellationException

enum class WriterPack(val label:String,val fileName:String,val bytes:Long,val sha:String,
                     private val revision:String,val memoryRequired:Long){
    ORIGINAL("Qwen3 1.7B","Qwen3-1.7B-Q4_K_M.gguf",1_107_409_472L,
        "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897",
        "d7f544eead698dbd1f15126ef60b45a1e1933222",1_300_000_000L),
    NEWER("Qwen3.5 2B","Qwen3.5-2B-Q4_K_M.gguf",1_280_835_840L,
        "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223",
        "f6d5376be1edb4d416d56da11e5397a961aca8ae",1_650_000_000L);

    val url get()="https://huggingface.co/unsloth/"+fileName.substringBefore("-Q4_K_M")+
        "-GGUF/resolve/$revision/$fileName?download=true"
    val displaySize get()=if(this==ORIGINAL)"1.11 GB" else "1.28 GB"
    val copySpace get()=bytes+100_000_000L
    fun file(c:Context)=File(c.noBackupFilesDir,fileName)
    fun installed(c:Context)=file(c).length()==bytes
}

private fun Context.writerSettings()=getSharedPreferences("local-writer",Context.MODE_PRIVATE)
fun Context.selectWriter(pack:WriterPack){
    check(pack.installed(this))
    writerSettings().edit().putString("selected",pack.name).apply()
}
fun Context.activeWriter():WriterPack?{
    val chosen=writerSettings().getString("selected",null)
    return WriterPack.entries.firstOrNull{it.name==chosen && it.installed(this)}
       ?:WriterPack.entries.firstOrNull{it.installed(this)}
}
fun Context.hasWriter()=activeWriter()!=null

internal fun ByteArray.hex()=joinToString(""){it.toUByte().toString(16).padStart(2,'0')}

enum class ImportProblem { EMPTY, NOT_GGUF, SHORT, SIZE, DIGEST, SPACE, OPEN, COPY }
class PackError(val issue:ImportProblem,val expected:WriterPack,val actualBytes:Long=0,
    val actualSha:String="",val displayName:String=""):IOException(issue.name)

internal data class PackInfo(val name:String="",val size:Long?=null)
private fun info(c:Context,uri:Uri):PackInfo=runCatching{
    c.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use{cursor->
        if(!cursor.moveToFirst())return@use null
        val name=cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val length=cursor.getColumnIndex(OpenableColumns.SIZE)
        PackInfo(if(name<0)"" else cursor.getString(name).orEmpty().filterNot{it.isISOControl()}.take(96),
            if(length<0 || cursor.isNull(length))null else cursor.getLong(length).takeIf{it>0})
    }
}.getOrNull()?:PackInfo()

// The picker may return a pipe, a file with a different name, or incomplete
// metadata. Use actual bytes + SHA-256 as the only identity, never the name.
internal fun copyPack(input:InputStream,out:OutputStream,picked:WriterPack,metadata:PackInfo,
                      keep:()->Boolean,progress:(Int)->Unit):WriterPack{
    val packs=WriterPack.entries
    val likely=packs.firstOrNull{it.bytes==metadata.size}
       ?:packs.firstOrNull{metadata.name.startsWith(it.fileName.substringBefore(".gguf"),true)}
       ?:picked
    val maximum=packs.maxOf{it.bytes}
    val signature=byteArrayOf(71,71,85,70) // GGUF
    val hash=MessageDigest.getInstance("SHA-256")
    var written=0L
    var last=-1
    val buf=ByteArray(131072)
    fun failure(issue:ImportProblem,pack:WriterPack=likely,sha:String=""):Nothing{
        throw PackError(issue,pack,written,sha,metadata.name)
    }
    while(true){
        if(!keep())throw CancellationException("Import cancelled")
        val n=input.read(buf)
        if(n<0)break
        if(n==0)failure(ImportProblem.OPEN)
        val start=written
        written+=n
        if(written>maximum)failure(ImportProblem.SIZE)
        if(start<4)for(i in 0 until minOf(n,4-start.toInt())){
            if(buf[i]!=signature[start.toInt()+i])failure(ImportProblem.NOT_GGUF)
        }
        try{out.write(buf,0,n)}catch(_:IOException){failure(ImportProblem.COPY)}
        hash.update(buf,0,n)
        val percent=(written*100/likely.bytes).toInt().coerceAtMost(99)
        if(percent!=last){progress(percent);last=percent}
    }
    if(written==0L)failure(ImportProblem.EMPTY)
    val pack=packs.firstOrNull{it.bytes==written}
       ?:failure(if(written<likely.bytes)ImportProblem.SHORT else ImportProblem.SIZE)
    val actual=hash.digest().hex()
    if(actual!=pack.sha)failure(ImportProblem.DIGEST,pack,actual)
    return pack
}

@Synchronized
fun importWriter(c:Context,uri:Uri,picked:WriterPack,keep:()->Boolean,progress:(Int)->Unit):WriterPack{
    val meta=info(c,uri)
    val guessed=WriterPack.entries.firstOrNull{it.bytes==meta.size}?:picked
    val tmp=File(c.noBackupFilesDir,"writer.part")
    tmp.delete()
    val free=c.noBackupFilesDir.usableSpace
    if(free<guessed.copySpace)throw PackError(ImportProblem.SPACE,guessed,free)
    fun read(descriptor:Boolean):WriterPack{
       val source=try{
           if(descriptor)c.contentResolver.openFileDescriptor(uri,"r")?.let{ParcelFileDescriptor.AutoCloseInputStream(it)}
           else c.contentResolver.openInputStream(uri)
       }catch(_:Exception){null} ?:throw PackError(ImportProblem.OPEN,guessed,displayName=meta.name)
       source.use{input->
          return tmp.outputStream().buffered().use{output->
             copyPack(input,output,picked,meta,keep,progress)
          }
       }
    }
    try{
       val verified=try{read(false)}catch(e:IOException){
          // Re-open independently if Android truncated a complete document.
          // Do not retry corrupt or unsupported downloads or bypass integrity.
          if(e is PackError && e.issue!=ImportProblem.OPEN &&
              !(e.issue in setOf(ImportProblem.EMPTY,ImportProblem.SHORT) &&
                  meta.size==guessed.bytes))throw e
          if(!keep())throw CancellationException("Import cancelled")
          progress(0)
          read(true)
       }
       if(!keep())throw CancellationException("Import cancelled")
       if(tmp.length()!=verified.bytes || !tmp.renameTo(verified.file(c)))
           throw PackError(ImportProblem.COPY,verified,tmp.length())
       c.selectWriter(verified)
       progress(100)
       return verified
    }finally{tmp.delete()}
}
