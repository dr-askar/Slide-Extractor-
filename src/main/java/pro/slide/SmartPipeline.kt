package pro.slide

import android.content.Context
import android.content.Intent
import android.os.*
import kotlinx.coroutines.*
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext

// Only plain text + references. The inference thread never waits for the network.
// When the queue is full, the final database sweep picks up the remaining slides.
internal class SmartFeed {
    private val ready=LinkedBlockingQueue<NoteInput>(12)
    @Volatile private var closed=false
    @Volatile private var failed=false
    @Volatile var saved=0
    fun offer(raw:Slide,source:Slide){
        if(!closed && batchEligible(source))ready.offer(NoteInput(raw,source))
    }
    fun close(ok:Boolean){failed=!ok;closed=true}
    fun items(active:()->Boolean)=sequence {
        while(active() && !failed && (!closed || ready.isNotEmpty())){
            ready.poll(300,TimeUnit.MILLISECONDS)?.let{yield(it)}
        }
        if(failed)throw SmartPaused()
    }
}

private class SmartPaused:Exception()
internal fun aiFailure(e:Exception)=when((e as? ServiceError)?.status){
    401,403->"AI · Check account / تحقق من الحساب"
    402,429->"AI · Usage limit / راجع الرصيد أو حدود الاستخدام"
    400,404,422->"AI · Check model / تحقق من النموذج"
    else->"AI · Interrupted / انقطع الطلب، تابع لاحقاً"
}

// One network lane. On a new extraction this starts as soon as complete slide
// intervals are available. Repeated slides wait until ALL visits are aligned.
internal fun Context.smartNotes(p:Project,db:Store,job:Intent,context:CoroutineContext,
    feed:SmartFeed?,notify:(String)->Unit):String {
    check(BuildConfig.ASSISTED && job.getStringExtra("batch")=="smart")
    val keyId=requireNotNull(job.getStringExtra("account"))
    val model=requireNotNull(job.getStringExtra("model"))
    val lang=job.getStringExtra("lang")?:"source"
    val language=when(lang){"ar"->"Arabic";"en"->"English";"de"->"German";else->"the source language"}
    val scope=if(job.action!="batch")NoteScope.MISSING else
        NoteScope.entries.firstOrNull{it.name==job.getStringExtra("noteScope")}?:NoteScope.MISSING
    val grouped=job.getBooleanExtra("grouped",false)
    val power=getSystemService(PowerManager::class.java)
    val battery=getSystemService(BatteryManager::class.java)
    fun active()=!Processor.pause && context.isActive
    fun checkRun(){
        context.ensureActive()
        if(!active() || power.currentThermalStatus>=PowerManager.THERMAL_STATUS_SEVERE ||
            (!battery.isCharging && battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) in 1..14))throw SmartPaused()
    }
    var done=0
    var skipped=0
    var total=0
    val writer=SmartWriter(Metrics::groupResult) { text,multiple->
        checkRun()
        val key=currentKey(this,keyId)
        require(key.plan)
        checkRun()
        Metrics.smartRequest(multiple)
        val start=SystemClock.elapsedRealtime()
        try{planAnswer(key,model,language,text,multiple)}
        finally{Metrics.requestTime(SystemClock.elapsedRealtime()-start)}
    }
    fun process(items:Sequence<NoteInput>,early:Boolean){
        for(group in noteGroups(items,grouped)){
            checkRun()
            if(!early){
                val progress="ChatGPT · ${done+1} / $total"
                db.save(p.copy(state=progress));notify(progress)
            }
            writer.write(group){item,text->
                val unresolved=scope==NoteScope.REPAIR && item.source.currentDraft().isNotBlank() &&
                    review(item.source,readableDraft(text),lang).added.isNotEmpty()
                if(!unresolved && db.commitDraft(item.raw,item.source,text,lang)){
                    done++
                    feed?.saved=done
                    Metrics.savedDraft()
                }else skipped++
            }
        }
    }
    try{
        Metrics.stage(this,p.id,if(feed==null)"rewrite-smart" else "pipeline-smart",{!active()}){
            Metrics.smartSettings(grouped,lang,p.duration)
            if(feed!=null)process(feed.items(::active),true)
            checkRun()
            val all=db.timeline(p.id)
            val remaining=smartItems(all,scope)
            total=done+remaining.size
            process(remaining.asSequence(),false)
        }
    }catch(e:SmartPaused){return "AI paused · $done · متابعة لاحقاً"}
    catch(e:CancellationException){throw e}
    catch(e:Exception){return aiFailure(e)+" · $done"}
    return when{
        skipped>0->"AI · $done saved · $skipped skipped / لم تُستبدل"
        done==0->"AI · No pending text / لا نصوص معلّقة"
        else->"ChatGPT · ✓ $done"
    }
}
