package pro.slide

import kotlin.math.abs

// Look for a framed corner tile with a persistent badge and a moving interior.
// Work in the same coordinates as the gate. A single still is insufficient.
data class Inset(val left:Int,val top:Int,val right:Int,val bottom:Int){
 fun clear(a:IntArray){
    for(y in top until bottom)a.fill(255,y*W+left,y*W+right)
 }
}

fun speakerTile(a:IntArray,b:IntArray):Inset? {
 for(right in listOf(true,false))for(bottom in listOf(false,true)){
    fun at(x:Int,y:Int)=(if(bottom)H-1-y else y)*W+(if(right)W-1-x else x)
    fun edge(i:Int,j:Int)=abs(a[i]-a[j])>14 && abs(b[i]-b[j])>14
    for(w in 40..78){
       val expected=w*H/W
       if((0 until expected).count{edge(at(w,it),at(w-1,it))}<expected*.66)continue
       val h=(expected-3..expected+6).lastOrNull{y->
           (0 until w).count{edge(at(it,y),at(it,y-1))}>=w*.32
       }?:continue
       var changed=0;var fixedDetail=0
       for(y in 1 until h-1)for(x in 1 until w-1){
          val i=at(x,y)
          if(abs(a[i]-b[i])>18)changed++
          else if(abs(a[i]-b[i])<9 && edge(i,at(x-1,y)))fixedDetail++
       }
       if(changed<12 || fixedDetail<18)continue
       return Inset(if(right)W-w-1 else 0,if(bottom)H-h-1 else 0,
          if(right)W else w+1,if(bottom)H else h+1)
    }
 }
 return null
}

fun darkFrame(a:IntArray,tile:Inset?):Boolean {
 var bright=0
 for(i in a.indices)if(a[i]>40){
   if(tile!=null && i%W in tile.left until tile.right && i/W in tile.top until tile.bottom)continue
   if(++bright>=N/500)return false
 }
 return true
}

// Later returns to a slide start a new interval. Never collect unrelated
// intervening speech into its first appearance.
fun speechIntervals(list:List<Slide>):List<List<Slide>> {
 val groups=mutableListOf<MutableList<Slide>>()
 for(s in list){
    val first=groups.lastOrNull()?.first()
    if(first!=null && s.hidden && s.repeatOf>0 && s.repeatOf==first.id &&
       s.spoken==first.spoken && s.transcript.isBlank() && !s.spoken)groups.last().add(s)
    else groups.add(mutableListOf(s))
 }
 return groups
}
