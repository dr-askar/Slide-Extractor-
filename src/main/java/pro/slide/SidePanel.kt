package pro.slide

import kotlin.math.abs

// Detect a detached video tile on a neutral canvas. Refuse a side containing
// more than one occupied vertical band or content beyond the proposed tile.
internal fun detached(a:IntArray):Region? {
 for(right in listOf(true,false)){
    fun at(x:Int,y:Int)=a[y*W+if(right)x else W-1-x]
    val bg=at(W-2,2)
    if(bg in 36..219)continue
    fun occupied(x:Int,y:Int)=abs(at(x,y)-bg)>26
    var gutter=-1
    for(x in 254 downTo 197){
       if((0 until H).count{occupied(x,it)}==0 &&
          (0 until H).none{occupied(x-1,it)}){
           gutter=x;break
       }
    }
    if(gutter<0)continue
    // Find the inner edge past any unused canvas.
    val start=(gutter+1 until W).firstOrNull{x->(0 until H).count{occupied(x,it)}>12}?:continue
    if(start>256)continue
    val band=(0 until H).filter{y->(start until W).count{occupied(it,y)}>=10}
    if(band.isEmpty())continue
    val h=band.last()-band.first()+1
    if(h !in 30..85 || band.size<h*.85 || h.toDouble()/(W-start) !in 0.36..0.82)continue
    val end=(W-1 downTo start).firstOrNull{x->band.count{occupied(x,it)}>h*.22}?:continue
    if(end<W-14 || end-start<60)continue
    if((0 until H).any{y-> y !in band.first()-2..band.last()+2 && (start until W).any{occupied(it,y)}})continue
    if((0 until H step 3).count{y->(5 until gutter step 4).any{occupied(it,y)}}<6)continue
    return if(right)Region(right=gutter) else Region(left=W-gutter)
 }
 return null
}

// Restrict comparison only when both images have the same separator
// and changes are confined to the detached panel.
internal fun sideMotion(a:IntArray,b:IntArray):Region?{
    val r=detached(b)?:return null
    if(detached(a)!=r)return null
    var moved=0
    for(i in a.indices)if(abs(a[i]-b[i])>26){
        if(i%W in r.left until r.right)return null
        moved++
    }
    return r.takeIf{moved>=12}
}
