package pro.slide

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.*
import android.os.*
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray

class Reader(c:Context,lang:String,private val quick:Boolean=false):AutoCloseable {
 private val engine=TessBaseAPI()
 init {
   val dir=File(c.noBackupFilesDir,"tessdata").apply{mkdirs()}
   for(l in lang.split("+")){
      val file=File(dir,"$l.traineddata")
      if(!file.exists()){
        val tmp=File(dir,"$l.tmp")
        c.assets.open("tessdata/"+file.name).use{input->tmp.outputStream().use{input.copyTo(it)}}
        check(tmp.renameTo(file))
      }
   }
   check(engine.init(c.noBackupFilesDir.path,lang)){"OCR initialization failed"}
 }
 fun scan(b:Bitmap,s:Slide,deep:Boolean=false,tile:Inset?=null):Slide {
   if(tile!=null){
      val clean=b.copy(Bitmap.Config.ARGB_8888,true)
      try{
        Canvas(clean).drawRect(tile.left*b.width/W.toFloat(),tile.top*b.height/H.toFloat(),
            tile.right*b.width/W.toFloat(),tile.bottom*b.height/H.toFloat(),Paint().apply{color=Color.WHITE})
        return scan(clean,s,deep)
      }finally{clean.recycle()}
   }
   val first=pass(b,s,1f,TessBaseAPI.PageSegMode.PSM_AUTO)
   if(canSkipEnhancement(quick,deep,first.quality,first.text))return first
   val clearPage=!deep && first.quality>=92 && first.text.length>60
   val factor=((if(quick && !deep)1800f else 2400f)/maxOf(b.width,b.height)).coerceIn(1f,3f)
   val enhanced=prepareText(b,(b.width*factor).toInt(),(b.height*factor).toInt())
   try{
     val candidates=mutableListOf(first)
     if(!clearPage)candidates+=pass(enhanced,s,factor,TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
     if(deep || candidates.all{it.quality<68 || it.text.isBlank()}){
        candidates+=pass(enhanced,s,factor,TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
     }
     fun letters(a:Slide)=a.text.count{it.isLetterOrDigit()}
     val longest=candidates.maxOf{letters(it)}.coerceAtLeast(1)
     fun grade(a:Slide):Double{
        val n=letters(a)
        if(n==0)return -1.0
        val coverage=n.toDouble()/longest
        val junk=((a.text.count{!it.isWhitespace()}-n).toDouble()/n-.4).coerceIn(0.0,1.0)
        return a.quality+17*kotlin.math.sqrt(coverage)-junk*20-(if(coverage<.45)24 else 0)
     }
     val chosen=candidates.maxBy{grade(it)}
     // Retry uncertain lines within their own box instead of replacing all
     // correctly read text just because a thin line or a caption was weak.
     val lines=JSONArray(chosen.boxes)
     var attempts=0
     var improved=false
     fun readBox(row:JSONArray)=Reading(row.getString(0),row.getInt(1),row.getInt(2),
           row.getInt(3),row.getInt(4),row.optInt(5,100))
     val alternatives=candidates.filter{it!==chosen}.map{other->
        val set=JSONArray(other.boxes)
        List(minOf(set.length(),350)){i->readBox(set.getJSONArray(i))}
     }
     if(alternatives.isNotEmpty())for(i in 0 until minOf(350,lines.length())){
        val box=lines.getJSONArray(i)
        val original=readBox(box)
        val better=original.best(alternatives)
        if(better!=original){
           box.put(0,better.words).put(5,better.confidence)
           improved=true
        }
     }
     val fused=Regex("[a-z]{16,}")
     fun joined(i:Int)=fused.containsMatchIn(lines.getJSONArray(i).getString(0))
     val order=(0 until lines.length()).sortedBy{if(joined(it))0 else lines.getJSONArray(it).optInt(5,100)}
     for(i in order){
        val line=lines.getJSONArray(i)
        val conf=line.optInt(5,100)
        if(!joined(i) && conf>=(if(deep)87 else 72) || attempts>=(if(deep)10 else 4))break
        val old=line.getString(0)
        val x=(line.getInt(1)*factor-9).toInt().coerceAtLeast(0)
        val y=(line.getInt(2)*factor-6).toInt().coerceAtLeast(0)
        val right=(line.getInt(3)*factor+9).toInt().coerceAtMost(enhanced.width)
        val bottom=(line.getInt(4)*factor+6).toInt().coerceAtMost(enhanced.height)
        if(right-x<24 || bottom-y !in 12..230 || right-x<(bottom-y)*1.5)continue
        attempts++
        val part=Bitmap.createBitmap(enhanced,x,y,right-x,bottom-y)
        val retry=try{pass(part,s,1f,TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)}
                  finally{if(part!==enhanced)part.recycle()}
        val text=retry.text.trim()
        val spacing=joined(i) && text.count{it==' '}>old.count{it==' '} &&
           text.replace(" ","")==old.replace(" ","") && retry.quality>=60
        if((spacing || retry.quality>=maxOf(65,conf+9)) && eligible(old,text)){
           line.put(0,text).put(5,retry.quality)
           improved=true
        }
     }
     val fixed=(0 until lines.length()).map{lines.getJSONArray(it)}.toMutableList()
     var recoveries=0
     for(rect in textBands(enhanced)){
        if(fixed.any{line->
           val y0=line.getInt(2)*factor
           val y1=line.getInt(4)*factor
           minOf(rect.bottom.toFloat(),y1)-maxOf(rect.top.toFloat(),y0)>rect.height()*.22
        })continue
        if(recoveries++>=(if(deep)8 else 4))break
        val h=rect.height()
        val x0=maxOf(0,rect.left-h/2);val x1=minOf(enhanced.width,rect.right+h/2)
        val y0=maxOf(0,rect.top-h/4);val y1=minOf(enhanced.height,rect.bottom+h/4)
        val part=Bitmap.createBitmap(enhanced,x0,y0,x1-x0,y1-y0)
        val retry=try{pass(part,s,1f,TessBaseAPI.PageSegMode.PSM_RAW_LINE)}
                  finally{if(part!==enhanced)part.recycle()}
        val value=retry.text.trim()
        if(retry.quality<72 || value.count{it.isLetter()}<4 || value.contains('\n'))continue
        val box=JSONArray().put(value).put((rect.left/factor).toInt()).put((rect.top/factor).toInt())
           .put((rect.right/factor).toInt()).put((rect.bottom/factor).toInt()).put(retry.quality)
        val position=fixed.indexOfFirst{it.getInt(2)>box.getInt(2)}
        fixed.add(if(position<0)fixed.size else position,box)
        improved=true
     }
     val reference=fixed.joinToString("\n"){it.getString(0)}
     for(box in fixed){
        val value=box.getString(0)
        val repaired=repairLine(value,reference)
        if(repaired!=value){box.put(0,repaired);improved=true}
     }
     if(!improved)return chosen
     val finalBoxes=JSONArray()
     for(line in fixed)finalBoxes.put(line)
     return chosen.copy(text=fixed.joinToString("\n"){it.getString(0)},boxes=finalBoxes.toString(),
          quality=fixed.map{it.optInt(5,chosen.quality)}.average().toInt())
   }finally{enhanced.recycle()}
 }
 fun caption(b:Bitmap):String{
   if(b.width<24 || b.height<8)return ""
   val factor=minOf(2.0,1440.0/maxOf(b.width,b.height))
   val enhanced=prepareText(b,(b.width*factor).toInt(),(b.height*factor).toInt())
   try{
      engine.pageSegMode=TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
      engine.setImage(enhanced)
      val text=Metrics.ocr { engine.utF8Text.orEmpty().trim() }
      return if(engine.meanConfidence()>=43 && text.count{it.isLetter()}>1)text.take(1500)else ""
   }finally{engine.clear();enhanced.recycle()}
 }
 private fun pass(b:Bitmap,s:Slide,factor:Float,mode:Int):Slide {
   engine.pageSegMode=mode
   engine.setImage(b)
   try{
     val text=Metrics.ocr { engine.utF8Text.orEmpty().trim() }
     val lines=JSONArray()
     val level=TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
     val it=engine.resultIterator
     if(it!=null){
       try {
         it.begin()
         do {
           val line=it.getUTF8Text(level)?.trim().orEmpty()
           if(line.isNotEmpty()){
             val box=(it.getBoundingBox(level)?:continue).map{v->(v/factor).toInt()}
             lines.put(JSONArray().put(line).put(box[0]).put(box[1]).put(box[2]).put(box[3]).put(it.confidence(level).toInt()))
           }
         }while(it.next(level))
       } finally {it.delete()}
     }
     return s.copy(text=text,boxes=lines.toString(),quality=engine.meanConfidence().coerceIn(0,100))
   } finally {engine.clear()}
 }
 override fun close(){engine.recycle()}
}

fun storeImage(b:Bitmap,file:File){
 val tmp=File(file.path+".part")
 tmp.outputStream().buffered().use{check(b.compress(Bitmap.CompressFormat.JPEG,98,it))}
 check(tmp.renameTo(file))
}

fun rendered(s:Slide):Bitmap=warp(requireNotNull(BitmapFactory.decodeFile(s.path)),s.crop.quad())

class Processor:Service(){
 companion object {
    val captureAudio=MutableStateFlow("")
    val probeLabel=MutableStateFlow("")
    val exporting=MutableStateFlow(false)
    val exportLabel=MutableStateFlow("")
    val running=MutableStateFlow<Long?>(null)
    @Volatile var pause=false
 }
 private var liveMode=false
 private var projectId=-1L
 private val worker=java.util.concurrent.Executors.newSingleThreadExecutor{job->
    Thread({
       runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT) }
       job.run()
    },"SlideProcessor")
 }.asCoroutineDispatcher()
 private val scope=CoroutineScope(SupervisorJob()+worker)
 private val nm by lazy{getSystemService(NotificationManager::class.java)}
 private val power by lazy{getSystemService(PowerManager::class.java)}
 private fun notification(label:String):Notification{
   val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java).putExtra("project",projectId),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
   val stop=PendingIntent.getService(this,1,Intent(this,Processor::class.java).setAction("pause"),
     PendingIntent.FLAG_IMMUTABLE)
   return Notification.Builder(this,"slides").setContentTitle("SlideExtract "+BuildConfig.VERSION_NAME)
    .setSmallIcon(R.drawable.ic_slide).setOngoing(true).setOnlyAlertOnce(true)
    .setContentText(label).setContentIntent(open)
    .addAction(Notification.Action.Builder(null,if(liveMode)"Stop sharing" else if(exporting.value)"Cancel export" else "Pause",stop).build()).build()
 }
 override fun onBind(i:Intent?)=null
 override fun onStartCommand(i:Intent?,flags:Int,startId:Int):Int{
   if(i?.action=="pause"){pause=true;if(running.value==null)stopSelf();return START_NOT_STICKY}
   if(running.value!=null) return START_NOT_STICKY
   val id=i?.getLongExtra("id",-1)?:-1L
   if(id<0){stopSelf(startId);return START_NOT_STICKY}
   projectId=id
   exporting.value=i?.action=="export"
   nm.createNotificationChannel(NotificationChannel("slides","Extraction",NotificationManager.IMPORTANCE_LOW))
   @Suppress("DEPRECATION")
   val consent=i?.getParcelableExtra<Intent>("consent")
   liveMode=consent!=null
   startForeground(23,notification(if(liveMode)"Capturing slides · Stop to finish" else "Preparing…"),
      if(liveMode) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else if(Build.VERSION.SDK_INT>=35)
      ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
   val restart=canReplay(i?.action,liveMode)
   captureAudio.value=if(liveMode)"…" else "";running.value=id; pause=false
   scope.launch {
      val lock=power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"slide:decode")
      lock.setReferenceCounted(false)
      // A bounded lease remains active only while this job is running.
      val renewal=launch(Dispatchers.Default){
         while(isActive){
            delay(10*60_000L)
            if(isActive)lock.acquire(15*60_000L)
         }
      }
      try {
        lock.acquire(15*60_000L)
        val db=Library.of(this@Processor)
        val p=db.project(id)?:return@launch
        if(i?.action=="probe"){
           try{
              trySpeech(p){label->
                 probeLabel.value=label
                 nm.notify(23,notification(label))
              }
              if(!pause)withContext(Dispatchers.Main){message("Open Performance · افتح الأداء")}
           }catch(e:Exception){
              withContext(Dispatchers.Main){message(e.message?:"Test failed · تعذّر الاختبار")}
           }finally{probeLabel.value=""}
           return@launch
        }
        val cloud=CloudSpeech.open(this@Processor,i)
        val autoAudio=liveMode && p.playbackPackage!=null && i?.getBooleanExtra("finishAudio",false)==true
        fun stage(name:String,block:()->Unit)=Metrics.stage(this@Processor,id,name,{pause},block)
        try{
           check(i?.getIntExtra("audioMode",0) !in 1..2 || cloud!=null){"Groq · تعذّر فتح المفتاح"}
           if(i?.action=="export"){
              if(i.getBooleanExtra("lectureBook",false)){
                 try{
                    var last=0L
                    val result=Metrics.stage(this@Processor,id,"lecture-book",{pause}){
                        Metrics.smartSettings(true,i.getStringExtra("lang")?:"source",p.duration)
                        lectureBook(p,db.forExport(id),i,requireNotNull(i.data)){label->
                        val now=SystemClock.elapsedRealtime()
                        if(now-last>650){exportLabel.value=label;nm.notify(23,notification(label));last=now}
                        }
                    }
                    withContext(Dispatchers.Main){message(result)}
                 }catch(e:CancellationException){
                    withContext(NonCancellable+Dispatchers.Main){message("Paused · تم حفظ الأجزاء المكتملة")}
                 }catch(e:Exception){
                    withContext(Dispatchers.Main){message("Check storage or retry · أعد المراجعة وتأكد من المساحة")}
                 }finally{exportLabel.value=""}
                 return@launch
              }
              val format=Format.valueOf(requireNotNull(i.getStringExtra("format")))
              val dest=requireNotNull(i.data)
              val all=db.forExport(id)
              val visible=if(format==Format.HTML || format==Format.TXT)emptyList() else all.filterNot{it.hidden}.map{it.withRepeats(all,true)}
              val list=if(format==Format.HTML)all else if(format==Format.TXT)all.filter{!it.hidden || it.repeatOf>0}.sortedBy{it.time}
                 else if(format==Format.DRAFTS)withLectureDrafts(p,all,visible) else visible
              var last=-2000L
              try{
                 stage("export"){ export(this@Processor,p,list,format,dest,i.getStringExtra("lang")=="ar"){page->
                    if(pause)throw CancellationException("Export cancelled")
                    val now=SystemClock.elapsedRealtime()
                    if(now-last>750 || page==list.size){
                       val label="Export · $page / ${list.size}"
                       exportLabel.value=label;nm.notify(23,notification(label));last=now
                    }
                 } }
                 withContext(Dispatchers.Main){message("✓ "+format.label)}
              }catch(e:CancellationException){
                 withContext(NonCancellable+Dispatchers.Main){message("Export cancelled · تم إلغاء التصدير")}
              }catch(e:Exception){
                 withContext(Dispatchers.Main){message(e.message?:"Export failed")}
              }finally{exportLabel.value=""}
              return@launch
           }
           if(i?.action=="batch"){
              batch(p,db,i){nm.notify(23,notification(it))}
              return@launch
           }
           if(i?.action=="rewrite"){
              stage("notes-"+(activeWriter()?.name?:"none")){ writeNotes(this@Processor,p,db,i.getLongExtra("slide",0L),
                 i.getStringExtra("lang")?:"source",{!pause}){nm.notify(23,notification(it))} }
              return@launch
           }
           if(i?.action=="captions"){
              require(p.screen && p.captions)
              stage("captions"){ readStrips(this@Processor,p,db,i.getStringExtra("crop").orEmpty(),i.getStringExtra("lang")?:p.language,
                 {!pause && power.currentThermalStatus<PowerManager.THERMAL_STATUS_SEVERE}){nm.notify(23,notification(it))} }
              return@launch
           }
           if(i?.action!="speech"){
              if(p.audioOnly){
                 if(p.pos<p.duration)stage("sections"){audioSections(this@Processor,p,db)}
              }else {
                 if(i?.action!="read" && (liveMode || p.duration==0L || p.pos<p.duration))stage(if(liveMode)"capture" else "video"){
                     val listener=if(autoAudio && cloud?.during==true)LiveTail(this@Processor,p,db,cloud) else null
                     try{process(p,db,consent)}finally{listener?.close()}
                 }
                 val captured=db.project(id)?:return@launch
                 if(captured.live && (captured.ocr && db.pendingOcr(id)>0 || autoAudio || captured.lightZoom)){
                    val readSlides=captured.ocr && db.pendingOcr(id)>0
                    liveMode=false
                    pause=false
                    val message=notification("Reading captured slides")
                    startForeground(23,message,if(Build.VERSION.SDK_INT>=35)
                       ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                    if(readSlides)stage("captureOCR"){ readCaptured(this@Processor,captured,db,{!pause && power.currentThermalStatus<PowerManager.THERMAL_STATUS_SEVERE}){
                       nm.notify(23,notification(it))
                    } }
                 }
                 if(db.project(id)?.state=="Complete" && !pause) stage("dedup"){
                    val end=db.project(id)?:return@stage
                    val discussion=discussionStart(db.timeline(id),end.duration)
                    hideRepeats(db,id,discussion)
                    if(discussion!=null && end.voice!="off")discussionSections(this@Processor,end,db,discussion)
                 }
              }
           }
           val ready=db.project(id)?:return@launch
           if(ready.lightZoom && !pause && ready.state=="Complete"){
               finishCc(this@Processor,ready,db)
           }
           val recorded=autoAudio && recording(ready).length()>=8000 && db.timeline(id).isNotEmpty()
           if(autoAudio && !recorded && recording(ready).length()<8000){
               db.save(ready.copy(state="No audio · لم يصل صوت، اربط تسجيلاً"))
           }
           var streamed=false
           if(!pause && ready.voice!="off" && (recorded || i?.action=="speech" || !ready.live && ready.pos>=ready.duration)){
              var label="Complete"
              val large=qualitySpeech() && !fastPlanSpeech(i?.getStringExtra("batch"),i?.getBooleanExtra("fastSpeech",false)==true)
              val pipeline=BuildConfig.ASSISTED && i?.action=="extractBatch" &&
                  i.getStringExtra("batch")=="smart" && i.getBooleanExtra("overlapSpeech",false) &&
                  !ready.live && !ready.photos
              coroutineScope {
                  val feed=if(pipeline)SmartFeed() else null
                  val online=feed?.let{queue->async(Dispatchers.IO){
                      smartNotes(ready,db,requireNotNull(i),coroutineContext,queue){nm.notify(23,notification(it))}
                  }}
                  var complete=false
                  try{
                      stage("speech-"+(if(cloud!=null)"groq" else if(large)"small" else "base")+"-"+ready.voice){
                          try{speech(this@Processor,ready,db,{!pause},large,feed,cloud,ready.live){status->
                              label=status;db.save(ready.copy(state=status));nm.notify(23,notification(status))
                          }}finally{cloud?.let{Metrics.groq(it)}}
                      }
                      complete=!pause && db.timeline(id).none{!it.spoken}
                  }finally{feed?.close(complete)}
                  if(complete && ready.screen && canReleaseAudio(ready,temporaryAudio(ready).exists(),db.timeline(id))){
                      if(recording(ready).delete())temporaryAudio(ready).delete()
                  }
                  val outcome=online?.await()
                  db.save(ready.copy(state=when {
                      !complete->"Audio paused"
                      outcome!=null->if(cloud==null)outcome else "$outcome · ${cloud.summary()}"
                      label=="No speech detected"->label
                      cloud!=null->cloud.summary()
                      else->"Complete"
                  }))
              }
              streamed=pipeline
           }
           if(!streamed && i?.action=="extractBatch" && !pause){
              val complete=db.project(id)?:return@launch
              if(complete.pos>=complete.duration && complete.state!="Audio paused" && (complete.state in setOf("Complete","No speech detected") || cloud!=null))
                  batch(complete,db,i){nm.notify(23,notification(it))}
           }
           if(!pause && i?.getBooleanExtra("autoHtml",false)==true && !ready.live && !ready.photos){
              val done=db.project(id)?:return@launch
              if(done.pos<done.duration || done.state=="Audio paused")return@launch
              val prefs=getSharedPreferences("videoHtml",Context.MODE_PRIVATE)
              exporting.value=true
              exportLabel.value="HTML…"
              try{
                  var last=0L
                  val (uri,status)=Metrics.stage(this@Processor,id,"lecture-book",{pause}){
                      if(i.action=="videoBook")Metrics.smartSettings(true,i.getStringExtra("lang")?:"source",done.duration)
                      videoHtml(done,db.forExport(id),i){label->
                          val now=SystemClock.elapsedRealtime()
                          if(now-last>650){exportLabel.value=label;nm.notify(23,notification(label));last=now}
                      }
                  }
                  prefs.edit().putString("uri_"+id,uri.toString()).putString("status_"+id,status).apply()
                  withContext(Dispatchers.Main){message("HTML · Downloads / SlideExtract")}
              }catch(e:CancellationException){
                  prefs.edit().putString("status_"+id,"HTML paused · توقف الحفظ").apply()
              }catch(e:Exception){
                  prefs.edit().putString("status_"+id,"HTML failed · تعذّر الحفظ، تحقق من المساحة وأعد المعالجة").apply()
              }finally{exportLabel.value=""}
           }
        } catch(e:Exception){
           db.project(id)?.let{db.save(it.copy(state="Stopped · "+(e.message?:e.javaClass.simpleName).take(100)))}
        }
      } finally {
        withContext(NonCancellable){renewal.cancelAndJoin()}
        if(lock.isHeld)lock.release()
        withContext(NonCancellable+Dispatchers.Main){exporting.value=false;running.value=null;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()}
      }
   }
   return if(restart)START_REDELIVER_INTENT else START_NOT_STICKY
 }
 override fun onDestroy(){pause=true;scope.cancel();worker.close();super.onDestroy()}
 override fun onTimeout(startId:Int,fgsType:Int){pause=true;stopSelf()}

 private fun process(p:Project,db:Store,consent:Intent?){
   val dir=folder(p.id)
   val quick=!p.live && getSharedPreferences("processing",0).getBoolean(fastKey(p.id),false)
   val gate=Gate(if(p.camera)1000 else 680)
   val webinar=getSharedPreferences("processing",0).getBoolean("webinar_"+p.id,(p.screen || !p.live) && !p.camera)
   val ccBoundary=if(p.screen && p.captions)CaptionBoundary() else null
   val floating=FloatingDeck()
   val deck=if(webinar)WebinarBounds() else null
   val layout=Layout(webinar && getSharedPreferences("processing",0).contains("webinar_"+p.id))
   var prior=db.last(p.id)
   val manual=if(p.camera && p.auto && p.crop.isEmpty()) {
      runCatching {
        val b=preview(this,p,p.duration/5,640)
        try{screenCorners(signature(b))?:full}finally{b.recycle()}
      }.getOrDefault(full)
   }else p.crop.quad()
   prior?.let{
      val b=warp(BitmapFactory.decodeFile(it.path),manual)
      gate.anchor=signature(b); b.recycle()
   }
   var saved=p.copy(state="Scanning")
   db.save(saved)
   var best=0.0
   var active:Slide?=null
   val history=TileHistory()
   var previousFrame:IntArray?=null
   var activeTile:Inset?=null
   var pending:Diff?=null
   var reason="Paused"
   var checked=0L
   var lastProgress=0L
   var thermal=0
   var tail=0L
   fun keep():Boolean{
      if(pause)return false
      if(SystemClock.elapsedRealtime()-checked>1500){
         checked=SystemClock.elapsedRealtime()
         thermal=power.currentThermalStatus
         if(thermal>=PowerManager.THERMAL_STATUS_SEVERE){reason="Cooling · resume later";pause=true}
         if(getSystemService(BatteryManager::class.java).let{
             !it.isCharging && it.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) in 1..12
         }){reason="Low battery";pause=true}
         check(dir.usableSpace>64L*1024*1024){"Storage low"}
      }
      return !pause
   }
   (if(p.ocr && !p.live) Reader(this,p.language,quick) else null).use{reader->
      fun finish(){
         var s=active?:return
         if(reader!=null){
            val b=rendered(s)
            try{s=reader.scan(b,s,tile=activeTile)}finally{b.recycle()}
         }
         val old=prior
         val merge=reader!=null && p.collapse && old!=null && buildAllowed(old.text,s.text,pending!!)
         if(merge){
            s=s.copy(flag="Final build")
         }
         saved=saved.copy(pos=s.time+1)
         prior=db.commit(saved,s,if(merge)old?.copy(hidden=true,flag="Build step") else null)
         active=null
      }
      val accept:Consumer={ms,frame->
         Metrics.frame()
         val thumb=warp(frame(400),manual)
         val a=signature(thumb)
         val aspect=thumb.width.toFloat()/thumb.height
         thumb.recycle()
         val auto=p.auto && manual==full
         val bottom=ccBoundary?.read(a)?:H
         val scene=if(ccBoundary!=null)a.clone().apply{fill(0,bottom*W,N)} else a
         val shared=if(ccBoundary!=null && auto && webinar)zoomShare(a,aspect) else null
         val centre=if(shared==null && auto && webinar)floating.detect(scene,aspect) else null
         val wide=if(shared!=null){
             val x=(shared.left-4)/W.toFloat()
             listOf(x,0f,1f-x,0f,1f-x,1f,x,1f)
         }else if(centre!=null){
             val x=(centre.left-2)/W.toFloat()
             listOf(x,0f,1f-x,0f,1f-x,1f,x,1f)
         }else if(auto)deck?.read(scene,aspect) else null
         val motion=if(auto && wide==null)layout.read(scene) else Region()
         val panel=wide?:if(auto && motion.left==0 && motion.right==W)panel(a,aspect)else full
         // Analyze the same area that will be read and exported. Leave a small
         // inset so a one-pixel player border doesn't count as new content.
         val area=if(panel==full)motion else motion.copy(
             left=(panel[0]*W).toInt()+3, right=(panel[2]*W).toInt()-3,
             top=(panel[1]*H).toInt()+2, bottom=(panel[5]*H).toInt()-2)
         val baseArea=shared?:centre?:area
         val r=if(ccBoundary!=null)captionRegion(baseArea).let{
             if(it.top<bottom-4)it.copy(bottom=minOf(it.bottom,bottom)) else it
         }else baseArea
         val tile=if(auto && panel==full && r.left==0 && r.right==W)
            history.add(a)?.takeIf{framed(a,it)} ?: previousFrame?.let{speakerTile(it,a)} else null
         previousFrame=a
         val empty=darkFrame(a,tile)
         if(tile!=null && !empty && active!=null && !gate.probing)activeTile=tile
         val d=if(empty)null else gate.offer(if(centre==null)a else floating.forGate(a,centre),ms,r)
         if(d!=null){
            ccBoundary?.accepted()
            finish()
            activeTile=tile
            pending=d
            best=-1.0
            active=Slide(project=p.id,time=gate.startedAt,quality=if(p.live && p.ocr)-1 else 100,path=File(dir,"$ms.jpg").path,
              crop=if(manual!=full)manual.joinToString(",") else if(panel!=full)panel.joinToString(",") else listOf(r.left/W.toFloat(),0f,r.right/W.toFloat(),0f,
                 r.right/W.toFloat(),1f,r.left/W.toFloat(),1f).joinToString(","),
              flag=if(panel!=full||r.left!=0||r.right!=W)"Auto crop" else if(r.mask!=0L)"Motion mask" else "")
         }
         // A first frame may have been accepted before motion confirmed
         // the webcam. Save the verified crop with its matching raw frame.
         if(wide!=null && wide!=full && !gate.probing && !empty && active?.crop?.quad()==full){
            active=active?.copy(crop=wide.joinToString(","),flag="Auto crop")
            activeTile=null
            best=-1.0
         }
         val s=active
         if(s!=null && !empty && !gate.probing){
           val score=quality(a,r)
           if(score>best*1.12){
             val b=frame(if(p.ocr && !quick)2304 else 1920)
             try{storeImage(b,File(s.path))}finally{b.recycle()}
             best=score
           }
         }
         tail=ms
         if(SystemClock.elapsedRealtime()-lastProgress>1000){
           lastProgress=SystemClock.elapsedRealtime()
           val label=if(p.live)"Screen · "+stamp(ms)+(if(p.playbackPackage!=null || p.lightZoom)" · "+captureAudio.value else "") else stamp(ms)+" / "+stamp(p.duration)
           db.save(saved.copy(state=label))
           nm.notify(23,notification(label))
         }
         if(thermal>=PowerManager.THERMAL_STATUS_MODERATE)Thread.sleep(65)
         sampleDelay(gate.probing,quick)
      }
      if(p.live)tail=capture(this,requireNotNull(consent),p,::keep,accept)
      else decode(this,p,::keep,accept)
      finish()
      if(p.live){
         if(p.screen && prior==null && tail>0 && (recording(p).length()>=8000 || ccLog(p).length()>0 || stripFiles(p).isNotEmpty())){
            audioSections(this,saved.copy(duration=tail,audioOnly=true,ocr=false),db)
            return
         }
         db.save(saved.copy(pos=tail,duration=tail,state=if(prior==null)"No visible slides" else "Complete"))
         return
      }
      // Very short clips and continuously moving recordings need an explicit review frame.
      if(prior==null && !pause){
         val ms=tail/2
         val b=preview(this,p,ms,1920)
         val file=File(dir,"$ms.jpg")
         try{storeImage(b,file)}finally{b.recycle()}
            active=Slide(project=p.id,time=ms,path=file.path,crop=p.crop,flag="Check motion")
         finish()
      }
      db.save(saved.copy(pos=if(pause)maxOf(saved.pos,tail-1200)else p.duration,
         state=if(pause)reason else "Complete"))
   }
 }
}
