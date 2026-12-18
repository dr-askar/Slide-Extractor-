package pro.slide

// Reorder Arabic for the invisible search layer.
// Leave Latin and numbers intact.
private val arabicRun=Regex("""[\u0621-\u065F\u0671-\u06D3]+(?: [\u0621-\u065F\u0671-\u06D3]+)*""")
internal fun pdfGlyphs(line:String)=arabicRun.replace(line){run->
   Regex("""\P{M}\p{M}*""").findAll(run.value).map{it.value}.toList().asReversed().joinToString("")
}

internal data class StudyNote(val title:String,val warning:String,val body:String,val arabic:Boolean) {
    fun text(time:Long,note:String)=listOf(stamp(time),title,warning,body,note)
        .filter{it.isNotBlank()}.joinToString("\n")
}

// Only the explicit drafts PDF includes unapproved notes. A mixed-language heading
// is a review signal, not a reason to throw away the stored draft.
internal fun Slide.studyNote(drafts:Boolean):StudyNote {
    val current=if(approved || drafts)currentDraft() else ""
    val reviewed=approved && current.isNotBlank()
    val originals=current.isNotEmpty() && !reviewed &&
        current==sourcePair(readableText(),transcript,draftLanguage)
    val raw=when{
        reviewed->current
        current.isEmpty()->withoutLoops(summary)
        originals->withoutLoops(current)
        else->readableDraft(current)
    }
    val ar=raw.ifBlank{note}.any{it in '\u0621'..'\u06ff'}
    fun pick(en:String,arabic:String)=if(ar)arabic else en
    if(reviewed)return StudyNote(pick("Reviewed note","ملاحظة معتمدة"),"",raw,ar)
    if(current.isBlank() || originals){
        val title=when {
            originals->pick("Source text","نص المصدر")
            raw.isNotBlank()->pick("Transcript excerpt","مقتطف من التفريغ")
            else->""
        }
        val warning=if(drafts && !approved)pick("No current AI note · check source","لا توجد صياغة حالية · راجع المصدر") else ""
        return StudyNote(title,warning,raw,ar)
    }
    val source=readableText()+"\n"+transcript
    val flags=review(this,raw,draftLanguage)
    val risk=protectSources(readableText(),transcript) || uncertainPair(readableText(),transcript)
    val warnings=mutableListOf<String>()
    // Omit only the lines with unsupported values. Do not convert an unverified
    // dose into an apparently valid one or replace the entire note.
    val body=if(flags.added.isEmpty())raw else {
        warnings+=pick("Lines with unverified numbers hidden","حُجبت أسطر فيها أرقام غير موثّقة")
        raw.lines().filterNot{line->valuesIn(line).any{it in flags.added}}.joinToString("\n").trim()
    }
    when {
        painConflict(source,raw) || cues(source).drop(1)!=cues(raw).drop(1)->
            warnings+=pick("Check pain and laterality","تحقّق من الألم والجهة")
        flags.meaningCheck->warnings+=pick("Check negation","راجع النفي")
    }
    if(risk || transcript.contains("⚠") || flags.diverge || flags.languageMismatch)
        warnings+=pick("Compare slide and audio","قارن بالشريحة والصوت")
    val title=if(body.isNotBlank())pick("AI draft · unreviewed","مسودة ذكية غير مراجعة")
        else pick("Transcript excerpt · review draft in app","راجع المسودة في التطبيق")
    return StudyNote(title,warnings.joinToString(" · "),body.ifBlank{withoutLoops(summary)},ar)
}
internal fun Slide.studyCopy(drafts:Boolean)=studyNote(drafts).text(time,note)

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

// A logical replacement on top of reordered Arabic glyphs causes double
// reversal in MuPDF. Preserve ActualText when the font dropped characters.
internal fun needsActualText(logical:String,encoded:String)=
 !arabicRun.containsMatchIn(logical) || encoded!=pdfGlyphs(logical)
