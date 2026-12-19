package pro.slide

import android.content.Context
import android.media.*
import android.net.Uri
import android.os.PowerManager
import com.k2fsa.sherpa.onnx.*
import java.io.*
import java.nio.ByteOrder
import kotlin.math.*

class Voice(c:Context,lang:String,large:Boolean=c.qualitySpeech()):AutoCloseable {
 var detected=""
    private set
 private val cpuThreads=c.speechThreads()
 private val prefix=if(large)File(c.smallDir(),"small").absolutePath else "speech/base"
 private val asr=OfflineRecognizer(if(large)null else c.assets,OfflineRecognizerConfig(
   featConfig=FeatureConfig(sampleRate=16000,featureDim=80),
   modelConfig=OfflineModelConfig(
     whisper=OfflineWhisperModelConfig(encoder="$prefix-encoder.int8.onnx",
        decoder="$prefix-decoder.int8.onnx",language=if(lang=="auto")"" else lang,task="transcribe"),
     tokens="$prefix-tokens.txt",numThreads=cpuThreads,modelType="whisper")))
 fun recognize(samples:FloatArray):String {
   detected=""
   val window=speechWindow(samples)
   if(window.isEmpty())return ""
   val stream=asr.createStream()
   try {
      stream.acceptWaveform(compactSilence(window),16000)
      Metrics.model()
      Metrics.decode(samples.size,cpuThreads){asr.decode(stream)}
      val result=asr.getResult(stream)
      detected=result.lang.trim().removePrefix("<|").removeSuffix("|>")
      return result.text.trim()
   }finally{stream.release()}
 }
 override fun close(){asr.release()}
}

fun Context.recording(p:Project)=File(folder(p.id),"playback.pcm")
private fun audioTrack(c:Context,p:Project,from:Long,keep:()->Boolean,receive:(Long,FloatArray)->Unit){
 if(p.live && p.soundUri.isEmpty()){
    val origin=youtubeLink(p.uri)?.start?:0L
    RandomAccessFile(c.recording(p),"r").use{file->
       file.seek((((from-origin).coerceAtLeast(0)/p.speed)*16).toLong()*2)
       val bytes=ByteArray(3200)
       while(keep()){
          val t=origin+(file.filePointer/32.0*p.speed).toLong()
          val n=file.read(bytes)
          if(n<=0)break
          val buf=java.nio.ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
          receive(t,FloatArray(n/2){buf.short/32768f})
       }
    }
    return
 }
 val extractor=MediaExtractor()
 var decoder:MediaCodec?=null
 try{
    val origin=if(p.soundUri.isEmpty())0L else p.offsetMs
    extractor.setDataSource(c,Uri.parse(p.soundUri.ifEmpty{p.uri}),null)
    val index=(0 until extractor.trackCount).firstOrNull{
       extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true
    }?:error("No audio track")
    extractor.selectTrack(index)
    var fmt=extractor.getTrackFormat(index)
    val codec=MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
    decoder=codec
    codec.configure(fmt,null,null,0);codec.start()
    extractor.seekTo((origin+from)*1000,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    val info=MediaCodec.BufferInfo()
    var end=false;var stalled=0;var resampler:VoiceResampler?=null;var lastRate=0
    while(keep()){
      var queued=0
      while(!end && queued<6){
        val i=codec.dequeueInputBuffer(0)
        if(i<0)break
        queued++
        run{
           val n=extractor.readSampleData(checkNotNull(codec.getInputBuffer(i)).apply{clear()},0)
           if(n<0){end=true;codec.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM)}
           else{codec.queueInputBuffer(i,0,n,extractor.sampleTime,0);extractor.advance()}
        }
      }
      val i=codec.dequeueOutputBuffer(info,decodeWaitUs(queued))
      if(i==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED)fmt=codec.outputFormat
      if(i<0){if(queued>0)stalled=0;check(++stalled<2100){"Audio decoder timeout"};continue}
      stalled=0
      try{
        if(p.screen && info.presentationTimeUs>=(origin+p.duration)*1000)break
        if(info.size>0 && info.presentationTimeUs>=(from+origin)*1000){
           val rate=fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
           val channels=fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
           val encoding=fmt.getInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT)
           val fp=encoding==AudioFormat.ENCODING_PCM_FLOAT
           check(fp||encoding==AudioFormat.ENCODING_PCM_16BIT){"Unsupported PCM"}
           val buf=checkNotNull(codec.getOutputBuffer(i)).order(ByteOrder.nativeOrder())
           val frames=info.size/channels/(if(fp)4 else 2)
           if(rate!=lastRate){resampler=VoiceResampler(rate);lastRate=rate}
           val samples=FloatArray(frames)
           val right=if(channels==2)FloatArray(frames) else null
           fun readSample()=if(fp)buf.float else buf.short/32768f
           repeat(frames){frame->
              if(right!=null){
                 samples[frame]=readSample()
                 right[frame]=readSample()
              }else{
                 var sum=0f
                 repeat(channels){sum+=readSample()}
                 samples[frame]=sum/channels
              }
           }
           val mono=if(right==null)samples else mixStereo(samples,right)
           receive(info.presentationTimeUs/1000-origin,resampler!!.convert(mono))
        }
        if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0)break
      }finally{codec.releaseOutputBuffer(i,false)}
    }
 }finally{decoder?.release();extractor.release()}
}

