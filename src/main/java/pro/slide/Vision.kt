package pro.slide

import kotlin.math.*

const val W=320
const val H=180
const val N=W*H
data class Region(val left:Int=0,val right:Int=W,val mask:Long=0,val top:Int=0,val bottom:Int=H,val floating:Boolean=false,val zoomTile:Boolean=false) {
 fun active(x:Int,y:Int):Boolean {
    val cell=(y*8/H)*8+x*8/W
    if(zoomTile && x>=248 && y<61)return false
    return x in left until right && y in top until bottom && (mask and (1L shl cell))==0L
 }
}
data class Diff(val ratio:Double,val structural:Double,val gained:Int,val lost:Int,val peak:Int) {
 val changed get()=ratio>.008 || structural>.014 || (peak>=24 && gained+lost>=16)
 val additive get()=gained>35 && lost<gained*.20 && ratio<.26
}

// Fixed-size luma arrays, local structural similarity and edge changes.
fun compare(a:IntArray,b:IntArray,r:Region=Region()):Diff {
 var count=0; var total=0; var plus=0; var minus=0; var peak=0
 // Detect a screen-share label extending out of the left gutter.
 // Only ignore its own rows, and only while either image contains it.
 fun label(frame:IntArray,y:Int):Boolean{
    var hits=0
    for(x in 24 until r.left-3)if(frame[y*W+x]>48 && ++hits>=3)return true
    return false
 }
 val overlay=if(r.floating)BooleanArray(H){y->
    y in 139..159 && (y-2..y+2).any{label(a,it)||label(b,it)}
 }else null
 // A two-line meeting toast may overlap the deck above the CC panel.
 fun toast(f:IntArray):Boolean {
    var rows=0
    for(y in 96..121){
       var dark=0
       for(x in 100..191)if(f[y*W+x]<108)dark++
       rows=if(dark>=86)rows+1 else 0
       if(rows==3 && y>=101){
          var edge=0
          for(x in 100..191)if(f[(y-5)*W+x]-f[y*W+x]>80)edge++
          if(edge>=30)return true
       }
    }
    return false
 }
 val chat=r.zoomTile && (toast(a)||toast(b))
 var distance=0.0
 for(by in 0 until H step 12) for(bx in 0 until W step 16){
    var sx=0.0; var sy=0.0; var xx=0.0; var yy=0.0; var xy=0.0
    var m=0; var d=0
    for(y in by until by+12) for(x in bx until bx+16){
       if(!r.active(x,y) || (chat && y>=93 && x in 69..251) || (overlay!=null && x<W/2 && overlay[y])) continue
       val i=y*W+x; val u=a[i]; val v=b[i]
       sx+=u; sy+=v; xx+=u*u; yy+=v*v; xy+=u*v; m++
       if(abs(u-v)>32) d++
       if(x>0 && y>0){
          val e1=abs(u-a[i-1])+abs(u-a[i-W])
          val e2=abs(v-b[i-1])+abs(v-b[i-W])
          if(e2>60 && e1<24) plus++
          if(e1>60 && e2<24) minus++
       }
    }
    if(m==0) continue
    val ax=sx/m; val ay=sy/m
    val ssim=(2*ax*ay+6.5)*(2*(xy/m-ax*ay)+58.5) /
      ((ax*ax+ay*ay+6.5)*(xx/m-ax*ax+yy/m-ay*ay+58.5))
    distance+=(1-ssim)*m; count+=d; total+=m; peak=max(peak,d)
 }
 return Diff(count.toDouble()/max(total,1),distance/max(total,1),plus,minus,peak)
}

