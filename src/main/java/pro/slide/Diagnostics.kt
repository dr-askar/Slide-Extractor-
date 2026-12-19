package pro.slide

import android.content.Context
import android.os.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.material3.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

internal fun Context.metricsFile(id:Long)=File(folder(id),"performance.csv")

internal object Metrics {
 const val header="stage,startMs,wallMs,cpuMs,peakPssKb,modelCalls,ocrCalls,frames,thermalMax,batteryDelta,build,device,ocrMs,outcome,"+SpeechTiming.columns+",networkMs,draftsSaved,usageReports,inputTokens,outputTokens,groupedCalls,singleCalls,rejectedGroups,groupedNotes,groupingEnabled,noteLanguage,sourceDurationMs,groqSuccess,localClips,groqWaits,groqLastReason,groqSwitches,groqFinalSlot"
 private val active=ThreadLocal<Run>()
 internal class Run(val name:String,val power:PowerManager){
    val timing=SpeechTiming()
    val uptime=SystemClock.uptimeMillis()
    fun mode()=if(!power.isInteractive)2 else if(SpeechTiming.resumed)0 else 1
    val start=System.currentTimeMillis()
    val elapsed=SystemClock.elapsedRealtime()
    val cpu=Process.getElapsedCpuTime()
    var audioStats:List<Any> = listOf("","","","","","")
    var models=0L
    var networkMs=0L
    var draftsSaved=0L
    var usageReports=0L
    var inputTokens=0L
    var outputTokens=0L
    var groupedCalls=0
    var singleCalls=0
    var rejectedGroups=0
    var groupedNotes=0
    var grouping:Boolean?=null
    var noteLanguage=""
    var duration:Long?=null
    var ocr=0L
    var frames=0L
    var ocrMs=0L
    @Volatile var pss=0L
    @Volatile var heat=-1
    @Synchronized fun sample(context:Context){
       runCatching { pss=maxOf(pss,Debug.getPss()) }
       runCatching { heat=maxOf(heat,context.getSystemService(PowerManager::class.java).currentThermalStatus) }
    }
 }
 fun decode(samples:Int,threads:Int,block:()->Unit){
    val r=active.get()?:return block()
    val changes=SpeechTiming.changes
    val mode=r.mode()
    val start=SystemClock.elapsedRealtime()
    block()
    r.timing.add(mode,r.mode(),changes!=SpeechTiming.changes,samples,SystemClock.elapsedRealtime()-start,threads)
 }
 fun groq(cloud:CloudSpeech){active.get()?.audioStats=listOf(cloud.sent,cloud.local,cloud.waits,cloud.lastReason,cloud.switches,cloud.slot)}
 fun frame(){active.get()?.let{it.frames++}}
 fun savedDraft(){active.get()?.let{it.draftsSaved++}}
 fun requestTime(ms:Long){active.get()?.let{it.networkMs+=ms}}
 fun usage(input:Long,output:Long){
    active.get()?.let{it.usageReports++;it.inputTokens+=input;it.outputTokens+=output}
 }
 fun smartSettings(grouped:Boolean,lang:String,duration:Long){
    active.get()?.let{r->
       r.grouping=grouped
       r.noteLanguage=lang.takeIf{it in listOf("source","ar","en","de")}.orEmpty()
       r.duration=duration.takeIf{it>0}
    }
 }
 fun smartRequest(grouped:Boolean){
    active.get()?.let{r->r.models++;if(grouped)r.groupedCalls++ else r.singleCalls++}
 }
 fun groupResult(count:Int){
    active.get()?.let{r->if(count==0)r.rejectedGroups++ else r.groupedNotes+=count}
 }
 fun model(){active.get()?.let{it.models++}}
 fun <T> ocr(read:()->T):T{
    val r=active.get()?:return read()
    val start=SystemClock.elapsedRealtime()
    r.ocr++
    return try{read()}finally{r.ocrMs+=SystemClock.elapsedRealtime()-start}
 }
 private fun battery(c:Context)=runCatching {
    c.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf{it in 0..100}
 }.getOrNull()
 fun <T> stage(c:Context,id:Long,name:String,paused:()->Boolean,task:()->T):T{
    val r=Run(name,c.getSystemService(PowerManager::class.java))
    val level=battery(c)
    val done=AtomicBoolean()
    val sampler=kotlin.concurrent.thread(isDaemon=true,name="SlideMetrics"){
       while(!done.get()){
          r.sample(c)
          try{Thread.sleep(3000)}catch(e:InterruptedException){break}
       }
    }
    active.set(r)
    var outcome="error"
    try{
       val result=task()
       outcome=if(paused())"paused" else "returned"
       return result
    }finally{
       active.remove()
       done.set(true)
       sampler.interrupt()
       val wall=SystemClock.elapsedRealtime()-r.elapsed
       val cpu=Process.getElapsedCpuTime()-r.cpu
       runCatching {
          r.sample(c)
          val end=battery(c)
          val delta=if(level!=null && end!=null)(level-end).toString() else ""
          val device=(Build.MANUFACTURER+" "+Build.MODEL).filter{it.isLetterOrDigit() || it in " ._-"}.trim().trimStart('-')
          val build=BuildConfig.VERSION_NAME+"-"+BuildConfig.BUILD_TYPE
          val row=listOf(r.name,r.start,wall,cpu,r.pss,r.models,r.ocr,r.frames,r.heat,delta,build,device,r.ocrMs,outcome)+r.timing.fields(wall-(SystemClock.uptimeMillis()-r.uptime))
          val report=listOf(r.networkMs,r.draftsSaved,r.usageReports,
              r.inputTokens.takeIf{r.usageReports>0},r.outputTokens.takeIf{r.usageReports>0},
              r.groupedCalls,r.singleCalls,r.rejectedGroups,r.groupedNotes,r.grouping,r.noteLanguage,r.duration)
          append(c.metricsFile(id),(row+report+r.audioStats).joinToString(","){it?.toString().orEmpty()})
       }
    }
 }
 @Synchronized internal fun append(file:File,line:String){
    if(file.length()>0){
        val first=file.useLines{it.firstOrNull()}.orEmpty()
        if(first!=header){
            require(first.isNotEmpty() && header.startsWith("$first,"))
            val pad=",".repeat(header.count{it==','}-first.count{it==','})
            val temp=File(file.parentFile,"metrics.tmp")
            temp.bufferedWriter().use{out->
                out.appendLine(header)
                file.useLines{lines->lines.drop(1).forEach{out.appendLine(it+pad)}}
            }
            check(temp.renameTo(file))
        }
    }
    file.appendText((if(file.length()==0L)header+"\n" else "")+line+"\n")
 }

}