// Assign everything said during an incremental reveal to the final slide.
// Keep the original frame timestamp in Room for exact video seeking.
fun chapterStarts(list:List<Slide>,builds:List<Long>):List<Long>{
 var next=0
 return list.map{s->
    val first=builds.getOrNull(next)
    while(next<builds.size && builds[next]<s.time)next++
    minOf(first?:s.time,s.time)
 }
}

internal fun speech(c:Context,p:Project,db:Store,keep:()->Boolean,large:Boolean=c.qualitySpeech(),feed:SmartFeed?=null,cloud:CloudSpeech?=null,retain:Boolean=false,progress:(String)->Unit){
 val timeline=db.timeline(p.id)
 val intervals=speechIntervals(timeline)
 val repeatOwners=timeline.filter{it.hidden}.map{it.repeatOf}.toSet()
 val list=intervals.map{it.first()}
 if(list.isEmpty())return
 var i=list.indexOfFirst{!it.spoken}
 if(i<0)return
 val starts=chapterStarts(list,db.buildTimes(p.id))
 val from=if(i==0)0L else starts[i]
 val power=c.getSystemService(PowerManager::class.java)
 var total=0L
 var interrupted=false
 var checked=0L
 val battery=c.getSystemService(android.os.BatteryManager::class.java)
 fun allowed():Boolean{
    if(!keep())interrupted=true
    val now=android.os.SystemClock.elapsedRealtime()
    if(now-checked>1000){
       checked=now
       if(power.currentThermalStatus>=PowerManager.THERMAL_STATUS_SEVERE ||
          (!battery.isCharging && battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) in 1..12))
          interrupted=true
    }
    return !interrupted
 }
 val localModel=if(large)"Whisper Small" else "Whisper Base"
 val model=if(cloud!=null)"Groq Turbo" else localModel
 val profileModel=if(cloud==null)model else if(cloud.allowLocal)"Groq Turbo mixed" else "Groq Turbo strict"
 val profile="$profileModel/${p.voice}/$from/${p.offsetMs}/${p.speed}"
 val cached=db.slices(p.id).filter{it.profile==profile}.associateBy{it.sequence}
 val slices=mutableListOf<SpeechSlice>()
 var language=p.voice
 var voice:Voice?=null
 var count=0
 var cursor:SpeechAlignment?=null
 fun advance(slice:SpeechSlice){
    // Wait for the automatic language vote before deriving warning flags.
    if(cursor==null){
        if(language=="auto" && count<5)return
        cursor=SpeechAlignment(starts.drop(i),language).also{engine->slices.forEach(engine::append)}
    }else cursor!!.append(slice)
    if(feed!=null)cursor!!.readyBefore(slice.startMs){idx,text->
        val s=list[i+idx]
        if(!s.hidden && !s.spoken && !s.approved && s.id !in repeatOwners && s.transcript.isBlank() && s.draft.isBlank()){
            feed.offer(s,s.copy(transcript=text,summary=highlights(text,s.text),spoken=true))
        }
    }
 }
 val scale=if(p.live && p.soundUri.isEmpty())p.speed.toDouble() else 1.0
 fun decodeWindow(window:AudioWindow){
    val (start,end,samples,overlap)=window
    if(allowed()){
       val old=cached[count]
       val slice=if(old!=null && old.startMs==start && old.endMs==end && old.overlap==overlap)old else{
          val remote=cloud?.transcribe(samples,language,::allowed,progress)
          if(!allowed())return
          if(cloud!=null && remote==null){
              check(cloud.allowLocal){cloud.fallback.ifBlank{"Groq · توقف التفريغ"}}
              cloud.local++
          }
          val result=if(remote!=null)remote to "" else{
              val engine=voice?:Voice(c,language,large).also{voice=it}
              engine.recognize(samples) to engine.detected
          }
          SpeechSlice(p.id,count,start,end,result.first,overlap,profile,result.second).also{db.checkpoint(it)}
       }
       slices.add(slice)
       count++
       if(language=="auto" && count in 3..5){
          val vote=dominantSpeech(slices)
          if(vote!=null){
             voice?.close();voice=null
             language=vote
          }
       }
       advance(slice)
       val status=if(feed==null)"" else " · ChatGPT ✓ ${feed.saved}"
       val source=cloud?.summary()?:model
       progress("$source · $language · "+stamp(end)+" / "+stamp(p.duration)+status)
    }
 }
 progress("$model · "+stamp(from)+" / "+stamp(p.duration))
 // Replay inexpensive decoding from a deterministic origin on resume. Reuse
 // completed inference windows, including the exact overlap and language vote.
 try{
    fun read(active:()->Boolean,send:(AudioWindow)->Unit){
        val audio=AcousticTimeline(scale){start,end,samples,overlap->
            send(AudioWindow(start,end,samples,overlap))
        }
        audioTrack(c,p,from,active){at,samples->
            total+=samples.size
            if(active())audio.add(at,samples)
        }
        if(active()){
            check(total>0){"No decoded audio"}
            audio.finish()
        }
    }
    if(c.speechThreads()>1)aheadAudio(::allowed,::read,::decodeWindow)
    else read(::allowed,::decodeWindow)
 }finally{voice?.close()}
 if(!allowed())return
 val aligned=cursor?:SpeechAlignment(starts.drop(i),language).also{engine->slices.forEach(engine::append)}
 val changes=mutableListOf<Slide>()
 for(j in i until list.size){
    if(!allowed())return
    val s=list[j]
    if(s.spoken)continue
    val text=aligned.text(j-i)
    changes+=s.copy(transcript=text,summary=highlights(text,s.text),spoken=true)
    changes+=intervals[j].drop(1).map{it.copy(spoken=true)}
 }
 if(!allowed())return
 db.finishSpeech(changes)
 if(p.live && !retain)c.recording(p).delete()
 if(db.timeline(p.id).none{it.transcript.isNotBlank()})progress("No speech detected")
}

