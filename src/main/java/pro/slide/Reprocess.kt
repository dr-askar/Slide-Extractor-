package pro.slide

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.CancellationException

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
        if(recent.size>8)recent.removeAt(0)
        return null
    }
}

internal const val REVIEW_REPEAT="Review repeat · "
internal fun Slide.reviewRepeat()=hidden && repeatOf!=0L && flag.startsWith(REVIEW_REPEAT)

internal fun reviewRows(all:List<Slide>,zoom:Boolean,stop:()->Boolean={false}):List<Slide>{
    val frames=ReviewFrames(zoom)
    val existing=all.filter{it.hidden && it.repeatOf>0}.mapTo(HashSet()){it.repeatOf}
    return all.map{s->
        if(stop())throw CancellationException("Paused")
        if(s.hidden)return@map s
        if(s.approved || s.note.isNotBlank() || s.discussion || s.quality<0){
            frames.reset()
            return@map s
        }
        val raw=BitmapFactory.decodeFile(s.path,BitmapFactory.Options().apply{inSampleSize=4})
        if(raw==null){frames.reset();return@map s}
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
        val owner=frames.match(s.id,a,aspect,rgb)
        if(owner==null || s.id in existing)s
        else s.copy(hidden=true,repeatOf=owner,flag=REVIEW_REPEAT+s.flag)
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
