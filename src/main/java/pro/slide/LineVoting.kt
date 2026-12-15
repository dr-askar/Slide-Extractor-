package pro.slide

// All boxes use slide coordinates, including the upsampled OCR passes.
// Select just one vote per segmentation mode to avoid duplicated lines.
data class Reading(val words:String,val left:Int,val top:Int,val right:Int,val bottom:Int,val confidence:Int){
    private fun coverage(other:Reading):Double{
        val x=(minOf(right,other.right)-maxOf(left,other.left)).coerceAtLeast(0)
        val y=(minOf(bottom,other.bottom)-maxOf(top,other.top)).coerceAtLeast(0)
        val area=(right-left)*(bottom-top)
        val area2=(other.right-other.left)*(other.bottom-other.top)
        return x*y/maxOf(1.0,area.toDouble(),area2.toDouble())
    }
    fun best(passes:List<List<Reading>>):Reading{
        if(confidence>=89 || words.length<3)return this
        val votes=passes.mapNotNull{lines->lines.maxByOrNull{coverage(it)}?.takeIf{coverage(it)>=.72}}
           .filter{eligible(words,it.words)}
        val (key,group)=votes.groupBy{it.words.trim().replace(Regex("""\s+""")," ")}
           .maxWithOrNull(compareBy<Map.Entry<String,List<Reading>>>{it.value.size}
               .thenBy{it.value.maxOf{line->line.confidence}})?:return this
        val best=group.maxOf{it.confidence}
        if(key==words)return this
        if(group.size>=2 && best>=maxOf(72,confidence+4) ||
            confidence<69 && best>=maxOf(88,confidence+17)){
            return copy(words=key,confidence=best)
        }
        return this
    }
}

private val units=Regex("""(?i)\b(?:mmhg|mg|[µμu]g|ml|mm|cm|[µμu]m|diopters?|وحدة|ملغ|مم)\b""")
fun eligible(old:String,next:String):Boolean{
    if(next.contains('\n') || !next.any{it.isLetter()} ||
       next.length.toDouble() !in old.length*.65..maxOf(12.0,old.length*1.6))return false
    fun measures(v:String)=units.findAll(v).map{it.value.lowercase()}.toList()
    return protectedTerms(old)==protectedTerms(next) && cues(old)==cues(next) &&
        measures(old)==measures(next) && valuesIn(old)==valuesIn(next)
}
