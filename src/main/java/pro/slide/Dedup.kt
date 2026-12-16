package pro.slide

import android.graphics.BitmapFactory
import org.json.JSONArray
import kotlin.math.*

// A term or a sign can change the meaning of an otherwise identical lecture slide.
private val critical=Regex("""[+−<>≥≤±%=/–-]|\p{N}+(?:[.,٫]\p{N}+)*|\b(?:od|os|ou|right|left|no|not|without|negative|positive|links|rechts|kein\w*|nicht|ohne|لا|ليس|لم|بدون|ايمن|ايسر|يمين|يسار)\b""")
internal fun protectedTerms(s:String)=critical.findAll(normalize(s)).map{it.value}.toList()

fun repeated(a:IntArray,b:IntArray,first:String,second:String):Boolean{
 if(protectedTerms(first)!=protectedTerms(second) || cues(first)!=cues(second))return false
 val t1=tokens(normalize(first));val t2=tokens(normalize(second))
 val sameText=t1==t2 && t1.isNotEmpty()
 // Find a small global translation on a decimated grid before measuring
 // the full overlap. Saturating errors limits the influence of a pointer.
 var offset=0
 var best=Int.MAX_VALUE
 fun test(dx:Int,dy:Int){
    val k=dy*W+dx
    var cost=0
    for(y in 3 until H-3 step 4){
       for(x in 3 until W-3 step 4){
          val i=y*W+x
          cost+=min(abs(a[i]-b[i+k]),60)
       }
       if(cost>=best)return
    }
    if(cost<best){best=cost;offset=k}
 }
 test(0,0)
 if(best>1500)for(dy in -2..2)for(dx in -2..2)if(dx!=0||dy!=0)test(dx,dy)
 if(best>13500)return false
 val dx=Math.floorMod(offset+W/2,W)-W/2
 val dy=(offset-dx)/W
 var total=0;var strong=0;var peak=0;var sum=0L
 val blocks=IntArray(20*12)
 for(y in max(0,-dy) until min(H,H-dy)){
    for(x in max(0,-dx) until min(W,W-dx)){
       val i=y*W+x
       val change=abs(a[i]-b[i+offset])
       sum+=min(change,70)
       if(change>36){
         total++
         if(change>85)strong++
         val local=++blocks[(y/16)*20+x/16]
         peak=max(peak,local)
         if(peak>78 || total>640 || strong>230)return false
       }
    }
 }
 if(sum>N*5L)return false
 if(total<=9 && peak<=6)return true
 if(sameText)return true
 if(t1.isEmpty() || t2.isEmpty())return total<=55 && strong<=32 && peak<=28
 val common=t1.toSet().intersect(t2.toSet()).size
 val union=t1.toSet().union(t2.toSet()).size
 return common>=union*.9 && abs(t1.size-t2.size)<=2 && peak<=34 && total<=180
}

private data class Fingerprint(val slide:Slide,val pixels:IntArray,val width:Int,val height:Int){
 fun outside(tile:Inset):Slide{
    if(slide.boxes=="[]")return slide
    val lines=JSONArray(slide.boxes)
    if(lines.length()==0)return slide
    val kept=JSONArray()
    for(i in 0 until lines.length()){
       val row=lines.getJSONArray(i)
       val x=(row.getInt(1)+row.getInt(3))*W/(2*width)
       val y=(row.getInt(2)+row.getInt(4))*H/(2*height)
       if(x !in tile.left until tile.right || y !in tile.top until tile.bottom)kept.put(row)
    }
    if(kept.length()==lines.length())return slide
    val text=(0 until kept.length()).joinToString("\n"){kept.getJSONArray(it).getString(0)}
    return slide.copy(text=text,boxes=kept.toString())
 }
}

internal fun sameBody(a:IntArray,b:IntArray,tile:Inset,first:String,second:String):Boolean{
 val left=a.clone();val right=b.clone()
 tile.clear(left);tile.clear(right)
 return repeated(left,right,first,second)
}

class RecentSlides(private val auto:Boolean=true){
 private val recent=ArrayDeque<Fingerprint>()
 fun match(s:Slide,pixels:IntArray,width:Int=W,height:Int=H,
           edit:(Slide)->Unit={}):Slide?{
   val frame=Fingerprint(s,pixels,width,height)
   var clean=s
   val owner=recent.lastOrNull{old->
      val tile=if(auto)speakerTile(old.pixels,frame.pixels) else null
      if(tile==null)repeated(old.pixels,frame.pixels,old.slide.text,s.text)
      else {
         val first=old.outside(tile)
         val second=frame.outside(tile)
         val match=sameBody(old.pixels,frame.pixels,tile,first.text,second.text)
         if(match){
            clean=second
            if(first!==old.slide)edit(first)
         }
         match
      }
   }
   if(owner==null){
      if(recent.size>=20)recent.removeFirst()
      recent.addLast(frame)
   }else{
      recent.remove(owner)
      recent.addLast(owner)
      edit(clean.copy(hidden=true,repeatOf=owner.slide.id,flag="Repeat · "+stamp(owner.slide.time)))
   }
   return owner?.slide
 }
}

// No bitmaps or frame buffers are held between iterations. A repeat keeps
// its real timestamp so later speech is still assigned to the right topic.
fun hideRepeats(db:Store,id:Long){

 val edits=mutableListOf<Slide>()
 val cache=RecentSlides(db.project(id)?.auto==true)
 for(s in db.timeline(id)){
   if(s.hidden)continue
   val src=BitmapFactory.decodeFile(s.path,BitmapFactory.Options().apply{inSampleSize=2})?:continue
   val b=warp(src,s.crop.quad())
   val frame=try{Fingerprint(s,signature(b),b.width*2,b.height*2)}finally{b.recycle()}
   cache.match(s,frame.pixels,frame.width,frame.height){edits+=it}
 }
 if(edits.isNotEmpty())db.writeBatch(edits)
}

fun Slide.withRepeats(all:List<Slide>):Slide{
 val others=all.filter{it.repeatOf==id && it.hidden && it.transcript.isNotBlank()}.sortedBy{it.time}
 if(others.isEmpty())return this
 fun combine(get:(Slide)->String)=(listOf(this)+others).filter{get(it).isNotBlank()}
    .joinToString("\n\n"){"["+stamp(it.time)+"] "+get(it)}
 return copy(transcript=combine{it.transcript},summary=combine{it.summary},spoken=true)
}
