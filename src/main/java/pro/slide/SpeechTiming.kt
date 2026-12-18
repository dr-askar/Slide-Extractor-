package pro.slide

internal class SpeechTiming {
    companion object {
        @Volatile var resumed=false
            set(value){field=value;changes++}
        @Volatile var changes=0L
        const val columns="threads,visibleAudioMs,visibleDecodeMs,otherAudioMs,otherDecodeMs,screenOffAudioMs,screenOffDecodeMs,mixedAudioMs,mixedDecodeMs,deepSleepMs"
    }
    private val bins=LongArray(8)
    private var threads=0
    fun add(start:Int,end:Int,switched:Boolean,samples:Int,ms:Long,n:Int){
        threads=n
        val slot=if(start!=end || switched)6 else start*2
        bins[slot]+=samples/16L
        bins[slot+1]+=ms
    }
    fun fields(sleep:Long)=listOf(threads.toLong())+bins.toList()+sleep.coerceAtLeast(0)
}

internal fun secondsPerMinute(row:List<String>,index:Int):Long?{
    val audio=row.getOrNull(index)?.toLongOrNull()?:return null
    val decode=row.getOrNull(index+1)?.toLongOrNull()?:return null
    return if(audio>0)(decode*60+audio/2)/audio else null
}
