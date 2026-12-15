package pro.slide

import android.app.ActivityManager
import android.content.Context
import android.os.*
import java.security.MessageDigest

fun Slide.sourceId():String {
    val digest=MessageDigest.getInstance("SHA-256")
    digest.update(text.toByteArray())
    digest.update(0.toByte())
    return digest.digest(transcript.toByteArray()).hex()
}
fun Slide.currentDraft()=draft.takeIf{it.isNotBlank() && sourceKey==sourceId()}.orEmpty()
fun Slide.approvedNote()=if(approved)currentDraft()else ""
fun Slide.canWrite()=text.count{it.isLetter()}>3 || transcript.count{it.isLetter()}>3

// Normalize decimal commas and Arabic digits for checking only. Never change
// the raw strings shown to the user or silently substitute a clinical value.
fun valuesIn(s:String):List<String>{
    val cleaned=cleanSource(s).map{if(it.isDigit())it.digitToInt().digitToChar()else it}.joinToString("")
      .replace('٫','.').replace('،',',').replace('−','-').replace('٪','%')
      .replace(Regex("""(?<=\d)\s+(?=%)"""),"")
    return Regex("""[<>≤≥±+-]?\d+(?:[.,]\d+)?%?""").findAll(cleaned)
        .map{it.value.replace(',','.')}.toList()
}

private val cueWords=listOf(
    Regex("""\b(no|not|never|without|nicht|kein(?:e|en|er|em|es)?|ohne|لا|لم|لن|ليس|دون|بدون|غير|ولا|ولم)\b"""),
    Regex("""\b(left|os|link(?:e|en|es|s)?|و?اليسرى|و?اليسار|و?الأيسر|يسرى)\b"""),
    Regex("""\b(right|od|recht(?:e|en|es|s)?|و?اليمنى|و?اليمين|و?الأيمن|يمنى)\b""")
)
private val accents=Regex("[ً-ٟـ]")
fun cues(s:String):List<Boolean>{
    val words=s.lowercase().replace(accents,"")
    return cueWords.map{it.containsMatchIn(words)}
}
fun Slide.readableText()=text.takeUnless{it==stamp(time)}.orEmpty()
data class Review(val added:Set<String>,val omitted:Set<String>,val diverge:Boolean,
   val languageMismatch:Boolean,val meaningCheck:Boolean)
fun review(s:Slide,draft:String,lang:String):Review{
    val a=valuesIn(s.readableText()).toSet()
    val b=valuesIn(s.transcript).toSet()
    val proposed=valuesIn(draft).toSet()
    val arabic=draft.count{it in '\u0600'..'\u06ff' && it.isLetter()}
    val mismatch=when(lang){"ar"->arabic<4;"de","en"->arabic>draft.count{it.isLetter()}/2;else->false}
    return Review(proposed-(a+b),(a+b)-proposed,a.isNotEmpty() && b.isNotEmpty() && a!=b,
       mismatch || strayScript(s.text+" "+s.transcript,draft,lang),
       cues(s.readableText()+" "+s.transcript)!=cues(draft))
}
fun Slide.revised(d:String,accept:Boolean):Slide{
    check(currentDraft().isNotBlank() && d.isNotBlank())
    require(!accept || review(this,d,draftLanguage).added.isEmpty())
    return copy(draft=d.trim(),approved=accept)
}

// Processing is intentionally a separate phase from video, OCR and Whisper.
fun writeNotes(c:Context,p:Project,db:Store,one:Long,language:String,keep:()->Boolean,notify:(String)->Unit){
    val model=checkNotNull(c.activeWriter()){"Install the local AI model first"}
    val all=db.timeline(p.id)
    val pending=all.filter{!it.hidden && (one<=0 || it.id==one)}.map{it to it.withRepeats(all)}
       .filter{(_,s)->s.canWrite() && (one>0 || s.currentDraft().isEmpty())}
    if(pending.isEmpty()){
       db.save(p.copy(state="AI · No pending drafts"))
       return
    }
    val power=c.getSystemService(PowerManager::class.java)
    val battery=c.getSystemService(BatteryManager::class.java)
    val am=c.getSystemService(ActivityManager::class.java)
    val memory=ActivityManager.MemoryInfo().also{am.getMemoryInfo(it)}
    check(!memory.lowMemory && memory.availMem>model.memoryRequired){"Low memory · close other apps and retry"}
    var checked=-2000L
    var stopped=""
    fun allowed():Boolean{
       if(!keep())stopped="AI paused"
       val now=SystemClock.elapsedRealtime()
       if(now-checked>=1200){
          checked=now
          if(power.currentThermalStatus>=PowerManager.THERMAL_STATUS_SEVERE)stopped="AI paused · cooling"
          if(!battery.isCharging && battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) in 1..14)
             stopped="AI paused · low battery"
          am.getMemoryInfo(memory)
          if(memory.lowMemory)stopped="AI paused · memory"
       }
       return stopped.isEmpty()
    }
    if(allowed())LocalWriter(model.file(c).absolutePath,::allowed).use{writer->
       for((i,pair) in pending.withIndex()){
          if(!allowed())break
          val (raw,source)=pair
          val state="AI · "+(i+1)+" / "+pending.size
          db.save(p.copy(state=state));notify(state)
          val lang=when{
             language!="source" -> language
             (source.transcript.ifBlank{source.readableText()}).count{it in '\u0600'..'\u06ff' && it.isLetter()}>=5 -> "ar"
             p.voice in listOf("en","de") -> p.voice
             else -> language
          }
          val result=writer.write(source.readableText(),source.transcript,lang)?:break
          if(!allowed())break
          db.write(raw.copy(draft=result,sourceKey=source.sourceId(),draftLanguage=lang,approved=false))
       }
    }
    db.save(p.copy(state=stopped.ifBlank{p.state.takeUnless{it.startsWith("AI ")}?:"Complete"}))
}

