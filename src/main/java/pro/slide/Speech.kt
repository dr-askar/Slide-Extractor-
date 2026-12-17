package pro.slide

import android.content.Context
import android.media.*
import android.net.Uri
import android.os.PowerManager
import com.k2fsa.sherpa.onnx.*
import java.io.*
import java.nio.ByteOrder
import kotlin.math.*

class Voice(c:Context,lang:String):AutoCloseable {
 private val large=c.qualitySpeech()
 private val prefix=if(large)File(c.smallDir(),"small").absolutePath else "speech/base"
 private val asr=OfflineRecognizer(if(large)null else c.assets,OfflineRecognizerConfig(
   featConfig=FeatureConfig(sampleRate=16000,featureDim=80),
   modelConfig=OfflineModelConfig(
     whisper=OfflineWhisperModelConfig(encoder="$prefix-encoder.int8.onnx",
        decoder="$prefix-decoder.int8.onnx",language=if(lang=="auto")"" else lang,task="transcribe"),
     tokens="$prefix-tokens.txt",numThreads=2,modelType="whisper")))
 fun recognize(samples:FloatArray):String {
   val window=speechWindow(samples)
   if(window.isEmpty())return ""
   val stream=asr.createStream()
   try {
      stream.acceptWaveform(compactSilence(window),16000)
      Metrics.model()
      asr.decode(stream)
      return asr.getResult(stream).text.trim()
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

fun speech(c:Context,p:Project,db:Store,keep:()->Boolean,progress:(String)->Unit){
 val intervals=speechIntervals(db.timeline(p.id))
 val list=intervals.map{it.first()}
 if(list.isEmpty())return
 var i=list.indexOfFirst{!it.spoken}
 if(i<0)return
 val starts=chapterStarts(list,db.buildTimes(p.id))
 val from=if(i==0)0L else (starts[i]-420).coerceAtLeast(0)
 val power=c.getSystemService(PowerManager::class.java)
 var total=0L
 var text=""
 var interrupted=false
 val boundary=SpeechBoundary()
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
 val model=if(c.qualitySpeech())"Whisper Small" else "Whisper Base"
 progress("$model · "+(i+1)+" / "+list.size)
 Voice(c,p.voice).use{voice->
    val chunks=PauseChunks {samples,overlap->
        if(allowed()){
          val part=voice.recognize(samples)
          text=joinSpeech(text,part,overlap)
        }
    }
    fun complete(){
       chunks.finish()
       if(!allowed())return
       val s=list[i]
       db.writeBatch(listOf(s.copy(transcript=text,summary=highlights(text,s.text),spoken=true))+
          intervals[i].drop(1).map{it.copy(spoken=true)})
       i++;text=""
       if(i<list.size)progress("$model · "+(i+1)+" / "+list.size)
    }
    audioTrack(c,p,from,::allowed){at,samples->
       // Wait for a sustained lull around the visual boundary. A single
       // quiet AAC packet may just be a consonant. Never drop a packet.
       boundary.observe(samples)
       while(i<list.lastIndex && boundary.ready(at-starts[i+1]) && allowed()){
          complete()
       }
       total+=samples.size
       if(!interrupted)chunks.add(samples)
    }
    if(!allowed())return
    check(total>0){"No decoded audio"}
    while(i<list.size && allowed())complete()
 }
 if(!interrupted && p.live)c.recording(p).delete()
 if(!interrupted && db.timeline(p.id).none{it.transcript.isNotBlank()})
   progress("No speech detected")
}
