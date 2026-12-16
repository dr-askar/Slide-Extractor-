package pro.slide

// Never replay consent, an export destination, or a request that could
// overwrite a user-edited draft. Local media can seek to its Room checkpoint.
internal fun canReplay(action:String?,projection:Boolean)=
   !projection && (action==null || action=="speech" || action=="read")

internal fun fastKey(id:Long)="quick_"+id
internal fun canSkipEnhancement(quick:Boolean,deep:Boolean,score:Int,text:String)=
   quick && !deep && score>=80 && text.count{it.isLetterOrDigit()}>=24 &&
      !Regex("[a-z]{16,}").containsMatchIn(text)

internal fun decodeWaitUs(queued:Int)=if(queued>0)0L else 5000L
internal fun sampleDelay(probing:Boolean,quick:Boolean)=when{
   probing->180L
   quick->900L
   else->500L
}
