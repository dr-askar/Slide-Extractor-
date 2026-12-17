package pro.slide

// Reorder Arabic for the invisible search layer.
// Leave Latin and numbers intact.
private val arabicRun=Regex("""[\u0621-\u065F\u0671-\u06D3]+(?: [\u0621-\u065F\u0671-\u06D3]+)*""")
internal fun pdfGlyphs(line:String)=arabicRun.replace(line){run->
   Regex("""\P{M}\p{M}*""").findAll(run.value).map{it.value}.toList().asReversed().joinToString("")
}

internal fun Slide.studyCopy(drafts:Boolean):String {
 val fresh=exportDraft()
 val arabic=(fresh+summary+note).any{it in '\u0621'..'\u06ff'}
 val reviewed=approved && fresh.isNotEmpty()
 val useDraft=drafts && !reviewed && fresh.isNotEmpty() &&
     review(this,fresh,draftLanguage).added.isEmpty()
 val body=when{
    reviewed || useDraft->fresh
    else->summary
 }
 val label=when{
    reviewed->if(arabic)"ملاحظة معتمدة" else "Reviewed note"
    useDraft->if(arabic)"مسودة ذكية غير مراجعة" else "AI draft · unreviewed"
    body.isNotBlank()->if(arabic)"مقتطف من التفريغ" else "Transcript excerpt"
    else->""
 }
 return listOf(stamp(time),label,body,note).filter{it.isNotBlank()}.joinToString("\n")
}

// Reuse terminology only if present verbatim elsewhere on the same slide.
internal fun repairLine(line:String,reference:String):String{
 val dictionary=Regex("[A-Za-z]{4,}").findAll(reference).map{it.value.lowercase()}.toSet()
 val next=Regex("""\b[A-Za-z]{5,}\b""").replace(line){m->
    val w=m.value.lowercase()
    if(w in dictionary || m.value!=w || w.length<5)return@replace m.value
    val known=dictionary.singleOrNull{v->v.length==w.length &&
        v.indices.count{v[it]!=w[it]}==1 && v.drop(1)==w.drop(1)}
    if(known!=null && line.substring(0,m.range.first).trimEnd().substringAfterLast(' ').length>=4){
       val prev=line.substring(0,m.range.first).trimEnd().substringAfterLast(' ')
       if(reference.contains("$prev $known",ignoreCase=true))return@replace known
    }
    m.value
 }
 return if(next!=line && eligible(line,next))next else line
}

internal fun Slide.exportDraft():String{
 val value=currentDraft()
 if(approved || value.isBlank())return value
 if(promptEcho(value))return ""
 if(protectSources(readableText(),transcript) || uncertainPair(readableText(),transcript))return sourcePair(readableText(),transcript,draftLanguage)
 return value
}

// A logical replacement on top of reordered Arabic glyphs causes double
// reversal in MuPDF. Preserve ActualText when the font dropped characters.
internal fun needsActualText(logical:String,encoded:String)=
 !arabicRun.containsMatchIn(logical) || encoded!=pdfGlyphs(logical)
