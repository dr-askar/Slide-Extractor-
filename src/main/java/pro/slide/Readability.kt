package pro.slide

import android.graphics.*
import kotlin.math.*

// Scale for recognition only. Keep the photo, colour content and PDF image intact.
fun prepareText(b:Bitmap,w:Int,h:Int):Bitmap{
 val bins=IntArray(256)
 var count=0
 val stride=(max(b.width,b.height)/280).coerceAtLeast(1)
 for(y in 0 until b.height step stride)for(x in 0 until b.width step stride){
    val pixel=b.getPixel(x,y)
    val gray=(77*Color.red(pixel)+150*Color.green(pixel)+29*Color.blue(pixel)) shr 8
    bins[gray]++;count++
 }
 fun quantile(n:Int):Int{
    var hits=0
    for(i in bins.indices){hits+=bins[i];if(hits>n)return i}
    return 255
 }
 val lo=quantile(count/300);val hi=quantile(count-count/300-1)
 val center=if(hi-lo<12)127f else (lo+hi)*.5f
 val gain=if(hi-lo<12)1.3f else (285f/(hi-lo)).coerceIn(1.15f,6f)
 val dark=quantile(count/2)<center
 val scale=if(dark)-gain else gain
 val bias=127.5f-center*scale
 val mat=ColorMatrix(floatArrayOf(
    .299f*scale,.587f*scale,.114f*scale,0f,bias,
    .299f*scale,.587f*scale,.114f*scale,0f,bias,
    .299f*scale,.587f*scale,.114f*scale,0f,bias,
    0f,0f,0f,1f,0f))
 val out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
 out.eraseColor(Color.WHITE)
 Canvas(out).drawBitmap(b,null,Rect(0,0,w,h),Paint(Paint.FILTER_BITMAP_FLAG).apply{
    colorFilter=ColorMatrixColorFilter(mat)
 })
 // Mild unsharp mask with bounded overshoot, using only four scanlines.
 val lines=Array(3){IntArray(w)}
 val row=IntArray(w)
 for(y in 0 until h){
    out.getPixels(lines[y%3],0,w,0,y,w,1)
    if(y<2)continue
    val above=lines[(y+1)%3];val current=lines[(y+2)%3];val below=lines[y%3]
    row[0]=current[0];row[w-1]=current[w-1]
    for(x in 1 until w-1){
       val v=current[x] and 255
       val delta=4*v-(current[x-1] and 255)-(current[x+1] and 255)-(above[x] and 255)-(below[x] and 255)
       val u=(v+(delta/4).coerceIn(-36,36)).coerceIn(0,255)
       row[x]=Color.rgb(u,u,u)
    }
    out.setPixels(row,0,w,0,y-1,w,1)
 }
 return out
}

// A confident page result can still omit a full line of Arabic. Find ink
// rows independently and only offer separated, text-shaped bands to OCR.
fun textBands(b:Bitmap):List<Rect>{
 val w=b.width;val h=b.height
 val row=IntArray(w)
 val result=ArrayList<Rect>()
 val gap=(w/230).coerceIn(3,10)
 var left=w;var right=0;var top=-1;var last=0;var ink=0
 var changes=0
 fun finish(){
    if(top<0)return
    val height=last-top+1
    val width=right-left+1
    if(height in 12..200 && width>height*2 && width>56 && changes>=7
       && ink.toDouble()/(width*height) in .045.. .54){
       result+=Rect(left,top,right+1,last+1)
    }
    left=w;right=0;top=-1;ink=0;changes=0
 }
 for(y in 0 until h){
    b.getPixels(row,0,w,0,y,w,1)
    var a=w;var z=0;var dark=0;var count=0
    var prev=false
    for(x in 0 until w){
       val marked=(row[x] and 255)<145
       if(marked){
          if(!prev)count++
          a=min(x,a);z=x;dark++
       }
       prev=marked
    }
    if(dark>=max(4,w/350)){
       if(top<0)top=y
       last=y;ink+=dark
       left=min(left,a);right=max(right,z)
       changes=max(changes,count)
    }else if(top>=0 && y-last>gap)finish()
 }
 finish()
 return result
}
