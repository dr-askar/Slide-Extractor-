package pro.slide

import kotlin.math.*

// Preserve the sampling phase across decoder buffers. Suppress aliases before
// reducing 44.1/48 kHz recordings to the 16 kHz expected by Whisper.
class VoiceResampler(private val rate:Int) {
 private class LowPass(rate:Int,q:Double){
    private val k=tan(PI*6800.0/rate)
    private val norm=1/(1+k/q+k*k)
    private val a=k*k*norm
    private val b=2*(k*k-1)*norm
    private val c=(1-k/q+k*k)*norm
    private var z1=0.0
    private var z2=0.0
    fun step(v:Double):Double{
       val sample=a*v+z1
       z1=2*a*v+z2-b*sample
       z2=a*v-c*sample
       return sample
    }
 }
 private val filters=if(rate>16000)arrayOf(LowPass(rate,.5411961),LowPass(rate,1.306563))else emptyArray()
 private var phase=0
 private var last=0.0
 init{ require(rate in 4000..384000) }
 fun convert(input:FloatArray):FloatArray{
    if(rate==16000)return input
    val output=FloatArray(((phase+input.size*16000L)/rate).toInt())
    var i=0
    for(v in input){
       var y=v.toDouble()
       for(f in filters)y=f.step(y)
       phase+=16000
       while(phase>=rate){
          phase-=rate
          output[i++]=(y+(last-y)*phase/16000).toFloat()
       }
       last=y
    }
    return output
 }
}

// A long utterance is split at a quiet 180 ms interval. If the speaker never
// pauses, carry 1.1 s across the boundary and remove duplicated words below.
class PauseChunks(private val advance:(Int)->Unit={},private val emit:(FloatArray,Boolean)->Unit) {
 private val block=320
 private val audio=FloatArray(16000*25)
 private var size=0
 private var overlap=false
 fun add(samples:FloatArray){
   var pos=0
   while(pos<samples.size){
     val count=min(audio.size-size,samples.size-pos)
     samples.copyInto(audio,size,pos,pos+count)
     pos+=count;size+=count
     if(size==audio.size)split()
   }
 }
 fun split(){
    val energy=DoubleArray(size/block){i->
       var total=0.0
       for(j in i*block until i*block+block)total+=audio[j]*audio[j]
       sqrt(total/block)
    }
    val ceiling=max(.002,energy.sortedArray()[(energy.size*.80).toInt()]*.22)
    var cut=-1
    var best=Double.MAX_VALUE
    for(i in 700 until energy.size-5){
       var sum=0.0
       for(j in i-4..i+4)sum+=energy[j]
       val score=sum/9*(1+(energy.size-i)*.0004)
       if(score<best){best=score;cut=i*block}
    }
    val hard=best>ceiling || cut<=0
    val end=if(hard)size else cut
    send(end)
    val next=end-if(hard)17600 else 0
    advance(next)
    audio.copyInto(audio,0,next,size);size-=next
    overlap=hard
 }
 private fun send(count:Int){
    if(count<4000)return
    var peak=0f
    var energy=0.0
    var active=0
    for(i in 0 until count){
       val v=audio[i];peak=max(peak,abs(v))
       energy+=v*v
       if(i%block==block-1){
         if(energy/block>0.00000036)active++
         energy=0.0
       }
    }
    if(active<5 || peak<.0012f)return
    val gain=(.85f/peak).coerceIn(.75f,16f)
    emit(FloatArray(count){(audio[it]*gain).coerceIn(-1f,1f)},overlap)
 }
 fun finish(){
    if(!overlap || size>17600+2400)send(size)
    size=0;overlap=false
 }
}

