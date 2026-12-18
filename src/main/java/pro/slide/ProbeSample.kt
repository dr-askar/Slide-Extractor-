package pro.slide

// Keep only the first non-silent window. Never retain the whole recording.
internal class ProbeSample {
    private val buffer=FloatArray(16000*15)
    private var filled=0
    private var inspected=0
    var ready=false
        private set
    fun needsInput()=!ready && inspected<4
    fun feed(samples:FloatArray){
        var pos=0
        while(pos<samples.size && needsInput()){
            val n=minOf(buffer.size-filled,samples.size-pos)
            samples.copyInto(buffer,filled,pos,pos+n)
            pos+=n
            filled+=n
            if(filled==buffer.size){
                inspected++
                ready=speechWindow(buffer).isNotEmpty()
                if(!ready)filled=0
            }
        }
    }
    fun finish():FloatArray?{
        if(ready)return buffer
        if(filled<16000*3)return null
        return buffer.copyOf(filled).takeIf{speechWindow(it).isNotEmpty()}
    }
}
internal fun probeRatio(row:List<String>):Double?{
    if(row.getOrNull(13)!="returned" || row.getOrNull(5)!="2")return null
    val audio=row.getOrNull(15)?.toLongOrNull()?:return null
    if(audio<=0 || row.getOrNull(17)?.toLongOrNull()!=audio)return null
    val front=row.getOrNull(16)?.toLongOrNull()?:return null
    val back=row.getOrNull(18)?.toLongOrNull()?:return null
    return if(front>0 && back>0)back.toDouble()/front else null
}
