package pro.slide

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

// PCM belongs to the next utterance only. Keep at most one waiting window
// (25 s at 16 kHz = 1.6 MB), with backpressure on the media decoder.
internal data class AudioWindow(val start:Long,val end:Long,val samples:FloatArray,val overlap:Boolean)
internal fun aheadAudio(
    keep:()->Boolean,
    read:(active:()->Boolean,send:(AudioWindow)->Unit)->Unit,
    accept:(AudioWindow)->Unit
){
    val queue=ArrayBlockingQueue<AudioWindow>(1)
    val stop=AtomicBoolean()
    val error=AtomicReference<Throwable?>()
    val reader=kotlin.concurrent.thread(name="SlideAudioReader"){
        try{
            read({!stop.get()}){window->
                while(!stop.get() && !queue.offer(window,100,TimeUnit.MILLISECONDS))Unit
            }
        }catch(e:Throwable){error.set(e)}
    }
    try{
        while(keep() && (reader.isAlive || queue.isNotEmpty())){
            val window=queue.poll(150,TimeUnit.MILLISECONDS)?:continue
            if(!keep())break
            accept(window)
        }
    }finally{
        stop.set(true)
        reader.join()
    }
    error.get()?.let{throw it}
}
