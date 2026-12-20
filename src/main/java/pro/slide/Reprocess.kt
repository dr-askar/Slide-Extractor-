package pro.slide

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.CancellationException

internal const val BREAK_FLAG="Meeting interval · "
internal fun meetingOnly(a:IntArray,rgb:IntArray,aspect:Float):Boolean{
    var dark=0;var vivid=0;var bright=0
    for(y in 15 until 126 step 2)for(x in 50 until 265 step 2){
        val i=y*W+x
        if(a[i]<60)dark++
        if(a[i]>210)bright++
        val p=rgb[i]
        val r=p shr 16 and 255;val g=p shr 8 and 255;val b=p and 255
        if(maxOf(r,g,b)-minOf(r,g,b)>28)vivid++
    }
    val n=56*108
    val gutter=(55..104).count{a[it*W+25]<18 && a[it*W+294]<18}
    // Dark portrait waiting rooms and grey Zoom control panels. Leave
    // dark images with colour or a visible shared desktop in the deck.
    return if(aspect<1.5f)dark>n*.65 && bright<n*.04 && vivid<n*.14
    else dark>n*.76 && bright<n*.015 && vivid<n*.035 &&
        (gutter<15 || dark>n*.88 || (5..24).count{a[it*W+160]<50}>16)
}

private fun editorBar(rgb:IntArray?):Boolean{
    if(rgb==null)return false
    return (50..232 step 3).count{x->
        val p=rgb[4*W+x]
        (p shr 16 and 255)>135 && (p shr 8 and 255)<125 && (p and 255)<120
    }>42 && (50..232 step 3).count{x->(rgb[21*W+x] and 255)>160}>35
}

private fun sameEditorFrame(a:IntArray,b:IntArray,ca:IntArray?,cb:IntArray?):Boolean{
    if(ca==null || cb==null || !(editorBar(ca)||editorBar(cb)))return false
    fun overlay(f:IntArray)= (98..119).count{y->(95..207).count{x->f[y*W+x]<105}>92}>=5
    val end=if(overlay(a)||overlay(b))92 else 120
    var changes=0;var edges=0
    for(y in 34 until end)for(x in 95..247){
        val i=y*W+x
        if(kotlin.math.abs(a[i]-a[i-1])>35)edges++
        val u=ca[i];val v=cb[i]
        if(kotlin.math.abs(a[i]-b[i])>36 || kotlin.math.abs((u shr 16 and 255)-(v shr 16 and 255))>48 ||
           kotlin.math.abs((u and 255)-(v and 255))>48)if(++changes>12)return false
    }
    return edges>100
}



internal class ReviewFrames(private val zoom:Boolean){
    private data class Frame(val id:Long,val pixels:IntArray,val area:Region?,val band:Int,val aspect:Float,val rgb:IntArray?)
    private val recent=ArrayList<Frame>()
    fun reset(){recent.clear()}
    fun match(id:Long,a:IntArray,aspect:Float,rgb:IntArray?=null):Long?{
        val area=if(zoom)zoomShare(a,aspect)?.takeIf{it.zoomTile} else null
        val band=if(area!=null)minOf(zoomBand(a),ccTop(a)) else H
        val now=Frame(id,a,area,band,aspect,rgb)
        for(old in recent.asReversed()){
            if(kotlin.math.abs(aspect-old.aspect)>.015f)continue
            val r=if(area!=null && old.area!=null && kotlin.math.abs(area.left-old.area.left)<=3)
                area.copy(left=maxOf(area.left,old.area.left),right=minOf(area.right,old.area.right),bottom=minOf(band,old.band))
            else Region()
            if(zoom && (old.area!=null || area!=null) && aspect>1.95f){
                if(sameEditorFrame(old.pixels,a,old.rgb,rgb))return old.id
                if(sameUnderControls(old.pixels,a,old.rgb,rgb))return old.id
            }
            val d=compare(old.pixels,a,r)
            if(!d.changed && (r.zoomTile || d.ratio<.0004 && d.structural<.002 && d.peak<7)){
                if(rgb!=null && old.rgb!=null){
                    var color=0
                    for(i in rgb.indices){
                        if(!r.active(i%W,i/W) || kotlin.math.abs(a[i]-old.pixels[i])>18)continue
                        val u=rgb[i];val v=old.rgb[i]
                        if(kotlin.math.abs((u shr 16 and 255)-(v shr 16 and 255))>55 ||
                            kotlin.math.abs((u and 255)-(v and 255))>55)color++
                        if(color>24)break
                    }
                    if(color>24)continue
                }
                recent.remove(old);recent.add(old)
                return old.id
            }
        }
        recent.add(now)
        if(recent.size>12)recent.removeAt(0)
        return null
    }
}