@Composable internal fun Diagnostics(p:Project){
 val id=p.id
 val c=LocalContext.current
 val scope=rememberCoroutineScope()
 var show by remember(id){mutableStateOf(false)}
 val ok=t("CSV saved","تم حفظ التقرير")
 val error=t("Could not save report","تعذر حفظ التقرير")
 val save=rememberLauncherForActivityResult(CreateDocument("text/csv")){uri->
    if(uri!=null)scope.launch{
       val saved=withContext(Dispatchers.IO){
          runCatching{checkNotNull(c.contentResolver.openOutputStream(uri)).use{out->
             c.metricsFile(id).inputStream().use{it.copyTo(out)}
          }}.isSuccess
       }
       c.message(if(saved)ok else error)
    }
 }
 TextButton({show=true}){Text(t("Performance","الأداء"))}
 if(show){
    var last by remember{mutableStateOf<String?>(null)}
    var probe by remember{mutableStateOf<List<String>?>(null)}
    var smart by remember{mutableStateOf<List<String>?>(null)}
    var speech by remember{mutableStateOf<List<String>?>(null)}
    LaunchedEffect(id){
       val rows=withContext(Dispatchers.IO){runCatching{c.metricsFile(id).readLines().drop(1)}.getOrDefault(emptyList())}
       last=rows.lastOrNull()
       smart=rows.lastOrNull{it.startsWith("pipeline-smart,") || it.startsWith("rewrite-smart,")}?.split(",")
       probe=rows.lastOrNull{it.startsWith("probe-")}?.split(",")
       speech=rows.lastOrNull{it.startsWith("speech-") && it.split(",").getOrNull(14) in listOf("1","2")}?.split(",")
    }
    AlertDialog(onDismissRequest={show=false},title={Text(t("Stage timings","زمن المعالجة"))},
      text={
        Column(Modifier.verticalScroll(rememberScrollState())){
        smart?.let{data->
            val calls=data.getOrNull(5)
            val reports=data.getOrNull(26)?.toIntOrNull()?:0
            val elapsed=data.getOrNull(2)?.toLongOrNull()?:0L
            Text("ChatGPT · "+stamp(elapsed))
            if(data.first()=="pipeline-smart")Text(t("Includes time waiting for Whisper. Do not add these times.","يشمل انتظار التفريغ. لا تجمع الزمنين."))
            Text(t("Requests","الطلبات")+" · "+calls)
            if(data.getOrNull(33)=="true"){
                Text(t("Grouped / individual","طلبات مجمّعة / فردية")+" · "+data[29]+" / "+data[30])
                Text(t("Groups with invalid replies","مجموعات تعذّر مطابقة ردّها")+" · "+data[31])
            }
            if(!data.getOrNull(25).isNullOrEmpty()){
                Text(t("Drafts saved","المسودات المحفوظة")+" · "+data[25])
                Text(t("Request time","زمن الطلبات")+" · "+stamp(data[24].toLongOrNull()?:0L))
            }
            if(reports>0)Text(t("Tokens in / out","توكنات الإدخال والإخراج")+" · "+data.getOrNull(27)+" / "+data.getOrNull(28)+
               "  ("+reports+"/"+calls+")")
            else Text(t("Token counts unavailable","عداد التوكنات غير متاح"))
            HorizontalDivider()
        }
        if((!p.live && !p.photos) || p.soundUri.isNotBlank()){
           Text(t("Stay here until prompted, then open another app within 60 seconds. Keep the screen on until the notification disappears. The same audio is tested twice after warm-up. Your notes stay unchanged.",
              "ابقَ هنا حتى تظهر رسالة التبديل، ثم افتح تطبيقاً آخر خلال دقيقة. اترك الشاشة شغالة حتى يختفي الإشعار. نختبر نفس الصوت مرتين بعد الإحماء دون تعديل ملاحظاتك."))
           Button(onClick={
              show=false
              c.startForegroundService(android.content.Intent(c,Processor::class.java).setAction("probe").putExtra("id",id))
           }){Text(t("Test background speed","اختبار سرعة الخلفية"))}
        }
        probe?.let{data->
           val ratio=probeRatio(data)
           Text(t("Latest test","آخر اختبار")+" · "+data[0])
           if(ratio==null)Text(t("Incomplete comparison. Retry and switch only when prompted.","المقارنة غير مكتملة. أعد الاختبار وبدّل عند الطلب فقط."))
           else Text(t("Seconds per minute · in app / background","ثوانٍ لكل دقيقة · داخل التطبيق / الخلفية")+
              "\n"+secondsPerMinute(data,15)+" / "+secondsPerMinute(data,17)+"\n"+
              t("Background time ÷ in-app time","زمن الخلفية ÷ زمن الواجهة")+" = "+java.lang.String.format(java.util.Locale.US,"%.2f",ratio)+"×")
           HorizontalDivider()
        }
        val row=last?.split(",")
        if(row==null || row.size<14)Text(t("No measurements yet.","لا قياسات بعد."))
        else Text(t("Last stage","آخر مرحلة")+" · "+row[0]+"\n"+row[2]+" ms · OCR "+row[6]+" × · "+row[12]+" ms\n"+
           t("Model calls","استدعاءات النموذج")+" · "+row[5]+"\n\n"+
           t("CSV includes device model and timings for this project. No lecture content.",
             "يتضمن التقرير طراز الجهاز وأزمنة مراحل المشروع دون محتوى المحاضرة."))
        speech?.let{data->
           Text("\n"+t("Last measured Whisper run · seconds per minute of input (lower is faster)",
                       "آخر تفريغ مقاس · ثواني المعالجة لكل دقيقة صوت (الأقل أسرع)"))
           val labels=listOf(t("In app","داخل التطبيق"),t("Background · screen on","خلفية والشاشة شغالة"),
              t("Screen inactive","الشاشة غير نشطة"),t("Switched","أثناء التبديل"))
           labels.forEachIndexed{i,label->
              val seconds=secondsPerMinute(data,15+i*2)
              Text(label+"  ·  "+(seconds?.toString()?:"—"))
           }
        }
        }
      },
      confirmButton={TextButton({save.launch("SlideExtract-performance.csv")},enabled=last!=null){Text(t("Save CSV","حفظ CSV"))}},
      dismissButton={TextButton({show=false}){Text(t("Close","إغلاق"))}})
 }
}
internal fun Context.speechThreads()=if(getSharedPreferences("speech",0).getBoolean("singleWorker",false))1 else 2