fun joinSpeech(before:String,after:String,overlap:Boolean):String{
 val a=before.trim();val b=after.trim()
 if(a.isEmpty()||b.isEmpty())return a+b
 val words=Regex("""[\p{L}\p{N}]+""")
 if(overlap){
    val one=words.findAll(a.takeLast(250)).map{normalize(it.value)}.toList()
    val two=words.findAll(b).take(16).toList()
    for(n in min(one.size,two.size) downTo 1){
       if(n==1 && two[0].value.length<5)break
       if(one.takeLast(n)==two.take(n).map{normalize(it.value)}){
          val rest=b.substring(two[n-1].range.last+1).trimStart(' ',',','.','،','!','?','؟')
          return if(rest.isBlank())a else "$a $rest"
       }
    }
 }
 return a+"\n"+b
}

// Applied after the timestamp partition. Trimming here must never move a
// slide boundary. Keep 320 ms of context on each side of detected speech.
fun speechWindow(input:FloatArray):FloatArray{
   if(input.size<4000)return FloatArray(0)
   var last=input.first()
   var filtered=0f
   val data=FloatArray(input.size)
   val block=320
   val rms=FloatArray((input.size+block-1)/block)
   for(i in input.indices){
      val x=input[i]
      filtered=.979f*(filtered+x-last)
      last=x
      data[i]=filtered
      rms[i/block]+=filtered*filtered
   }
   for(i in rms.indices)rms[i]=sqrt(rms[i]/block)
   val ordered=rms.sortedArray()
   val floor=ordered[ordered.size/10]
   val threshold=(floor*2.2f).coerceIn(.0012f,.007f)
   val edge=if(ordered.last()<threshold*1.5f).0012f else threshold
   if(rms.count{it>=edge}<4)return FloatArray(0)
   val first=rms.indexOfFirst{it>=edge}
   val end=rms.indexOfLast{it>=edge}
   val from=if(first<40)0 else (first-16)*block
   val to=if(end>rms.lastIndex-40)data.size else minOf(data.size,(end+17)*block)
   return if(from==0 && to==data.size)data else data.copyOfRange(from,to)
}

// Preserve a one-sided microphone and avoid cancelling polarity-inverted dual mono.
// Use a consistent side for inverted channels to avoid packet-by-packet polarity flips.
internal fun mixStereo(left:FloatArray,right:FloatArray):FloatArray{
 require(left.size==right.size)
 var l=0.0;var r=0.0;var cross=0.0
 for(i in left.indices){
    l+=left[i]*left[i];r+=right[i]*right[i];cross+=left[i]*right[i]
 }
 if(l>100*r)return left
 if(r>100*l)return right
 if(cross<-.88*sqrt(l*r))return left
 for(i in left.indices)left[i]=(left[i]+right[i])*.5f
 return left
}

// Use relative power rather than a fixed peak. Accept a sustained pause
// around the slide transition, with a bounded delay during continuous speech.
internal class SpeechBoundary{
 private var level=0.0
 private var quiet=0
 fun observe(samples:FloatArray){
    if(samples.isEmpty())return
    var power=0.0
    for(v in samples)power+=v*v
    val rms=sqrt(power/samples.size)
    level=max(rms,level*exp(-samples.size/24000.0))
    quiet=if(rms<max(.00025,level*.12))min(16000,quiet+samples.size) else 0
 }
 fun ready(deltaMs:Long)=deltaMs>=900 || (deltaMs>=-420 && quiet>=1920)
}

// Within one slide only. Keep 320 ms on each side of long silent gaps.
// Return the original buffer when no compression is possible.
internal fun compactSilence(data:FloatArray):FloatArray{
 val block=320
 var write=0;var start=0;var run=0
 for(i in 0 until data.size/block){
    var power=0.0
    for(j in i*block until (i+1)*block)power+=data[j]*data[j]
    if(power<block*0.00000016){run++;continue}
    if(run>=75){
       val end=(i-run+16)*block
       data.copyInto(data,write,start,end)
       write+=end-start;start=(i-16)*block
    }
    run=0
 }
 if(start==0)return data
 data.copyInto(data,write,start,data.size)
 return data.copyOf(write+data.size-start)
}
