package pro.slide

import android.content.*
import android.os.*
import kotlinx.coroutines.*

internal fun shouldSend(hybrid:Boolean,quality:Int,ocr:String,speech:String):Boolean{
    if(!hybrid)return true
    return (ocr.isNotBlank() && quality<65) || speech.contains("⚠") ||
        (ocr.isNotBlank() && speech.isNotBlank() && (protectSources(ocr,speech) || uncertainPair(ocr,speech)))
}
internal fun batchParts(text:String):List<String>{
    val parts=mutableListOf<String>()
    var at=0
    while(at<text.length){
        var end=minOf(at+11500,text.length)
        if(end<text.length){
            val gap=text.lastIndexOfAny(charArrayOf('\n',' '),end-1)
            if(gap-at>7000)end=gap+1
            if(text[end-1].isHighSurrogate())end--
        }
        parts.add(text.substring(at,end))
        at=end
    }
    return parts
}
internal fun fastPlanSpeech(mode:String?,fast:Boolean)=mode=="smart" && fast
internal fun batchEligible(s:Slide,replace:Boolean=false)=!s.hidden && !s.approved && (replace || s.currentDraft().isEmpty()) &&
    (s.readableText().isNotBlank() || s.transcript.isNotBlank())
internal suspend fun Context.batch(p:Project,db:Store,job:Intent,notify:(String)->Unit){
    val mode=job.getStringExtra("batch")?:return
    val lang=job.getStringExtra("lang")?:"source"
    val context=currentCoroutineContext()
    val active={ !Processor.pause && context.isActive }
    if(mode=="local"){
        writeNotes(this,p,db,0,lang,active,notify)
        return
    }
    check(BuildConfig.ASSISTED && mode in listOf("remote","hybrid","smart"))
    val keyId=requireNotNull(job.getStringExtra("account"))
    val model=requireNotNull(job.getStringExtra("model"))
    val language=when(lang){"ar"->"Arabic";"en"->"English";"de"->"German";else->"the source language"}
    val all=db.timeline(p.id)
    val replace=mode=="smart" && job.action=="batch" && job.getBooleanExtra("replaceDrafts",false)
    val pending=all.filterNot{it.hidden}.map{it to it.withRepeats(all)}.filter{batchEligible(it.second,replace)}
    val power=getSystemService(PowerManager::class.java)
    val battery=getSystemService(BatteryManager::class.java)
    fun allowed()=active() && power.currentThermalStatus<PowerManager.THERMAL_STATUS_SEVERE &&
        (battery.isCharging || battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) !in 1..14)
    var status=if(pending.isEmpty())"AI · No pending text / لا نصوص معلّقة" else "AI · Complete"
    try{
        Metrics.stage(this,p.id,"rewrite-$mode",{!active()}){
            for((i,pair) in pending.withIndex()){
                if(!allowed()){status="AI paused · متابعة لاحقاً";break}
                val (raw,s)=pair
                val ocr=s.readableText()
                val speech=s.transcript
                if(!shouldSend(mode=="hybrid",s.quality,ocr,speech))continue
                val progress=(if(mode=="smart")"ChatGPT" else "AI")+" · ${i+1} / ${pending.size}"
                db.save(p.copy(state=progress));notify(progress)
                val pieces=batchParts("OCR\n$ocr\n\nTranscript\n$speech")
                val result=mutableListOf<String>()
                for(piece in pieces){
                    context.ensureActive()
                    if(!allowed())break
                    val key=currentKey(this,keyId)
                    if(!allowed())break
                    check(mode!="smart" || key.plan)
                    Metrics.model()
                    val body=if(key.plan)planAnswer(key,model,language,piece)
                      else requestStudyBlocking(StudyQuery(Provider.valueOf(key.kind),model,StudyTask.NOTES,language,piece),key.secret,context).body
                    require(body.isNotBlank() && !promptEcho(body))
                    result.add(body)
                }
                if(result.size!=pieces.size){status="AI paused";break}
                if(db.slide(raw.id)==raw)db.write(raw.copy(draft=result.joinToString("\n\n"),sourceKey=s.sourceId(),
                    draftLanguage=lang,approved=false))
            }
        }
        if(mode=="hybrid" && allowed() && status=="AI · Complete" && pending.any{
            val s=it.second;!shouldSend(true,s.quality,s.readableText(),s.transcript)
        }){
            writeNotes(this,p.copy(state="Complete"),db,0,lang,::allowed,notify)
            return
        }
    }catch(e:CancellationException){throw e}
    catch(e:Exception){
        status=when((e as? ServiceError)?.status){
            401,403->"AI · Check account / تحقق من الحساب"
            402,429->"AI · Usage limit / راجع الرصيد أو حدود الاستخدام"
            400,404,422->"AI · Check model / تحقق من النموذج"
            else->"AI · Interrupted / انقطع الطلب، تابع لاحقاً"
        }
    }
    db.save(p.copy(state=status))
}