class Layout(private val webinar:Boolean=false) {
 private var side:Region?=null
 private val motion=DoubleArray(64)
 // A brief pause in the speaker's motion should not reveal a different
 // portrait to the gate. Reset immediately on a large layout switch.
 private val hold=IntArray(64)
 private var panelHold=0
 private var last:IntArray?=null
 private var ticks=0
 private var bounds=Region()
 fun read(frame:IntArray):Region {
   val prev=last
   last=frame
   if(prev==null) return bounds
   if(webinar){
     val held=side
     if(held!=null && detached(frame)==held)return held
     side=sideMotion(prev,frame)
     side?.let{return it}
   }
   val diff=IntArray(64)
   var moved=0
   for(i in frame.indices) if(abs(frame[i]-prev[i])>26){
      diff[(i/W*8/H)*8+i%W*8/W]++; moved++
   }
   if(moved>N*.35){
     motion.fill(0.0);hold.fill(0);panelHold=0;ticks=0;bounds=Region()
     return bounds
   }
   for(i in motion.indices) motion[i]=motion[i]*.80+if(diff[i]>24) .20 else 0.0
   ticks++
   if(ticks<4) return bounds
   var mask=0L
   for(i in motion.indices){
      val x=i%8; val y=i/8
      if((x<2||x>=6)&&(y<2||y>=6)&&motion[i]>.47)hold[i]=26
      else if(hold[i]>0)hold[i]--
      if(hold[i]>0)mask=mask or (1L shl i)
   }
   fun border(range:IntRange):Int? {
     var best=0; var result:Int?=null
     for(x in range){
       var hits=0
       for(y in 0 until H) if(abs(frame[y*W+x]-frame[y*W+x-1])>22) hits++
       if(hits>best && hits>H*.66){best=hits; result=x}
     }
     return result
   }
   val l=(0..7).count{motion[it*8]>.36 || motion[it*8+1]>.36}
   val r=(0..7).count{motion[it*8+7]>.36 || motion[it*8+6]>.36}
   if(l>=5 && r<3 || r>=5 && l<3)panelHold=22
   else if(panelHold>0)panelHold--
   bounds=when{
      l>=5 && r<3 -> Region(border(48..124)?:0,W,mask)
      r>=5 && l<3 -> Region(0,border(196..272)?:W,mask)
      l==0 && r==0 && panelHold==0 -> Region(mask=mask)
      else -> bounds.copy(mask=mask)
   }
   return bounds
 }
}

fun quality(a:IntArray,r:Region):Double {
 var sum=0.0
 for(i in W+1 until N-W-1 step 2) if(r.active(i%W,i/W)){
    val v=4*a[i]-a[i+1]-a[i-1]-a[i+W]-a[i-W]
    sum+=min(v*v,65536)
 }
 return sum/N
}

// Timestamp-based debounce. Ignore unstable cells until a candidate survives.
class Gate(private val delay:Long=680){
 var anchor:IntArray?=null
 private var proposed:IntArray?=null
 private var since=0L
 var startedAt=0L
   private set
 val probing get()=proposed!=null
 fun offer(a:IntArray,t:Long,r:Region):Diff? {
   val delta=anchor?.let{compare(it,a,r)}
   if(delta!=null && !delta.changed){ proposed=null; return null }
   val candidate=proposed
   if(candidate==null || compare(candidate,a,r).changed) {
     proposed=a; since=t; return null
   }
   if(t-since<delay) return null
   proposed=null
   startedAt=since
   anchor=a
   return delta?:Diff(1.0,1.0,0,0,0)
 }
}

fun tokens(text:String)=Regex("[\\p{L}\\p{N}]+(?:[.,]\\d+)?")
 .findAll(text.lowercase()).map{it.value}.toList()
fun buildAllowed(a:String,b:String,d:Diff):Boolean {
 if(!d.additive) return false
 val old=tokens(a); val now=tokens(b).toMutableList()
 if(old.size<2 || now.size<=old.size) return false
 if(old.filter{it.any(Char::isDigit)}!=now.filter{it.any(Char::isDigit)}) return false
 return old.count{now.remove(it)}>=old.size*.94
}

