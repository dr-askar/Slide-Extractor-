package pro.slide

import kotlin.math.*

// Extractive TextRank over sentences. The selected text always occurs in the source.
fun highlights(transcript:String,ocr:String):String {
 val parts=transcript.split(Regex("""(?<=[.!?؟。])\s+|\n+"""))
   .map{it.trim()}.filter{it.isNotEmpty()}.flatMap{
      if(it.length<380)listOf(it) else it.split(' ').chunked(36).map{words->words.joinToString(" ")}
   }.distinctBy{normalize(it)}.take(160)
 if(parts.size<=2)return parts.joinToString("\n")
 val stop=setOf("the","and","for","that","this","are","with","der","die","das","und","ist","من","على","هذا","التي","في","كان")
 fun terms(s:String)=tokens(normalize(s)).filter{it.length>1 && it !in stop}.toSet()
 val words=parts.map(::terms)
 val key=terms(ocr)
 val freq=words.flatten().groupingBy{it}.eachCount()
 fun weight(w:String)=ln((parts.size+1.0)/(1+freq.getOrDefault(w,0)))+1
 fun sim(a:Set<String>,b:Set<String>):Double{
   if(a.isEmpty()||b.isEmpty())return 0.0
   return a.intersect(b).sumOf(::weight)/sqrt(a.sumOf(::weight)*b.sumOf(::weight))
 }
 val n=parts.size
 val graph=Array(n){i->DoubleArray(n){j->if(i==j)0.0 else sim(words[i],words[j])}}
 val sums=graph.map{it.sum().coerceAtLeast(.0001)}
 var ranks=DoubleArray(n){1.0/n}
 repeat(16){
   ranks=DoubleArray(n){i->.15/n+.85*parts.indices.sumOf{j->graph[j][i]*ranks[j]/sums[j]}}
 }
 val selected=mutableListOf<Int>()
 val order=parts.indices.sortedByDescending{i->ranks[i]*n+1.8*sim(words[i],key)+if(words[i].any{w->w.any(Char::isDigit)}) .12 else 0.0}
 for(i in order){
   if(selected.none{graph[i][it]>.78})selected+=i
   if(selected.size>=min(3, (n+1)/2))break
 }
 return selected.sorted().joinToString("\n"){parts[it]}
}

// Look for a large rectangular panel with sustained contrast against its surroundings.
// The returned coordinates always refer to the unmodified source.
fun panel(a:IntArray,aspect:Float):List<Float> {
 fun line(y:Int):Boolean {
    var light=0; var dark=0
    for(x in 0 until W){
       val v=a[y*W+x]
       if(v>210)light++ else if(v<34)dark++
    }
    return light>W*.55 || dark>W*.82
 }
 var best=0.0
 var rect=full
 for(dark in listOf(false,true)){
    fun inside(v:Int)=if(dark)v<32 else v>205
    val rows=IntArray(H){y->(0 until W).count{inside(a[y*W+it])}}
    val valid=BooleanArray(H){rows[it]>=W*.48}
    var y=0
    while(y<H){
       if(!valid[y]){y++;continue}
       val top=y
       var end=y
       while(y<H && y-end<4){if(valid[y])end=y;y++}
       val h=end-top+1
       if(h<12)continue
       val cols=IntArray(W){x->(top..end).count{inside(a[it*W+x])}}
       val l=cols.indexOfFirst{it>h*.55}
       val r=cols.indexOfLast{it>h*.55}
       if(l<0||r-l<.47*W)continue
       // A paragraph can split one white slide into separate bright runs.
       if(!dark && (top>=5 || end<H-5)){
          fun continues(ys:IntRange):Boolean{
             var matches=0
             for(row in ys){
                if((l..r).count{inside(a[row*W+it])}>(r-l)*.65 && ++matches>=3)return true
             }
             return false
          }
          if(continues(0 until top-1) || continues(end+2 until H))continue
       }
       val ratio=(r-l+1).toDouble()/W*H/h*aspect
       if(ratio !in 1.05..2.35 && !(ratio in 2.35..3.2 && top>H/5 && end<H*4/5 && r-l>W*.95))continue
       val area=(r-l+1)*h.toDouble()/N
       if(area>.968)continue
       var edges=0
       for(j in top..end)for(i in l+1..r)
         if(abs(a[j*W+i]-a[j*W+i-1])>42)edges++
       if(edges<16)continue
       val score=area+min(.3,edges/3000.0)-.16*abs(ratio-1.6)
       if(score>best){
         best=score
         val x0=max(0,l-2).toFloat()/W;val x1=min(W,r+3).toFloat()/W
         val y0=max(0,top-1).toFloat()/H;val y1=min(H,end+2).toFloat()/H
         rect=listOf(x0,y0,x1,y0,x1,y1,x0,y1)
       }
    }
 }
 if(rect!=full)return rect
 // Letterboxing around slides with a photographic background.
 val t=(0 until H).firstOrNull{!line(it)}?:return full
 val b=(H-1 downTo 0).first{!line(it)}
 if(t>=5 && b<H-5 && b-t>=H*.32 && (0 until t).all{a[it*W]<25}
    && (b+1 until H).all{a[it*W]<25} && aspect*H/(b-t) in 1.15..2.1){
    val u=(t-1).toFloat()/H;val v=(b+2).toFloat()/H
    return listOf(0f,u,1f,u,1f,v,0f,v)
 }
 return full
}
