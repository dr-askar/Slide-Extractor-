package pro.slide

import android.content.Context
import android.os.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

internal fun Context.metricsFile(id:Long)=File(folder(id),"performance.csv")

internal object Metrics {
 const val header="stage,startMs,wallMs,cpuMs,peakPssKb,modelCalls,ocrCalls,frames,thermalMax,batteryDelta,build,device,ocrMs,outcome"
 private val active=ThreadLocal<Run>()
 internal class Run(val name:String){
    val start=System.currentTimeMillis()
    val elapsed=SystemClock.elapsedRealtime()
    val cpu=Process.getElapsedCpuTime()
    var models=0L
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
 fun frame(){active.get()?.let{it.frames++}}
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
    val r=Run(name)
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
          val row=listOf(r.name,r.start,wall,cpu,r.pss,r.models,r.ocr,r.frames,r.heat,delta,build,device,r.ocrMs,outcome)
          val file=c.metricsFile(id)
          file.appendText((if(file.length()==0L)header+"\n" else "")+row.joinToString(",")+"\n")
       }
    }
 }
}

@Composable internal fun Diagnostics(id:Long){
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
    LaunchedEffect(id){
       last=withContext(Dispatchers.IO){runCatching{c.metricsFile(id).useLines{it.drop(1).lastOrNull()}}.getOrNull()}
    }
    AlertDialog(onDismissRequest={show=false},title={Text(t("Stage timings","زمن المعالجة"))},
      text={
        val row=last?.split(",")
        if(row==null || row.size<14)Text(t("Run processing first.","شغّل المعالجة أولاً."))
        else Text(t("Last stage","آخر مرحلة")+" · "+row[0]+"\n"+row[2]+" ms · OCR "+row[6]+" × · "+row[12]+" ms\n"+
           t("Model calls","استدعاءات النموذج")+" · "+row[5]+"\n\n"+
           t("CSV includes device model and timings for this project. No lecture content.",
             "يتضمن التقرير طراز الجهاز وأزمنة مراحل المشروع دون محتوى المحاضرة."))
      },
      confirmButton={TextButton({save.launch("SlideExtract-performance.csv")},enabled=last!=null){Text(t("Save CSV","حفظ CSV"))}},
      dismissButton={TextButton({show=false}){Text(t("Close","إغلاق"))}})
 }
}