// Conservative proposal for a bright screen against a dark auditorium.
// Require sustained bright runs on each row, then check polygon coverage.
fun screenCorners(a:IntArray):List<Float>? {
 val border=ArrayList<Int>()
 for(y in 0 until H step 3)for(x in 0 until W step 3)
    if(x<8||x>=W-8||y<8||y>=H-8) border+=a[y*W+x]
 val dark=border.sorted()[border.size/2]
 val high=a.filterIndexed{i,_->i%13==0}.sorted().let{it[it.size*8/10]}
 if(high-dark<48)return null
 val threshold=(high+dark)/2
 val scores=DoubleArray(4){Double.NEGATIVE_INFINITY}
 val corners=MutableList(8){0f}
 var area=0
 for(y in 2 until H-2){
    var start=W;var end=0
    for(x in 2 until W-2) {
       val i=y*W+x
       if(a[i]<threshold||a[i-1]<threshold||a[i+1]<threshold||
           a[i-W]<threshold||a[i+W]<threshold)continue
       area++
       start=min(start,x);end=max(end,x)
    }
    if(end-start<W/5)continue
    for(k in 0..3){
       val left=k==0||k==3
       val x=if(left)start else end
       val u=x.toDouble()/W;val v=y.toDouble()/H
       val score=(if(left)-u else u)+(if(k<2)-v else v)
       if(score>scores[k]){
           scores[k]=score
           corners[2*k]=(u+if(left)-.012 else .012).toFloat().coerceIn(0f,1f)
           corners[2*k+1]=(v+if(k<2)-.018 else .018).toFloat().coerceIn(0f,1f)
       }
    }
 }
 var polygon=0f
 for(i in 0..3){
    val j=2*i;val k=(j+2)%8
    polygon+=corners[j]*corners[k+1]-corners[k]*corners[j+1]
 }
 polygon/=2
 return corners.takeIf{polygon in .22f.. .94f && area/(N*polygon)>.58f}
}

// Bound the top of a dark multi-line CC strip that straddles the lower
// quarter. Do not mask an isolated bullet or a bright clinical image.
internal fun ccTop(a:IntArray):Int {
    val end=3*H/4
    var top=end
    var inkRows=0
    var lastInk=-1
    for(y in H-1 downTo 3*H/5){
        var ink=0
        var dark=0
        var edges=0
        for(x in W/6 until W-W/6){
            val p=a[y*W+x]
            if(p<90)dark++
            if(p>165)ink++
            if(kotlin.math.abs(p-a[y*W+x-1])>60)edges++
        }
        if(dark<W*2/5 || ink !in 4..100 || edges<8)continue
        if(lastInk!=-1 && lastInk-y>16){
            if(top<end && inkRows>=4)break
            inkRows=0
        }
        if(inkRows==0 && y<end)break
        lastInk=y
        inkRows++
        top=y
    }
    return if(inkRows>=4 && top<end)maxOf(3*H/5,top-4) else end
}
internal class CaptionBoundary{
    private var previous=3*H/4
    private var anchor=3*H/4
    private var current=3*H/4
    fun read(a:IntArray):Int{
        current=minOf(ccTop(a),zoomBand(a))
        val limit=minOf(previous,anchor,current)
        previous=current
        return limit
    }
    fun accepted(){anchor=current}
}

// Zoom Android varies the height of its translucent caption panel even
// when the speaker line has no bright ink. Look for its broad dark edge.
internal fun zoomBand(a:IntArray):Int {
    fun dark(y:Int):Int {
        var n=0
        for(x in 54..265)if(a[y*W+x]<105)n++
        return n
    }
    for(y in 110..135){
        if(dark(y)>186 && dark(y+1)>186 && dark(y-3)<145 &&
           (y+2..y+17).count{dark(it)>165}>=10)return y-3
    }
    return 135
}

// A shared desktop in landscape with black gutters, Zoom controls on
// the left and a floating speaker overlapping the upper right corner.
internal fun zoomShare(a:IntArray,aspect:Float):Region? {
    if(aspect !in 1.95f..2.45f)return null
    fun lit(x:Int)=(56..106).count{a[it*W+x]>22}
    if(lit(29)>7 || lit(290)>7)return null
    val l=(31..55).firstOrNull{lit(it)>27}?:return null
    val r=(288 downTo 264).firstOrNull{lit(it)>27}?.plus(1)?:return null
    if(abs(l+r-W)>4)return null
    val tile=(10..46).count{y->(289..309).count{a[y*W+it]>13}>=12}>=18
    return Region(left=l+3,right=r-3,top=2,zoomTile=tile)
}
