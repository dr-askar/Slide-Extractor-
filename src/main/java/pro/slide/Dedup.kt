package pro.slide

import android.graphics.BitmapFactory
import org.json.JSONArray
import kotlin.math.*

// A term or a sign can change the meaning of an otherwise identical lecture slide.
private val critical=Regex("""[+−<>≥≤±%=/–-]|\p{N}+(?:[.,٫]\p{N}+)*|\b(?:od|os|ou|right|left|no|not|without|negative|positive|links|rechts|kein\w*|nicht|ohne|لا|ليس|لم|بدون|ايمن|ايسر|يمين|يسار)\b""")
internal fun protectedTerms(s:String)=critical.findAll(normalize(s)).map{it.value}.toList()

fun repeated(a:IntArray,b:IntArray,first:String,second:String):Boolean{
 if(cues(first)!=cues(second))return false
 if(protectedTerms(first)!=protectedTerms(second)){
    // Only standalone separators between identical non-numeric words.
    if(first.any(Char::isDigit) || second.any(Char::isDigit) || !a.contentEquals(b))return false
    fun words(value:String)=value.split(' ').filter{it.isNotBlank() && it!="-"}
    if(words(first)!=words(second) || words(first).size<2 ||
       listOf(first,second).any{it.trim().startsWith("-") || it.trim().endsWith("-")})return false
 }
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

class RecentSlides(private val auto:Boolean=true,private val detail:((Slide)->IntArray?)?=null){
 private val history=TileHistory()
 private val recent=ArrayDeque<Fingerprint>()
 fun match(s:Slide,pixels:IntArray,width:Int=W,height:Int=H,
           edit:(Slide)->Unit={}):Slide?{
   val frame=Fingerprint(s,pixels,width,height)
   val known=if(auto)history.add(pixels) else null
   var clean=s
   val owner=recent.lastOrNull{old->
      val direct=if(auto)speakerTile(old.pixels,frame.pixels) else null
      val tile=direct?.padded()?:known?.padded()?.takeIf{sameBackground(old.pixels,pixels,it) &&
         (framed(old.pixels,it) || framed(pixels,it))}
      if(tile==null)repeated(old.pixels,frame.pixels,old.slide.text,s.text)
      else {
         val first=old.outside(tile)
         val second=frame.outside(tile)
         val match=sameBody(old.pixels,frame.pixels,tile,first.text,second.text) ||
            (detail!=null && sameBackground(old.pixels,pixels,tile) &&
             sharedTitle(first.text,second.text) && detail.invoke(first)?.let{left->
                detail.invoke(second)?.let{right->colorMatch(left,right,tile,!comparableHeading(first.text,second.text))}
             }==true)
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
fun hideRepeats(db:Store,id:Long,discussion:Long?=null){

 val edits=mutableListOf<Slide>()
 val auto=db.project(id)?.auto==true
 var cache=RecentSlides(auto,::detailPixels)
 for(s in db.timeline(id)){
   if(s.time==discussion)cache=RecentSlides(auto,::detailPixels)
   if(s.hidden)continue
   val src=BitmapFactory.decodeFile(s.path,BitmapFactory.Options().apply{inSampleSize=2})?:continue
   val b=warp(src,s.crop.quad())
   val frame=try{Fingerprint(s,signature(b),b.width*2,b.height*2)}finally{b.recycle()}
   cache.match(s,frame.pixels,frame.width,frame.height){edits+=it}
 }
 if(edits.isNotEmpty())db.writeBatch(edits)
}

fun Slide.withRepeats(all:List<Slide>,summarize:Boolean=false):Slide{
 val others=all.filter{it.repeatOf==id && it.hidden && it.transcript.isNotBlank()}.sortedBy{it.time}
 if(others.isEmpty())return this
 fun combine(get:(Slide)->String)=(listOf(this)+others).filter{get(it).isNotBlank()}
    .joinToString("\n\n"){"["+stamp(it.time)+"] "+get(it)}
 val full=combine{it.transcript}
 val sentences=(listOf(this)+others).map{it.transcript.trim()}.filter{it.isNotBlank()}
 return copy(transcript=full,summary=if(summarize)highlights(sentences.joinToString("\n"),text)else combine{it.summary},spoken=true)
}

// A second colour check is reserved for matching headings and almost
// identical bodies with noisy OCR over a photo. Never bypass a changed
// measurement, negation or side in a readable line.
internal fun sharedTitle(a:String,b:String):Boolean {
 fun title(s:String)=s.lines().firstOrNull{line->line.count{it.isLetter()}>=9}?.trim()?.lowercase()
 val first=title(a)?:return false
 if(first!=title(b) || cues(a)!=cues(b))return false
 fun readable(s:String)=s.lines().filter{line->
    line.count{it.isLetter()}>=4 && line.any{it.isDigit()} ||
    Regex("""(?i)\b(?:mg|ml|mm|mmhg|od|os|ou|cm)\b""").containsMatchIn(line) ||
    line.contains('%')
 }.flatMap{protectedTerms(it)}
 return readable(a)==readable(b)
}

internal fun comparableHeading(a:String,b:String):Boolean {
 if(!sharedTitle(a,b))return false
 fun facts(s:String)=s.lines().filter{line->
    line.count{it.isLetter()}>=4 || line.trim().matches(Regex("""[+−-]?[0-9٠-٩]+(?:[.,][0-9٠-٩]+)?%?"""))
 }.flatMap{valuesIn(it)}
 return facts(a)==facts(b)
}

internal fun colorMatch(a:IntArray,b:IntArray,t:Inset,strict:Boolean=false):Boolean{
 if(a.size!=960*540 || a.size!=b.size)return false
 var changed=0
 var strong=0
 var total=0L
 for(y in 0 until 540)for(x in 0 until 960){
    if(y in t.top*3 until t.bottom*3 && x in t.left*3 until t.right*3)continue
    val i=y*960+x
    val l=a[i];val r=b[i]
    if(l==r)continue
    val delta=maxOf(abs((l and 255)-(r and 255)),
       abs((l shr 8 and 255)-(r shr 8 and 255)),abs((l shr 16 and 255)-(r shr 16 and 255)))
    if(strict && delta>40)return false
    total+=delta
    if(delta>40)changed++
    if(delta>80)strong++
    if(changed>340 || strong>95 || total>480000L)return false
 }
 return true
}

private fun detailPixels(s:Slide):IntArray?{
 val raw=BitmapFactory.decodeFile(s.path,BitmapFactory.Options().apply{inSampleSize=2})?:return null
 val b=warp(raw,s.crop.quad())
 val scaled=android.graphics.Bitmap.createScaledBitmap(b,960,540,true)
 if(b!==scaled)b.recycle()
 return try{IntArray(960*540).also{scaled.getPixels(it,0,960,0,0,960,540)}}finally{scaled.recycle()}
}
