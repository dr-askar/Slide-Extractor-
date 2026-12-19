package pro.slide

import android.content.*
import java.io.*
import java.net.URL
import java.nio.*
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import kotlinx.serialization.json.*

internal const val GROQ="Groq Audio"
internal data class AudioChoice(val mode:Int=0,val keyId:String="",val during:Boolean=false,val allowLocal:Boolean=false,val backups:Boolean=false):java.io.Serializable{
    fun attach(i:Intent):Intent=i.putExtra("audioMode",mode).putExtra("groqId",keyId).putExtra("during",during).putExtra("allowLocal",allowLocal).putExtra("audioBackups",backups)
}
internal data class Debit(val at:Long,val seconds:Int)
internal fun quotaOk(history:List<Debit>,now:Long,seconds:Int,paid:Boolean):Boolean{
    if(seconds !in 10..25)return false
    val day=history.filter{now-it.at<86400000L}
    val hour=day.filter{now-it.at<3600000L}
    if(paid)return history.filter{now-it.at<30L*86400000}.sumOf{it.seconds}+seconds<=172800
    return day.size<96 && hour.count{now-it.at<60000}<9 &&
        hour.sumOf{it.seconds}+seconds<=1740 && day.sumOf{it.seconds}+seconds<=6960
}

internal fun quotaDelay(history:List<Debit>,now:Long,seconds:Int,paid:Boolean):Long{
    if(quotaOk(history,now,seconds,paid))return 0L
    if(paid)return -1L
    // Find the earliest expiry in the next 90 seconds, including hourly rollover.
    val times=history.flatMap{d->listOf(60000L,3600000L,86400000L).map{it-(now-d.at)}}
    return times.filter{it in 1L..90000L}.distinct().sorted().firstOrNull{
        quotaOk(history,now+it,seconds,false)
    }?:-1L
}
internal fun retryDelay(header:String?,attempt:Int):Long{
    val seconds=header?.trim()?.toDoubleOrNull()?:return 2000L shl attempt.coerceIn(0,4)
    if(!seconds.isFinite() || seconds>90 || seconds<0)return -1L
    return kotlin.math.ceil(seconds*1000).toLong().coerceAtLeast(1000L)
}

// Charge locally before writing any network bytes, including uncertain failures.
// Never assume a key belongs to a free organization or upgrade the selected tier.
@Synchronized private fun reserve(c:Context,seconds:Int,paid:Boolean):Long{
    val prefs=c.getSharedPreferences("audio-usage",0)
    val now=System.currentTimeMillis()
    val key=if(paid)"paid" else "free"
    val entries=prefs.getString(key,"").orEmpty().split(';').filter{it.isNotBlank()}.map{
        Debit(it.substringBefore(':').toLong(),it.substringAfter(':').toInt())
    }.filter{now-it.at<(if(paid)30L else 1L)*86400000L}
    val delay=quotaDelay(entries,now,seconds,paid)
    if(delay!=0L)return delay
    check(prefs.edit().putString(key,(entries+Debit(now,seconds)).joinToString(";"){"${it.at}:${it.seconds}"}).commit()){"Quota storage"}
    return 0L
}
internal fun waveHeader(size:Int):ByteArray=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply{
    put("RIFF".toByteArray());putInt(36+size);put("WAVEfmt ".toByteArray())
    putInt(16);putShort(1);putShort(1);putInt(16000);putInt(32000);putShort(2);putShort(16)
    put("data".toByteArray());putInt(size)
}.array()
internal fun groqBody(boundary:String,samples:FloatArray,language:String):ByteArray{
    require(samples.size in 1..400000)
    val out=ByteArrayOutputStream()
    fun line(s:String){out.write((s+"\r\n").toByteArray())}
    fun field(name:String,value:String){
        line("--$boundary");line("Content-Disposition: form-data; name=\"$name\"");line("");line(value)
    }
    field("model","whisper-large-v3-turbo")
    field("response_format","json")
    if(language in setOf("ar","en","de","tr","es","fr"))field("language",language)
    line("--$boundary");line("Content-Disposition: form-data; name=\"file\"; filename=\"clip.wav\"")
    line("Content-Type: audio/wav");line("")
    out.write(waveHeader(samples.size*2))
    val buf=ByteBuffer.allocate(samples.size*2).order(ByteOrder.LITTLE_ENDIAN)
    for(v in samples)buf.putShort((v.coerceIn(-1f,1f)*32767).toInt().toShort())
    out.write(buf.array());line("");line("--$boundary--")
    return out.toByteArray()
}
internal fun groqText(body:String):String{
    val text=Json.parseToJsonElement(body).jsonObject["text"] as? JsonPrimitive
    require(text!=null && text.isString)
    return text.content.trim()
}

