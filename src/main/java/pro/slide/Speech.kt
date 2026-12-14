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
 private val asr=OfflineRecognizer(c.assets,OfflineRecognizerConfig(
   featConfig=FeatureConfig(sampleRate=16000,featureDim=80),
   modelConfig=OfflineModelConfig(
     whisper=OfflineWhisperModelConfig(encoder="speech/tiny-encoder.int8.onnx",
        decoder="speech/tiny-decoder.int8.onnx",language=if(lang=="auto")"" else lang,task="transcribe"),
     tokens="speech/tiny-tokens.txt",numThreads=2,modelType="whisper")))
 fun recognize(samples:FloatArray):String {
   if(samples.size<4000 || samples.none{abs(it)>.009f})return ""
   val stream=asr.createStream()
   try {
      stream.acceptWaveform(samples,16000)
      asr.decode(stream)
      return asr.getResult(stream).text.trim()
   }finally{stream.release()}
 }
 override fun close(){asr.release()}
}

fun Context.recording(p:Project)=File(folder(p.id),"playback.pcm")
private fun audioTrack(c:Context,p:Project,from:Long,keep:()->Boolean,receive:(Long,FloatArray)->Unit){
 if(p.live){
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
    extractor.setDataSource(c,Uri.parse(p.uri),null)
    val index=(0 until extractor.trackCount).firstOrNull{
       extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true
    }?:error("No audio track")
    extractor.selectTrack(index)
    var fmt=extractor.getTrackFormat(index)
    val codec=MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
    decoder=codec
    codec.configure(fmt,null,null,0);codec.start()
    extractor.seekTo(from*1000,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    val info=MediaCodec.BufferInfo()
    var end=false;var stalled=0;var phase=0L
    while(keep()){
      if(!end){
        val i=codec.dequeueInputBuffer(8000)
        if(i>=0){
           val n=extractor.readSampleData(checkNotNull(codec.getInputBuffer(i)).apply{clear()},0)
           if(n<0){end=true;codec.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM)}
           else{codec.queueInputBuffer(i,0,n,extractor.sampleTime,0);extractor.advance()}
        }
      }
      val i=codec.dequeueOutputBuffer(info,8000)
      if(i==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED)fmt=codec.outputFormat
      if(i<0){check(++stalled<1300){"Audio decoder timeout"};continue}
      stalled=0
      try{
        if(info.size>0 && info.presentationTimeUs>=from*1000){
           val rate=fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
           val channels=fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
           val encoding=fmt.getInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT)
           val fp=encoding==AudioFormat.ENCODING_PCM_FLOAT
           check(fp||encoding==AudioFormat.ENCODING_PCM_16BIT){"Unsupported PCM"}
           val buf=checkNotNull(codec.getOutputBuffer(i)).order(ByteOrder.nativeOrder())
           val frames=info.size/channels/(if(fp)4 else 2)
           val samples=FloatArray((frames*16000L/rate).toInt()+2)
           var count=0
           repeat(frames){
             var mono=0f
             repeat(channels){mono+=if(fp)buf.float else buf.short/32768f}
             phase+=16000
             while(phase>=rate){samples[count++]=mono/channels;phase-=rate}
           }
           receive(info.presentationTimeUs/1000,samples.copyOf(count))
        }
        if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0)break
      }finally{codec.releaseOutputBuffer(i,false)}
    }
 }finally{decoder?.release();extractor.release()}
}

fun speech(c:Context,p:Project,db:Store,keep:()->Boolean,progress:(String)->Unit){
 val list=db.timeline(p.id)
 if(list.isEmpty())return
 var i=list.indexOfFirst{!it.spoken}
 if(i<0)return
 val from=if(i==0)0L else (list[i].time-650).coerceAtLeast(0)
 val power=c.getSystemService(PowerManager::class.java)
 val buffer=FloatArray(16000*23)
 var used=0
 var total=0L
 val text=StringBuilder()
 var interrupted=false
 fun allowed():Boolean{
    if(!keep() || power.currentThermalStatus>=PowerManager.THERMAL_STATUS_SEVERE)interrupted=true
    return !interrupted
 }
 progress("Whisper · "+(i+1)+" / "+list.size)
 Voice(c,p.voice).use{voice->
    fun flush(){
       if(used==0||!allowed())return
       val part=voice.recognize(buffer.copyOf(used))
       if(part.isNotBlank()){
          if(text.isNotEmpty())text.append('\n')
          text.append(part)
       }
       used=0
    }
    fun complete(){
       flush()
       if(!allowed())return
       val s=list[i]
       val transcript=text.toString()
       db.write(s.copy(transcript=transcript,summary=highlights(transcript,s.text),spoken=true))
       i++;text.clear()
       if(i<list.size)progress("Whisper · "+(i+1)+" / "+list.size)
    }
    audioTrack(c,p,from,::allowed){at,samples->
       while(i<list.lastIndex && at>=list[i+1].time-650 && allowed())complete()
       total+=samples.size
       for(v in samples){
         if(used>=buffer.size){flush();if(interrupted)break}
         buffer[used++]=v
       }
    }
    if(!allowed())return
    check(total>0){"No decoded audio"}
    complete()
 }
 if(!interrupted && p.live)c.recording(p).delete()
 if(!interrupted && db.timeline(p.id).none{it.transcript.isNotBlank()})
   progress("No speech detected")
}