private fun sameUnderControls(a:IntArray,b:IntArray,ca:IntArray?,cb:IntArray?):Boolean{
    if(ca==null || cb==null)return false
    fun bar(f:IntArray)=(3..18).count{y->(55..240 step 3).count{x->f[y*W+x]<55}>52}>11
    fun toast(f:IntArray)=(95..120).count{y->(95..207).count{x->f[y*W+x]<105}>92}>=5
    val menu=bar(a)!=bar(b)
    if(!menu && toast(a)==toast(b))return false
    var edges=0;var changes=0
    for(y in (if(menu)34 else 9)..91)for(x in 54..247){
        val i=y*W+x
        if(kotlin.math.abs(a[i]-a[i-1])>35)edges++
        if(kotlin.math.abs(a[i]-b[i])>36 || kotlin.math.abs((ca[i] and 255)-(cb[i] and 255))>55 ||
            kotlin.math.abs((ca[i] shr 16 and 255)-(cb[i] shr 16 and 255))>55)if(++changes>8)return false
    }
    return edges>100
}

internal fun Slide.meetingInterval()=flag.startsWith(BREAK_FLAG)
internal const val REVIEW_REPEAT="Review repeat · "
internal fun Slide.reviewRepeat()=hidden && repeatOf!=0L && flag.startsWith(REVIEW_REPEAT)

internal fun reviewRows(all:List<Slide>,zoom:Boolean,stop:()->Boolean={false}):List<Slide>{
    val frames=ReviewFrames(zoom)
    val existing=all.filter{it.hidden && it.repeatOf>0 && !it.reviewRepeat()}.mapTo(HashSet()){it.repeatOf}
    var interval=0L
    val owners=HashMap<Long,Long>()
    val staged=all.map{s->
        if(stop())throw CancellationException("Paused")
        if(s.hidden)return@map s
        if(s.approved || s.note.isNotBlank() || s.discussion || s.quality<0 || s.id in existing){
            interval=0L;frames.reset()
            return@map s
        }
        val raw=BitmapFactory.decodeFile(s.path,BitmapFactory.Options().apply{inSampleSize=4})
        if(raw==null){interval=0L;frames.reset();return@map s}
        val aspect=raw.width.toFloat()/raw.height
        val b=Bitmap.createScaledBitmap(raw,W,H,true)
        val rgb=IntArray(N)
        b.getPixels(rgb,0,W,0,0,W,H)
        if(b!==raw)b.recycle()
        raw.recycle()
        val a=IntArray(N){i->
            val v=rgb[i]
            (77*(v shr 16 and 255)+150*(v shr 8 and 255)+29*(v and 255)) shr 8
        }
        val side=zoom && (s.meetingInterval() || meetingOnly(a,rgb,aspect))
        if(side && interval==0L){
            interval=s.id
            return@map if(s.meetingInterval())s else s.copy(flag=BREAK_FLAG+s.flag)
        }
        if(!side)interval=0L
        val owner=if(side)interval else frames.match(s.id,a,aspect,rgb)
        if(owner==null)s else{
            owners[s.id]=owner
            s.copy(hidden=true,repeatOf=owner,flag=REVIEW_REPEAT+s.flag.removePrefix(BREAK_FLAG))
        }
    }
    // A previous review can already have attached timed passages to a
    // newly merged owner. Redirect those passages without nesting groups.
    return staged.map{s->
        val parent=owners[s.repeatOf]
        if(parent!=null && s.reviewRepeat())s.copy(repeatOf=parent) else s
    }
}
internal fun reviewCards(rows:List<Slide>):List<Slide>{
    val byOwner=rows.filter{it.hidden && it.repeatOf>0}.groupBy{it.repeatOf}
    return rows.filterNot{it.hidden}.map{s->
        val children=byOwner[s.id].orEmpty()
        val merged=s.withRepeats(children)
        if(children.any{it.reviewRepeat()})merged.copy(draft="",sourceKey="",approved=false) else merged
    }
}
