package pro.slide

// Work on copies only. Never change the transcript, its fingerprint, or a reviewed note.
// Suppress runs of identical words and short phrases, not isolated repetition or numbers.
private val runs=Regex("""[\p{L}\p{M}\p{N}]+""")
private val separators=Regex("""[\s،,.!?؟؛:;…]*""")
internal fun withoutLoops(raw:String):String {
    val hits=runs.findAll(raw).toList()
    if(hits.size<4)return raw
    val terms=hits.map{it.value.lowercase()}
    var start=0
    var i=0
    val result=StringBuilder()
    while(i<hits.size){
        var skip=0
        for(width in 1..6){
            val copies=when(width){1->4;2->4;else->3}
            if(i+width*copies>terms.size)break
            if((i until i+width).any{j->terms[j].any(Char::isDigit)})break
            var end=i+width
            while(end<terms.size && terms[end]==terms[end-width] &&
                separators.matches(raw.substring(hits[end-1].range.last+1,hits[end].range.first)))end++
            val n=(end-i)/width
            if(n>=copies){
                result.append(raw,start,hits[i+width-1].range.last+1).append(" […]")
                skip=width*n
                start=hits[i+skip-1].range.last+1
                break
            }
        }
        i+=maxOf(1,skip)
    }
    return if(start==0)raw else result.append(raw,start,raw.length).toString()
}

private val mdHeading=Regex("""^#{1,6}\s+""")
private val mdBullet=Regex("""^[-*+]\s+(?=[^\d])""")
private val mdStrong=Regex("""(\*\*|__)(.+?)\1""")
private val mdSingle=Regex("""(?<![\p{L}\p{N}])\*([^*\n]+)\*(?![\p{L}\p{N}])""")
private val blankLines=Regex("""\n{3,}""")
internal fun readableDraft(raw:String)=withoutLoops(raw).lineSequence().map{line->
    val body=line.trim().replace(mdHeading,"").replace(mdBullet,"• ")
    if(body.startsWith("```"))"" else body.replace(mdStrong,"$2").replace(mdSingle,"$1")
}.joinToString("\n").trim().replace(blankLines,"\n\n")
