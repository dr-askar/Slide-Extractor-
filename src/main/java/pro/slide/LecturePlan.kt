package pro.slide

// Never change the stored transcript. Only remove exact adjacent copies
// and growing caption prefixes from the version used for inference.
internal fun lectureClean(text:String):String {
    val result=ArrayList<String>()
    for(raw in text.lineSequence()){
        val line=raw.trim().replace(Regex("""[ \t]+""")," ")
        if(line.isEmpty())continue
        val prev=result.lastOrNull()
        if(line==prev)continue
        if(prev!=null && prev.length>=16 && line.startsWith(prev+" "))result.removeAt(result.lastIndex)
        result+=line
    }
    return result.joinToString("\n")
}

internal fun lectureParts(text:String):List<String>{
    val parts=mutableListOf<String>()
    var at=0
    while(at<text.length){
        var end=minOf(at+5400,text.length)
        if(end<text.length){
            val gap=text.lastIndexOfAny(charArrayOf('\n',' '),end-1)
            if(gap>at+3400)end=gap+1
            if(text[end-1].isHighSurrogate())end--
        }
        parts+=text.substring(at,end)
        at=end
    }
    return parts
}

internal fun lectureBatches(items:List<NoteInput>):List<List<NoteInput>>{
    val batches=mutableListOf<List<NoteInput>>()
    var group=emptyList<NoteInput>()
    for(item in items){
        if(group.isNotEmpty() && (group.size>=4 || groupPrompt(group+item).length>7200)){
            batches+=group
            group=emptyList()
        }
        group=group+item
    }
    if(group.isNotEmpty())batches+=group
    return batches
}
internal fun lectureInputs(slides:List<Slide>,zoom:Boolean=false):List<NoteInput>{
    var id=0L
    return slides.filterNot{it.meetingInterval()}.flatMap{s->
        if(s.currentDraft().isNotBlank() || s.approved)emptyList()
        else{
            val speech=lectureClean(if(zoom)studySpeech(s.transcript) else s.transcript)
            val ocr=lectureClean(s.readableText())
            val parts=lectureParts(speech.ifBlank{ocr})
            parts.mapIndexed{index,part->
                val hint=if(speech.isBlank())part else if(index==0 && ocr.length<=1200)ocr
                    else ocr.lineSequence().take(3).joinToString(" ").take(240)
                NoteInput(s,s.copy(id=++id,text=hint,transcript=if(speech.isBlank())"" else part))
            }
        }
    }
}

// Only transform the reading copy. Preserve the exact captions under Saved source.
internal fun studySpeech(text:String):String{
    val clock=Regex("""^\[\d+:\d\d:\d\d]\s*""")
    val menu=Regex("""(?i)(Lautschalten|Video start|Teilnehmer|Aufzeichnen|Verlassen|Share starten|Meeting-Gruppenchat)""")
    val lead=Regex("""^(?:(?:Nf|Ld|SN|TS|ME|KS|NL|py|TN|VN|[A-Za-z]?ianmou[a-z]+|[٠-٩\d]{5,}©?|1066©?|[©®\\|])\s+){2,}""")
    val result=ArrayList<String>()
    for(raw in text.lineSequence()){
        val line=raw.replace(clock,"").replace(Regex("""[\u200e\u200f]"""),"").trim()
        if(line.isEmpty() || menu.findAll(line).take(2).count()>=2)continue
        val clean=line.replace(lead,"").trim()
        if(clean.isEmpty())continue
        val current=clean.split(Regex("""\s+"""))
        val previous=result.lastOrNull()?.split(' ').orEmpty()
        if(current==previous)continue
        val n=(minOf(previous.size,current.size,80) downTo 4).firstOrNull{k->
            previous.takeLast(k)==current.take(k)
        }?:0
        if(n==current.size)continue
        if(n>0)result[result.lastIndex]+=" "+current.drop(n).joinToString(" ")
        else result+=current.joinToString(" ")
    }
    return result.joinToString("\n").ifBlank{text}
}

internal fun spreadLecture(items:List<NoteInput>):List<NoteInput>{
    val next=HashMap<Long,Int>()
    return items.map{item->
        val index=next[item.raw.id]?:0
        next[item.raw.id]=index+1
        index to item
    }.sortedWith(compareBy<Pair<Int,NoteInput>>{it.first}
        .thenBy{if(it.second.speech.isNotBlank() && it.second.ocr.isNotBlank())0 else 1})
        .map{it.second}
}
