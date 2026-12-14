package pro.slide

import android.content.Context
import android.graphics.BitmapFactory

// Live capture cannot back-pressure the external player. Keep only the best
// frame for each stable state, close the projection, then do the expensive OCR.
fun readCaptured(c:Context,p:Project,db:Store,keep:()->Boolean,progress:(String)->Unit){
 val items=db.timeline(p.id)
 if(items.isEmpty())return
 var previous:Slide?=null
 var pixels:IntArray?=null
 fun small(s:Slide):IntArray{
    val src=BitmapFactory.decodeFile(s.path,BitmapFactory.Options().apply{inSampleSize=2})
    val b=warp(src,s.crop.quad())
    return try{signature(b)}finally{b.recycle()}
 }
 Reader(c,p.language).use{reader->
   for((i,slide) in items.withIndex()){
      if(!keep()){
        db.save(p.copy(state="OCR paused"))
        return
      }
      if(slide.quality>=0){previous=slide;continue}
      val state=p.copy(state="OCR · "+(i+1)+" / "+items.size)
      progress(state.state)
      val b=rendered(slide)
      var current:Slide
      val signature=try{
        current=reader.scan(b,slide)
        signature(b)
      }finally{b.recycle()}
      val last=previous
      val merge=p.collapse && last!=null && buildAllowed(last.text,current.text,compare(pixels?:small(last),signature))
      if(merge)current=current.copy(flag="Final build")
      previous=db.commit(state,current,if(merge)last?.copy(hidden=true,flag="Build step") else null)
      pixels=signature
   }
 }
 db.save(p.copy(state="Complete"))
}
