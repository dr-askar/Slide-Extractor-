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
internal fun lectureInputs(slides:List<Slide>):List<NoteInput>{
    var id=0L
    return slides.flatMap{s->
        if(s.currentDraft().isNotBlank() || s.approved)emptyList()
        else{
            val speech=lectureClean(s.transcript)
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