// No Room writes or transcript checkpoint changes. Warm up before timing.
internal fun Context.trySpeech(p:Project,progress:(String)->Unit){
    val power=getSystemService(PowerManager::class.java)
    val battery=getSystemService(android.os.BatteryManager::class.java)
    var nextCheck=0L
    fun safe():Boolean{
        if(Processor.pause)return false
        val now=android.os.SystemClock.elapsedRealtime()
        if(now>=nextCheck){
            nextCheck=now+1000
            check(power.currentThermalStatus<PowerManager.THERMAL_STATUS_SEVERE &&
                (battery.isCharging || battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) !in 1..12)){
                "Heat or battery · حرارة أو بطارية منخفضة"
            }
        }
        return true
    }
    val clip=ProbeSample()
    progress("Stay here · ابقَ هنا 1/3")
    audioTrack(this,p,0,{clip.needsInput() && safe()}){_,samples->clip.feed(samples)}
    if(!safe())return
    val sample=checkNotNull(clip.finish()){"No usable audio · لا يوجد صوت كافٍ"}
    val lang=p.voice.takeUnless{it=="off"}?:"auto"
    val large=qualitySpeech()
    val name="probe-"+(if(large)"small" else "base")+"-"+lang
    Voice(this,lang,large).use{engine->
        engine.recognize(sample)
        if(!safe())return
        Metrics.stage(this,p.id,name,{Processor.pause}){
            check(SpeechTiming.resumed && power.isInteractive){"Stay here · ابقَ هنا"}
            progress("Stay here · ابقَ هنا 2/3")
            engine.recognize(sample)
            if(!safe())return@stage
            progress("Open another app now · افتح تطبيقاً آخر الآن")
            val deadline=android.os.SystemClock.elapsedRealtime()+60000
            while(SpeechTiming.resumed || !power.isInteractive){
                if(!safe())return@stage
                check(android.os.SystemClock.elapsedRealtime()<deadline){"Timeout · انتهت المهلة"}
                Thread.sleep(250)
            }
            Thread.sleep(1200)
            if(!safe())return@stage
            check(!SpeechTiming.resumed && power.isInteractive){"Retry · أعد المحاولة"}
            progress("Background test · اختبار الخلفية 3/3")
            engine.recognize(sample)
        }
    }
}
