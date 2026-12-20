package pro.slide

import kotlinx.serialization.json.*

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
        if(group.isNotEmpty() && (group.size>=16 || groupPrompt(group+item).length>16000)){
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
            val speech=lectureClean(if(zoom)studySpeech(meetingText(s.transcript)) else s.transcript)
            val ocr=lectureClean(if(zoom)meetingText(s.readableText()) else s.readableText())
            val parts=lectureParts(speech.ifBlank{ocr})
            parts.mapIndexed{index,part->
                val hint=if(speech.isBlank())part else if(index==0 && ocr.length<=1200)ocr
                    else ocr.lineSequence().take(3).joinToString(" ").take(240)
                NoteInput(s,s.copy(id=++id,text=hint,transcript=if(speech.isBlank())"" else part))
            }
        }
    }
}

internal fun meetingText(s:String):String{
    val ui=Regex("""(?i)(?:https?://|zoom\.us/|join\?ref|meeting[- ]?id|passcode|meeting-?kenncode|meeting-gruppenchat|teilnehmerliste|powerpoint \(product activation|share starten|laut.?schalten|transitions.*animations.*slide show)""")
    return s.lineSequence().filterNot{ui.containsMatchIn(it)}.joinToString("\n")
}

// Only transform the reading copy. Preserve the exact captions under Saved source.
internal fun studySpeech(text:String):String{
    val clock=Regex("""^\[\d+:\d\d:\d\d]\s*""")
    val menu=Regex("""(?i)(Lautschalten|Video start|Teilnehmer|Aufzeichnen|Verlassen|Share starten|Meeting-Gruppenchat)""")
    val lead=Regex("""^(?:(?:Nf|Ld|SN|TS|ME|KS|NL|py|TN|VN|[©®\\|])\s+){2,}""")
    val suffix=Regex("""\s+\([08]\)\s*(?:NL|PE|=)\s*$""")
    val words=Regex("""[\p{L}\p{N}]+(?:[.,]\d+)?""")
    val result=ArrayList<String>()
    for(raw in text.lineSequence()){
        val line=raw.replace(clock,"").replace(Regex("""[\u200e\u200f]"""),"").trim()
        if(line.isEmpty() || menu.findAll(line).take(2).count()>=2)continue
        val clean=line.replace(lead,"").replace(suffix,"").trim()
        if(clean.isEmpty())continue
        val current=clean.split(Regex("""\s+"""))
        val previous=result.lastOrNull()?.split(' ').orEmpty()
        if(current==previous)continue
        // When the speaker badge changes, match the growing phrase after
        // it. Keep the older text intact and never drop a numeric prefix.
        val prior=result.lastOrNull().orEmpty().takeLast(700)
        if(prior.isNotEmpty() && clean.length>=24){
            val left=words.findAll(prior).map{it.value}.toList()
            val right=words.findAll(clean).toList()
            var overlap=0
            for(start in 0..minOf(8,right.size-6)){
                if(start>0 && right[start-1].value.let{it.length>2 || it.any(Char::isDigit) || it.lowercase() in listOf("no","لا")})break
                val count=(minOf(left.size,right.size-start,70) downTo 6).firstOrNull{k->
                    (0 until k).all{j->left[left.size-k+j]==right[start+j].value}
                }?:continue
                overlap=start+count
                break
            }
            if(overlap>0){
                val rest=clean.substring(right[overlap-1].range.last+1).trim()
                if(rest.any{it.isLetterOrDigit()})result[result.lastIndex]+=" "+rest
                continue
            }
        }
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
        .thenBy{when{it.second.speech.length>=400 && it.second.ocr.length>=35->0;it.second.speech.isNotBlank() && it.second.ocr.isNotBlank()->1;else->2}})
        .map{it.second}
}


internal fun lectureLanguage(text:String,ar:Boolean):Boolean{
    val arabic=text.count{it.isLetter() && it in '\u0600'..'\u06ff'}
    val latin=text.count{it in 'a'..'z' || it in 'A'..'Z'}
    return if(ar)arabic>=2 && arabic*5>=latin else latin>0 && latin>=arabic
}

// Keep only unambiguous records. Never assign a neighbour's answer by position.
internal fun lectureAnswers(items:List<NoteInput>,reply:String,ar:Boolean):Map<String,String>{
    val plain=reply.trim().let{
        if(it.startsWith("```") && it.endsWith("```"))it.substringAfter('\n',"").removeSuffix("```").trim() else it
    }
    val rows=try{Json.parseToJsonElement(plain) as? JsonArray}catch(_:IllegalArgumentException){null}?:return emptyMap()
    val byKey=rows.filterIsInstance<JsonObject>().groupBy{(it["id"] as? JsonPrimitive)?.content}
    val valid=mutableMapOf<String,String>()
    for(item in items){
        val row=byKey[item.key]?.singleOrNull()?:continue
        val note=groupAnswers(listOf(item),"[$row]")?.singleOrNull()?:continue
        if(lectureLanguage(note,ar))valid[item.key]=note
    }
    return valid
}

internal fun runLectureBatches(groups:List<List<NoteInput>>,ar:Boolean,extra:Int,
    request:(List<NoteInput>,Int,Boolean)->String,save:(NoteInput,String)->Unit):Int{
    var calls=0
    val retry=mutableListOf<List<NoteInput>>()
    fun send(g:List<NoteInput>,second:Boolean){
        val result=lectureAnswers(g,request(g,++calls,second),ar)
        val missing=g.filter{item->
            val note=result[item.key]
            if(note!=null)save(item,note)
            note==null
        }
        if(!second && missing.isNotEmpty()){
            val size=if(missing.size==g.size && g.size>1)(g.size+1)/2 else missing.size
            retry.addAll(missing.chunked(size))
        }
    }
    for(g in groups)send(g,false)
    for(g in retry.take(extra))send(g,true)
    return calls
}
