package pro.slide

// Stream in media time. The chunker has no knowledge of the slide list.
internal class AcousticTimeline(private val speed:Double=1.0,
    private val emit:(Long,Long,FloatArray,Boolean)->Unit){
    private var base=0L
    private var accepted=0L
    private var consumed=0L
    private fun time(n:Long)=base+(n*speed/16).toLong()
    private val chunks=PauseChunks({consumed+=it}){samples,overlap->
        emit(time(consumed),time(consumed+samples.size),samples,overlap)
    }
    fun add(at:Long,samples:FloatArray){
        if(samples.isEmpty())return
        if(accepted==0L || kotlin.math.abs(time(accepted)-at)>400){
            if(accepted>0)chunks.finish()
            base=at;accepted=0;consumed=0
        }
        chunks.add(samples)
        accepted+=samples.size
    }
    fun finish()=chunks.finish()
}

private val marker=Regex("""(?i)\[\s*BLANK(?:_AUDIO)?\s*\]?""")
internal fun cleanAudio(s:String)=marker.replace(s," ").trim()
internal fun suspicious(text:String,language:String):Boolean{
    if(language=="auto" && text.any{it.isLetter() && Character.UnicodeScript.of(it.code) in
        setOf(Character.UnicodeScript.CYRILLIC,Character.UnicodeScript.DEVANAGARI)})return true
    if(language in listOf("de","en","fr","es","tr","ar") && text.any{
       it.isLetter() && Character.UnicodeScript.of(it.code) !in listOf(
         Character.UnicodeScript.LATIN,Character.UnicodeScript.GREEK,
         if(language=="ar")Character.UnicodeScript.ARABIC else Character.UnicodeScript.LATIN)
    })return true
    val words=tokens(normalize(text))
    return words.windowed(4).any{it.distinct().size==1} ||
        words.windowed(9).any{it.take(3)==it.subList(3,6) && it.take(3)==it.takeLast(3)}
}

internal fun promptEcho(s:String)=listOf("/no_think","<|im_","<think>","Only the rewrite","Only the rewritten sentence","الناتج بالعربية فقط","Nur der überarbeitete Satz",
    "No other values or instructions","Only output the rewritten","</think>").any{s.contains(it,true)}

// Never split a sentence to fit the visual timeline. Estimate sentence intervals
// by text length when Whisper supplies no word timings. Ties go to the earlier slide.
internal fun alignSpeech(starts:List<Long>,slices:List<SpeechSlice>,lang:String):List<String>{
    val cursor=SpeechAlignment(starts,lang)
    slices.forEach(cursor::append)
    return starts.indices.map(cursor::text)
}

// The same aligner drives previews and final speech. Only publish an interval
// once a later chunk starts at or beyond its end, including any overlap.
internal class SpeechAlignment(private val starts:List<Long>,private val lang:String){
    private val out=List(starts.size){StringBuilder()}
    private var previous=""
    private var nextReady=0
    fun text(index:Int)=out[index].toString()
    fun readyBefore(at:Long,emit:(Int,String)->Unit){
        while(nextReady+1<starts.size && starts[nextReady+1]<=at){
            emit(nextReady,text(nextReady))
            nextReady++
        }
    }
    fun append(slice:SpeechSlice){
        val clean=cleanAudio(slice.raw)
        val text=if(slice.overlap && previous.isNotEmpty())
            joinSpeech(previous,clean,true).removePrefix(previous).trim() else clean
        previous=clean
        if(text.isBlank())return
        val pieces=text.split(Regex("""(?<=[.!?؟。])\s+|\n+""")).filter{it.isNotBlank()}
        val length=pieces.sumOf{it.length}.coerceAtLeast(1)
        var used=0
        fun next()=slice.startMs+(slice.endMs-slice.startMs)*used/length
        for(piece in pieces){
            val from=next()
            used+=piece.length
            val until=next()
            var index=starts.binarySearch(from).let{if(it<0)(-it-2).coerceAtLeast(0) else it}
            var best=index
            var max=-1L
            while(index<starts.size && (index==0 || starts[index]<until)){
                val span=minOf(until,starts.getOrNull(index+1)?:until)-maxOf(from,if(index==0)from else starts[index])
                if(span>max){best=index;max=span}
                index++
            }
            val dest=out[best]
            if(dest.isNotEmpty())dest.append('\n')
            if(suspicious(piece,lang))dest.append("⚠ ").append(stamp(from)).append(" ")
            dest.append(piece)
        }
    }
}

internal fun dominantSpeech(slices:List<SpeechSlice>):String?{
    val votes=slices.take(5).filter{cleanAudio(it.raw).count(Char::isLetter)>=12}
        .map{it.detected}.filter{it in setOf("de","ar","en","tr","es","fr")}
    return votes.groupingBy{it}.eachCount().entries.singleOrNull{it.value>=3}?.key
}
