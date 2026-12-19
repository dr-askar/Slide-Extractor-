package pro.slide

import kotlin.math.abs

// Opt-in full-height slides on a black canvas with a detached moving speaker.
// Keep unrecognized side content visible. Coordinates refer to the raw frame.
internal class WebinarBounds {
    private data class Strip(val l:Int,val r:Int,val tile:Int,val h:Int)
    private var last:Strip?=null
    private var prev:IntArray?=null
    private var moving=false
    private var locked:Strip?=null
    private var quiet=0

    fun read(a:IntArray,aspect:Float):List<Float>? {
        val old=last
        val b=prev
        prev=a
        last=null
        val lock=locked
        locked=null
        if(aspect !in 1.48f..2.6f)return null
        val light=IntArray(W)
        for(i in a.indices)if(a[i]>50)light[i%W]++
        val l=light.indexOfFirst{it>=H*2/3}
        val r=light.indexOfLast{it>=H*2/3}+1
        if(l<0 || r-l !in W/2..W*4/5 || (r-l)*aspect/W !in 1.05f..1.9f)return null
        val leftRoom=l
        val rightRoom=W-r
        if(minOf(leftRoom,rightRoom)>W/6 || maxOf(leftRoom,rightRoom)<W/6)return null
        fun edge(x:Int)= (0 until 12).count{a[it*W+x]>50}>=7 &&
            (H-12 until H).count{a[it*W+x]>50}>=7
        if(!edge(l+2) || !edge(r-3))return null
        val onRight=rightRoom>leftRoom
        val room=maxOf(leftRoom,rightRoom)
        fun col(x:Int)=if(onRight)W-1-x else x
        val opposite=if(onRight)0 until l-3 else r+3 until W
        if(opposite.sumOf{light[it]}>24)return full
        val side=0 until room-3
        val width=(side.lastOrNull{light[col(it)]>=12}?:-1)+1
        // Preserve the learned slide edges even when the speaker changes
        // from portrait to landscape. Check the entire gutter on every frame.
        val aligned=lock!=null && abs(lock.l-l)<=2 && abs(lock.r-r)<=2 &&
            (lock.tile>0)==onRight
        if(aligned && lock!=null && room>=12){
            val limit=minOf(room-6,86)
            val outside=(0 until H).any{y->
                val start=if(y<minOf(60,lock.h+4))limit else 0
                (start until room-3).any{x->a[y*W+col(x)]>50}
            }
            if(!outside && width<=limit && (width>=24 || quiet<36)){
                quiet=if(width>=24)0 else quiet+1
                last=lock
                locked=lock
                moving=true
                return box(lock.l,lock.r)
            }
        }
        quiet=0
        if(width==0){
            if(side.sumOf{light[col(it)]}>24)return full
            moving=false
        }else{
            if(width !in 30..86 || room-width<6)return full
            var height=0
            var rows=0
            var stray=0
            for(y in 0 until H){
                var n=0
                for(x in side)if(a[y*W+col(x)]>50){
                    if(x>width+1 && (x>room-6 || x>width+20 || y<20))stray++ else n++
                }
                if(n>=10){height=y+1;rows++}else stray+=n
            }
            if(stray>32 || height !in 24..60 || rows<height-3 ||
                height.toFloat()/width !in .38f..1.04f)return full
            val strip=Strip(l,r,if(onRight)width else -width,height)
            last=strip
            val stable=old!=null && abs(strip.l-old.l)<=2 && abs(strip.r-old.r)<=2 &&
                abs(strip.tile-old.tile)<=3 && abs(strip.h-old.h)<=3
            if(!stable)moving=false
            if(!moving && stable && b!=null){
                var changes=0
                for(y in 2 until height-2)for(x in 2 until width-2){
                    val k=y*W+col(x)
                    if(abs(a[k]-b[k])>24)changes++
                }
                if(changes in 12..width*height/2)moving=true
            }
            if(!moving)return full
            locked=strip
        }
        return box(l,r)
    }
    private fun box(l:Int,r:Int):List<Float>{
        val x0=maxOf(0,l-3)/W.toFloat()
        val x1=minOf(W,r+3)/W.toFloat()
        return listOf(x0,0f,x1,0f,x1,1f,x0,1f)
    }
}

// A floating call tile can overlap the upper right edge of a centred slide.
// Learn the slide boundary from the body, not the tile. Use only on black
// canvases with a separate bright video rectangle and symmetric gutters.
internal class FloatingDeck {
    private var tileTop=0
    private var tileBottom=0
    private var saved:Region?=null
    fun detect(a:IntArray,aspect:Float):Region? {
        if(aspect !in 1.45f..2.45f)return null
        var first=-1;var last=-1;var rows=0
        for(y in 0 until H){
            var lit=0
            for(x in 270 until 306)if(a[y*W+x]>18)lit++
            if(lit>25){if(first<0)first=y;last=y;rows++}
        }
        if(first !in 7..47 || last>85 || rows !in 22..52 || last-first+1>rows+5)return null
        fun col(x:Int):Int{
            var n=0
            for(y in 85 until 135)if(a[y*W+x]>14)n++
            return n
        }
        val l=(24..100).firstOrNull{col(it)>=30}?:0
        val r=(W-1 downTo 220).firstOrNull{col(it)>=30}?.plus(1)?:0
        val known=saved
        val box=if(l in 52..80 && kotlin.math.abs(l+r-W)<=4 &&
            col(l+2)>32 && col(r-3)>32){
            // Snap edge jitter caused by compression.
            if(known!=null && kotlin.math.abs(known.left-l)<=2)known
            else Region(l,W-l,floating=true)
        }else known?:return null
        var stray=0
        for(y in 0 until H)for(x in 0 until W){
            if(x in box.left-3 until box.right+3)continue
            if(x>=box.right && y in first-4..last+4)continue
            if(x<24 || y in 142..155)continue
            if(a[y*W+x]>20 && ++stray>60)return null
        }
        // Verify a full-width floating tile, including its inner edge.
        var bright=0
        for(y in first..last)if(a[y*W+box.right+4]>18)bright++
        if(bright<rows*2/3)return null
        tileTop=first-2
        tileBottom=last+3
        saved=box
        return box
    }

    fun forGate(a:IntArray,box:Region):IntArray {
        val frame=a.clone()
        // The small overlap of the webcam must
        // not influence the debounce. Never modify the saved photograph.
        for(y in tileTop until tileBottom)frame.fill(0,y*W+box.right-6,(y+1)*W)
        return frame
    }
}
