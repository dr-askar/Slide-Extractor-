package pro.slide

import kotlinx.serialization.json.*

// Each group has a local, non-identifying key per slide. Never associate answers
// by array position alone. The raw slide is also the compare-and-set snapshot.
internal data class NoteInput(val raw:Slide,val source:Slide) {
    val speech=withoutLoops(source.transcript)
    val ocr=source.readableText()
    val key="s"+source.id.toString(36)
    val input="OCR\n$ocr\n\nTranscript\n$speech"
}

internal const val groupSize=4
private const val groupLimit=7800
internal fun noteGroups(items:Sequence<NoteInput>,combine:Boolean)=sequence {
    var group=mutableListOf<NoteInput>()
    var size=0
    for(item in items){
        if(group.isNotEmpty() && size+item.input.length>groupLimit){
            yield(group.toList());group=mutableListOf();size=0
        }
        group.add(item)
        size+=item.input.length
        if(!combine || group.size==groupSize || size>=groupLimit){
            yield(group.toList());group=mutableListOf();size=0
        }
    }
    if(group.isNotEmpty())yield(group.toList())
}

internal fun groupPrompt(items:List<NoteInput>)=buildJsonArray {
    for(item in items)addJsonObject {
        put("id",item.key)
        put("ocr",item.ocr)
        put("transcript",item.speech)
    }
}.toString()

// A malformed, missing or duplicate key invalidates the response. No partial
// narrative is assigned to a neighbouring slide.
internal fun groupAnswers(items:List<NoteInput>,reply:String):List<String>? {
    val plain=reply.trim().let{
        if(it.startsWith("```") && it.endsWith("```"))
            it.substringAfter('\n',"").removeSuffix("```").trim() else it
    }
    val rows=try{Json.parseToJsonElement(plain).jsonArray}catch(_:IllegalArgumentException){return null}
    if(rows.size!=items.size)return null
    val answers=mutableMapOf<String,String>()
    for(value in rows){
        val row=value as? JsonObject ?:return null
        if(row.keys!=setOf("id","note"))return null
        val id=(row["id"] as? JsonPrimitive)?.takeIf{it.isString}?.content?:return null
        val note=(row["note"] as? JsonPrimitive)?.takeIf{it.isString}?.content?.trim()?:return null
        if(note.isBlank() || promptEcho(note) || note.length>16000 || answers.put(id,note)!=null)return null
    }
    if(answers.keys!=items.map{it.key}.toSet())return null
    return items.map{answers.getValue(it.key)}
}

// The gateway handles plan authentication and cancellation at every call.
// An isolated malformed response falls back only for that group.
// Never replay a transport failure, interruption, or usage limit.
internal class SmartWriter(private val groupResult:(Int)->Unit={},private val request:(text:String,multiple:Boolean)->String) {
    private var consecutive=0
    private var failures=0
    val singles get()=consecutive>=2 || failures>=3
    fun write(group:List<NoteInput>,save:(NoteInput,String)->Unit) {
        if(!singles && group.size>1){
            val reply=request(groupPrompt(group),true)
            val answers=groupAnswers(group,reply)
            groupResult(answers?.size?:0)
            if(answers!=null){
                consecutive=0
                group.zip(answers).forEach{(item,body)->save(item,body)}
                return
            }
            consecutive++
            failures++
        }
        for(item in group){
            val parts=batchParts(item.input).map{
                val body=request(it,false).trim()
                require(body.isNotBlank() && !promptEcho(body))
                body
            }
            save(item,parts.joinToString("\n\n"))
        }
    }
}

internal enum class NoteScope { MISSING, REPAIR, ALL }
internal fun Slide.needsRepair():Boolean {
    val value=currentDraft()
    if(value.isBlank())return true
    if(value==sourcePair(readableText(),transcript,draftLanguage))return true
    return review(this,readableDraft(value),draftLanguage).added.isNotEmpty()
}
internal fun smartItems(all:List<Slide>,scope:NoteScope):List<NoteInput> =
    all.filterNot{it.hidden || it.approved}.mapNotNull{raw->
        val s=raw.withRepeats(all)
        when {
            !batchEligible(s,scope!=NoteScope.MISSING)->null
            scope==NoteScope.REPAIR && !s.needsRepair()->null
            else->NoteInput(raw,s)
        }
    }

internal fun estimatedRequests(items:List<NoteInput>,combined:Boolean)=
    noteGroups(items.asSequence(),combined).sumOf{group->
        if(group.size>1)1 else batchParts(group.single().input).size
    }