internal fun audioSlots(paid:Boolean):List<String>{
    val tier=if(paid)"Paid" else "Free"
    return listOf(tier,"$tier 2","$tier 3")
}
internal class GroqRoute(private val size:Int){
    var index=0
        private set
    // Only advance after the shared cooldown and a successful quota reservation.
    fun afterLimit():Boolean{
        if(index+1>=size)return false
        index++
        return true
    }
    fun advance(reason:String,attempt:Int,paid:Boolean):Boolean{
        if(index+1>=size)return false
        val rejected=reason=="401" || reason=="403"
        val temporary=reason=="network" || reason.toIntOrNull() in 500..599
        if(!rejected && !(temporary && attempt>=1 && !paid))return false
        index++
        return true
    }
}
internal class CloudSpeech private constructor(private val c:Context,private val keys:List<Credential>,
    private val paid:Boolean,val during:Boolean,val allowLocal:Boolean){
    private val route=GroqRoute(keys.size)
    val switches get()=route.index
    val slot get()=audioSlots(paid).indexOf(keys[route.index].name)+1
    var sent=0
    var fallback=""
    var local=0
    var waits=0
    var lastReason=""
    fun summary()="Groq #$slot ✓ $sent · محلي / Local $local"+if(fallback.isBlank())"" else " · $fallback"
    private var blocked=false
    companion object{
        fun open(c:Context,i:Intent?):CloudSpeech?{
            if(!BuildConfig.ASSISTED || i==null)return null
            val mode=i.getIntExtra("audioMode",0)
            if(mode !in 1..2)return null
            val id=i.getStringExtra("groqId")
            val slots=audioSlots(mode==2)
            val stored=runCatching{Vault.list(c).filter{it.kind==GROQ && it.name in slots}}.getOrNull()?:return null
            val primary=stored.singleOrNull{it.id==id}
            val keys=if(i.getBooleanExtra("audioBackups",false)){
                (listOfNotNull(primary)+stored.sortedBy{slots.indexOf(it.name)}).distinctBy{it.secret}
            }else listOfNotNull(primary)
            if(keys.isEmpty())return null
            return CloudSpeech(c,keys,mode==2,i.getBooleanExtra("during",false),i.getBooleanExtra("allowLocal",false))
        }
    }
    fun transcribe(samples:FloatArray,language:String,active:()->Boolean,progress:(String)->Unit):String?{
        if(blocked)return null
        val seconds=maxOf(10,(samples.size+15999)/16000)
        val boundary="sx"+UUID.randomUUID()
        val body=groqBody(boundary,samples,language)
        var attempt=0
        var pendingLimit=false
        fun fail(reason:String):String?{
            lastReason=reason
            fallback=when(reason){
                "quota","429"->"حصة Groq · أعد المحاولة لاحقاً"
                "401","403"->"Groq · تحقق من المفتاح"
                "network"->"Groq · تحقق من الاتصال"
                else->"Groq · $reason"
            }
            blocked=true
            return null
        }
        while(active()){
            var delay=reserve(c,seconds,paid)
            var reason="quota"
            if(delay==0L)try{
            if(pendingLimit){
                if(route.afterLimit())progress("Groq · مفتاح احتياطي / Backup #$slot")
                pendingLimit=false
            }
            val conn=URL("https://api.groq.com/openai/v1/audio/transcriptions").openConnection() as HttpsURLConnection
            try{
                conn.instanceFollowRedirects=false
                conn.connectTimeout=8000;conn.readTimeout=16000
                conn.requestMethod="POST";conn.doOutput=true
                conn.setRequestProperty("Authorization","Bearer ${keys[route.index].secret}")
                conn.setRequestProperty("Content-Type","multipart/form-data; boundary=$boundary")
                conn.setFixedLengthStreamingMode(body.size)
                conn.outputStream.use{it.write(body)}
                val code=conn.responseCode
                if(code==200){
                    val result=try{groqText(conn.inputStream.bufferedReader().use{it.readText()})}
                        catch(_:IllegalArgumentException){return fail("response")}
                    sent++
                    return result
                }
                reason=code.toString()
                val retry=conn.getHeaderField("Retry-After")
                if((retry==null || code==401 || code==403) && route.advance(reason,attempt,paid)){
                    lastReason=reason
                    progress("Groq · مفتاح احتياطي / Backup #$slot")
                    attempt=0
                    continue
                }
                if(code!=429 && code !in 500..599)return fail(reason)
                delay=retryDelay(retry,attempt)
            }finally{conn.disconnect()}
            }catch(_:IOException){
                // An interrupted upload might already have been billed.
                if(paid)return fail("network")
                reason="network"
                if(route.advance(reason,attempt,paid)){
                    lastReason=reason
                    progress("Groq · مفتاح احتياطي / Backup #$slot")
                    attempt=0
                    continue
                }
                delay=retryDelay(null,attempt)
            }
            if(delay<0 || attempt>=3)return fail(reason)
            if(reason=="quota" || reason=="429")pendingLimit=true
            attempt++
            waits++
            lastReason=reason
            val until=android.os.SystemClock.elapsedRealtime()+delay
            while(active()){
                val left=until-android.os.SystemClock.elapsedRealtime()
                if(left<=0)break
                progress("Groq · انتظار / Waiting ${(left+999)/1000}s · $reason")
                Thread.sleep(minOf(1000L,left))
            }
        }
        return null
    }
}

// A disk reader follows an independent recorder. No network backpressure
// on AudioRecord. Final alignment replays the same 100 ms PCM blocks.
internal class LiveTail(c:Context,p:Project,db:Store,cloud:CloudSpeech):AutoCloseable {
    @Volatile private var stop=false
    private val worker=kotlin.concurrent.thread(name="SlideSpeechTail"){
        try{
            val file=c.recording(p)
            while(!stop && !file.exists())Thread.sleep(150)
            if(stop)return@thread
            val start=youtubeLink(p.uri)?.start?:0L
            val profile="Groq Turbo ${if(cloud.allowLocal)"mixed" else "strict"}/${p.voice}/0/${p.offsetMs}/${p.speed}"
            var count=0
            val stream=AcousticTimeline(p.speed.toDouble()){a,b,samples,overlap->
                if(!stop && !Processor.pause){
                    val result=cloud.transcribe(samples,p.voice,{!stop && !Processor.pause}){Processor.captureAudio.value=it}
                    if(result!=null)db.checkpoint(SpeechSlice(p.id,count,a,b,result,overlap,profile,""))
                    Processor.captureAudio.value="Audio ✓ · Groq #${cloud.slot} ${cloud.sent} "+cloud.fallback
                }
                count++
            }
            RandomAccessFile(file,"r").use{input->
                val buf=ByteArray(3200)
                val data=ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
                while(!stop && !Processor.pause){
                    if(input.length()-input.filePointer<buf.size){Thread.sleep(150);continue}
                    val at=start+(input.filePointer/32.0*p.speed).toLong()
                    input.readFully(buf);data.rewind()
                    stream.add(at,FloatArray(1600){data.short/32768f})
                }
            }
        }catch(_:Exception){Processor.captureAudio.value="Audio · التفريغ بعد الإيقاف"}
    }
    override fun close(){stop=true;worker.join()}
}
