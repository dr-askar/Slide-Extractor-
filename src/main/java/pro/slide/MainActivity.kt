package pro.slide
import androidx.activity.enableEdgeToEdge

import android.app.Activity
import android.content.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.*
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.io.File

private val sea=Color(0xFF006B60)
private val ink=Color(0xFF102F3E)
val mint=Color(0xFF8BF2CF)
val LocalArabic=compositionLocalOf{false}
@Composable fun t(en:String,ar:String)=if(LocalArabic.current)ar else en

class MainActivity:ComponentActivity(){
 override fun onResume(){super.onResume();SpeechTiming.resumed=true}
 override fun onPause(){SpeechTiming.resumed=false;super.onPause()}
 override fun onCreate(savedInstanceState:Bundle?){
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
       var ar by rememberSaveable{mutableStateOf(getPreferences(0).getBoolean("arabic",java.util.Locale.getDefault().language=="ar"))}
       CompositionLocalProvider(LocalArabic provides ar,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr){
          MaterialTheme(colorScheme=lightColorScheme(primary=sea,onPrimary=Color.White,
            background=Color(0xFFF3F6F7),surface=Color.White,onSurface=ink,secondaryContainer=Color(0xFFCCF5E9))){
            Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
              Home{ar=!ar; getPreferences(0).edit().putBoolean("arabic",ar).apply()}
            }
          }
       }
    }
 }
}

fun Context.message(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
fun openVideo(c:Context,u:Uri):Project{
 c.contentResolver.takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION)
 val name=c.contentResolver.query(u,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{
    if(it.moveToFirst())it.getString(0) else null
 }?:"Lecture"
 val m=MediaMetadataRetriever()
 try{
   m.setDataSource(c,u)
   val duration=m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0
   val video=m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)=="yes"
   val audio=m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)=="yes"
   require(duration>0 && (video||audio)){"Unsupported media"}
   return Project(uri=u.toString(),title=name.substringBeforeLast('.'),duration=duration,
      audioOnly=!video,ocr=video,voice=if(audio)"auto" else "off")
 }finally{m.release()}
}

@Composable
private fun Home(language:()->Unit){
 val c=LocalContext.current
 val db=remember{Library.of(c)}
 val scope=rememberCoroutineScope()
 val projects by remember{db.projects()}.collectAsState(emptyList())
 var id by rememberSaveable{mutableLongStateOf((c as Activity).intent.getLongExtra("project",-1L))}
 val p=projects.find{it.id==id}
 val active by Processor.running.collectAsState()
 var importing by remember{mutableStateOf(false)}
 val initial=remember{(c as Activity).intent.takeIf{it.action==Intent.ACTION_SEND}?.getStringExtra(Intent.EXTRA_TEXT)}
 val permissionForCapture=rememberLauncherForActivityResult(RequestPermission()){ }
 var lite by rememberSaveable{mutableStateOf(false)}
 var showScreen by rememberSaveable{mutableStateOf(false)}
 var showLink by rememberSaveable{mutableStateOf(initial!=null)}
 var link by rememberSaveable{mutableStateOf(initial.orEmpty().take(8192))}
 var ocrLang by rememberSaveable{mutableStateOf("eng+ara")}
 var youtubeAudio by rememberAudioChoice()
 var voice by rememberSaveable{mutableStateOf("off")}
 var askPhotos by rememberSaveable{mutableStateOf(false)}
 val photos=rememberLauncherForActivityResult(StartActivityForResult()){res->
    val data=res.data
    if(res.resultCode==Activity.RESULT_OK && data!=null){
      val items=data.clipData
      val uris=if(items==null)listOfNotNull(data.data) else (0 until items.itemCount).mapNotNull{items.getItemAt(it).uri}
      if(uris.isNotEmpty())scope.launch{
        importing=true
        try{id=withContext(Dispatchers.IO){pictures(c,uris,ocrLang,db)}}
        catch(e:Exception){c.message(e.message?:"Image unavailable")}
        finally{importing=false}
      }
    }
 }
 if(askPhotos)AlertDialog(onDismissRequest={askPhotos=false},title={Text(t("Auto-crop screenshots","قصّ لقطات الشاشة تلقائياً"))},
   text={ReadingLang(ocrLang){ocrLang=it}},
   confirmButton={Button({
      askPhotos=false
      photos.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
         type="image/*";addCategory(Intent.CATEGORY_OPENABLE)
         putExtra(Intent.EXTRA_LOCAL_ONLY,true);putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
      })
   }){Text(t("Choose images","اختيار الصور"))}},
   dismissButton={TextButton({askPhotos=false}){Text(t("Cancel","إلغاء"))}})
 var speed by rememberSaveable{mutableFloatStateOf(1f)}
 var title by rememberSaveable{mutableStateOf("")}
 var paired by rememberSaveable{mutableStateOf("")}
 val yt=remember(link){youtubeLink(link)}
 val projection=rememberLauncherForActivityResult(StartActivityForResult()){res->
    val data=res.data
    if(res.resultCode==Activity.RESULT_OK && data!=null && yt!=null && active==null){
      val project=Project(uri=yt.url(),title=title.ifBlank{"YouTube · "+yt.id},
         duration=0,state="Starting",speed=speed,source=yt.url(),language=ocrLang,voice=voice)
      scope.launch{
         withContext(Dispatchers.IO){db.save(project)}
         id=project.id
         showLink=false
         try{
            c.startForegroundService(youtubeAudio.attach(Intent(c,Processor::class.java).putExtra("id",project.id).putExtra("consent",data).putExtra("finishAudio",true)))
            youtubeAudio=AudioChoice()
         }catch(e:Exception){c.message(e.message?:"Capture unavailable")}
      }
    }
 }
 val audioPermission=rememberLauncherForActivityResult(RequestPermission()){ok->
    if(ok)projection.launch(c.getSystemService(android.media.projection.MediaProjectionManager::class.java).createScreenCaptureIntent())
    else {voice="off";c.message("Playback permission denied")}
 }
 val select=rememberLauncherForActivityResult(StartActivityForResult()){r->
   val u=r.data?.data
   if(r.resultCode==Activity.RESULT_OK && u!=null)scope.launch{
      importing=true
      try{id=withContext(Dispatchers.IO){openVideo(c,u).copy(source=paired).also{db.save(it)}.id;}.also{showLink=false}}
      catch(e:Exception){c.message(e.message?:"Cannot open")}
      finally{importing=false}
   }
 }
 fun choose(source:String,zoom:Boolean=false){
    paired=source
    select.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
       addCategory(Intent.CATEGORY_OPENABLE);type=if(zoom)"*/*" else "video/*"
       if(zoom)putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("video/*","audio/*","application/mp4"))
       putExtra(Intent.EXTRA_LOCAL_ONLY,true)
    })
 }
 LaunchedEffect(showLink,showScreen){
    if(!showLink)youtubeAudio=AudioChoice()
    if((showLink || showScreen) && Build.VERSION.SDK_INT>=33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
       permissionForCapture.launch(android.Manifest.permission.POST_NOTIFICATIONS)
 }
 if(showScreen)ScreenDialog(db,lite,{showScreen=false}){project->id=project;showScreen=false}
 if(showLink)AlertDialog(onDismissRequest={showLink=false},title={Text("YouTube")},text={
   Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
     OutlinedTextField(link,{link=it.take(8192)},label={Text(t("Lecture link","رابط المحاضرة"))},
        maxLines=3,isError=link.isNotEmpty() && yt==null)
     OutlinedTextField(title,{title=it.take(96)},label={Text(t("Title (optional)","العنوان (اختياري)"))},singleLine=true)
     Text(t("Open the video, pause at the start, then return here. Share only YouTube in landscape and play. Select the same speed below. Times are approximate.",
       "افتح الفيديو وأوقفه عند البداية ثم ارجع لهون. شارك نافذة يوتيوب فقط وشغّل الفيديو بالعرض. اختَر نفس سرعة التشغيل. التوقيت تقريبي."))
     OutlinedButton({yt?.let{c.openLecture(it)}},enabled=yt!=null){Text(t("Open YouTube ↗","فتح يوتيوب ↗"))}
     Row(Modifier.horizontalScroll(rememberScrollState())){
       listOf(1f,1.25f,1.5f,1.75f,2f).forEach{v->FilterChip(speed==v,{speed=v},{Text("$v×")})}
     }
     ReadingLang(ocrLang){ocrLang=it}
     SpokenLang(voice){voice=it;if(it=="off")youtubeAudio=AudioChoice()}
     if(voice!="off")AudioPicker(youtubeAudio,true){youtubeAudio=it}
     if(voice!="off")Text(t("For speech use 1×. Text recognition runs after sharing stops. Android requires audio permission. Only permitted YouTube app playback is captured, never the microphone. Transcription finishes automatically. Audio stays until project deletion.",
       "للتفريغ شغّل بسرعة 1×. تُقرأ الشرائح بعد إيقاف المشاركة. إذن الصوت مطلوب لأخذ الصوت المسموح من تطبيق يوتيوب فقط، دون الميكروفون. يُستكمل التفريغ تلقائياً عند التوقف. يبقى الصوت على الجهاز حتى حذف المشروع."),style=MaterialTheme.typography.bodySmall)
     Text(t("Only capture material you may use. Whole-screen sharing can save notifications and other apps. Stop using the system sharing indicator or notification. Protected video may be blank.",
       "التقط فقط المحتوى المسموح لك باستخدامه. مشاركة الشاشة كاملة قد تحفظ الإشعارات والتطبيقات الأخرى. أوقف المشاركة من مؤشر النظام أو الإشعار. الفيديو المحمي قد يظهر أسود."),
       style=MaterialTheme.typography.bodySmall)
     OutlinedButton({yt?.let{choose(it.url())}},enabled=yt!=null){Text(t("Pair with a local video","ربط بنسخة فيديو محلية"))}
   }
 },confirmButton={
    Button({
      val m=c.getSystemService(android.media.projection.MediaProjectionManager::class.java)
      if(voice!="off")audioPermission.launch(android.Manifest.permission.RECORD_AUDIO)
      else projection.launch(m.createScreenCaptureIntent())
    },enabled=yt!=null && active==null){Text(t("Share screen","مشاركة الشاشة"))}
 },dismissButton={TextButton({showLink=false}){Text(t("Cancel","إلغاء"))}})
 BackHandler(p!=null){id=-1}
 Column(Modifier.safeDrawingPadding().fillMaxSize()){
   BoxWithConstraints(Modifier.fillMaxWidth()){
     val compact=maxWidth<390.dp || LocalDensity.current.fontScale>1.2f
     Row(Modifier.fillMaxWidth().padding(horizontal=if(compact)12.dp else 16.dp,vertical=8.dp),
        verticalAlignment=Alignment.CenterVertically){
        if(p!=null)TextButton(onClick={id=-1},contentPadding=PaddingValues(horizontal=6.dp)){
           Text(t("Library","المكتبة"))
        }else Logo()
        Text(p?.title?:"SlideExtract",Modifier.weight(1f),fontSize=if(compact)17.sp else 20.sp,
           fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis,color=ink)
        if(p==null)Models(!importing && active==null,compact)
        TextButton(onClick=language,contentPadding=PaddingValues(horizontal=6.dp),modifier=Modifier.widthIn(min=48.dp)){
           Text(t("عربي",if(compact)"EN" else "English"))
        }
     }
   }
   if(p!=null)key(id){Studio(p,db,active){id=-1}} else {
      LectureLibrary(projects,db,importing,!importing && active==null,
        {choose("")},{lite=false;showScreen=true},{lite=true;showScreen=true},{showLink=true},{choose("",true)},{askPhotos=true}){id=it}
   }
 }
}

@Composable fun Setting(label:String,value:Boolean,change:(Boolean)->Unit){
 Row(Modifier.fillMaxWidth().clickable{change(!value)},verticalAlignment=Alignment.CenterVertically){
   Text(label,Modifier.weight(1f));Switch(value,change)
 }
}

@Composable private fun OutputChoice(title:String,description:String,selected:Boolean,choose:()->Unit){
 Surface(onClick=choose,modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(16.dp),
   color=if(selected)Color(0xFFE2F5EF) else Color.White,
   border=BorderStroke(if(selected)2.dp else 1.dp,if(selected)sea else Color(0xFFD8E1E3))){
   Row(Modifier.padding(14.dp,12.dp),verticalAlignment=Alignment.CenterVertically){
     RadioButton(selected,onClick=null)
     Spacer(Modifier.width(12.dp))
     Column(Modifier.weight(1f)){
       Text(title,color=ink,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
       Text(description,color=Color(0xFF435F65),style=MaterialTheme.typography.bodyMedium)
     }
   }
 }
}

@Composable private fun Studio(p:Project,db:Store,active:Long?,back:()->Unit){
 val c=LocalContext.current
 val scope=rememberCoroutineScope()
 val slides by remember{db.slides(p.id)}.collectAsState(emptyList())
 val running=active==p.id
 val missingAudio by produceState(false,p.voice,p.state,running,p.soundUri){
    value=if(running || p.playbackPackage==null)false else withContext(Dispatchers.IO){c.recording(p).length()<8000}
 }
 val reading=slides.any{!it.hidden && it.quality<0}
 var detail by rememberSaveable{mutableLongStateOf(-1)}
 var hidden by rememberSaveable{mutableStateOf(false)}
 var query by rememberSaveable{mutableStateOf("")}
 var setup by rememberSaveable{mutableStateOf(p.state=="Ready")}
 var advanced by rememberSaveable{mutableStateOf(false)}
 var moreTools by rememberSaveable{mutableStateOf(false)}
 var audioChoice by rememberAudioChoice()
 val interfaceArabic=LocalArabic.current
 var autoHtml by rememberSaveable(p.id){mutableStateOf(!p.live && !p.photos)}
 var notes by rememberSaveable{mutableStateOf(false)}
 var lastVoice by rememberSaveable{mutableStateOf(p.voice.takeUnless{it=="off"}?:"auto")}
 var confirm by remember{mutableStateOf(false)}
 var format by rememberSaveable{mutableStateOf(Format.PDF)}
 var busy by remember{mutableStateOf("")}
 var pendingPrint by remember{mutableStateOf<Format?>(null)}
 var crop by remember{mutableStateOf(false)}
 val prefs=remember{c.getSharedPreferences("processing",0)}
 var webinar by remember(p.id){mutableStateOf(prefs.getBoolean("webinar_"+p.id,!p.live && !p.camera))}
 var quick by remember(p.id){mutableStateOf(prefs.getBoolean(fastKey(p.id),false))}
 var askReset by remember{mutableStateOf(false)}
 val selected=slides.find{it.id==detail}
 val permission=rememberLauncherForActivityResult(RequestPermission()){}
 val saveFile=rememberLauncherForActivityResult(StartActivityForResult()){result->
   val to=result.data?.data
   if(result.resultCode==Activity.RESULT_OK && to!=null){
     val intent=Intent(c,Processor::class.java).setAction("export")
        .putExtra("id",p.id).putExtra("lang",if(interfaceArabic)"ar" else "en").putExtra("format",format.name).setData(to)
        .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
     try{c.startForegroundService(intent)}catch(e:Exception){c.message(e.message?:"Export failed")}
   }
 }
 fun requestFile(f:Format){
            format=f
            saveFile.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply{
               addCategory(Intent.CATEGORY_OPENABLE)
               type=when(f.ext){"html"->"text/html";"pdf"->"application/pdf";"zip"->"application/zip";"txt"->"text/plain";else->"application/octet-stream"}
               putExtra(Intent.EXTRA_LOCAL_ONLY,true)
               putExtra(Intent.EXTRA_TITLE,p.title+"-"+f.name+"."+f.ext)
            })
 }
 pendingPrint?.let{choice->
    AlertDialog(onDismissRequest={pendingPrint=null},
      title={Text(choice.label)},text={Text(t("For text slides only. This changes brightness and may alter clinical images. Original files are preserved.",
      "للشرائح النصية فقط. تعديل السطوع قد يؤثّر على الصور الطبية. الصور الأصلية تبقى محفوظة."))},
      confirmButton={TextButton({pendingPrint=null;requestFile(choice)}){Text(t("Export","تصدير"))}},
      dismissButton={TextButton({pendingPrint=null}){Text(t("Cancel","إلغاء"))}})
 }
 val matches by produceState<List<Long>?>(null,query,slides.size,slides.hashCode()){
    val words=tokens(normalize(query))
    value=if(words.isEmpty())null else withContext(Dispatchers.IO){
       runCatching{db.matches(words.joinToString(" "){it+"*"})}.getOrNull()
    }
 }
 val hits=matches?.toHashSet()
 if(hits!=null)slides.filter{it.repeatOf>0 && it.id in hits}.forEach{hits.add(it.repeatOf)}
 val shown=slides.filter{it.hidden==hidden && (hits==null || it.id in hits)}
 fun update(pr:Project){scope.launch(Dispatchers.IO){db.save(pr)}}
 fun start(){
    if(Build.VERSION.SDK_INT>=33)permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    c.startForegroundService((if(p.voice!="off")audioChoice else AudioChoice()).attach(Intent(c,Processor::class.java).putExtra("id",p.id).putExtra("autoHtml",setup && autoHtml && !notes).putExtra("lang",if(interfaceArabic)"ar" else "en")))
    setup=false
 }
 var resumeMode by remember(p.id){mutableIntStateOf(0)}
 fun resumeAudio(mode:Int){
    if(mode==1)c.startForegroundService(audioChoice.attach(Intent(c,Processor::class.java).setAction("speech").putExtra("id",p.id)))
    else start()
 }
 if(resumeMode!=0)AlertDialog(onDismissRequest={resumeMode=0},
    title={Text(t("Resume transcription","متابعة التفريغ"))},
    text={Column{
        AudioPicker(audioChoice,false){audioChoice=it}
        Text(t("Use the same mode and local fallback setting to reuse completed clips.","اختر طريقة التفريغ نفسها ونفس إعداد الرجوع للمحلي لاستخدام المقاطع المحفوظة."))
    }},
    confirmButton={Button({resumeAudio(resumeMode);resumeMode=0},enabled=active==null){
        Text(if(audioChoice.mode==0)t("Continue locally","متابعة على الجهاز") else t("Continue with Groq","متابعة مع Groq"))
    }},dismissButton={TextButton({resumeMode=0}){Text(t("Cancel","إلغاء"))}})
 if(confirm || askReset)AlertDialog(onDismissRequest={confirm=false;askReset=false},
    title={Text(if(confirm)t("Delete project?","حذف المشروع؟")else t("Replace extracted slides?","استبدال الشرائح المستخرجة؟"))},
    text={Text(t("Slides, edits and notes will be removed. The original video stays on your device.",
      "سيتم حذف الشرائح والتعديلات والملاحظات. سيبقى الفيديو الأصلي على جهازك."))},
    dismissButton={TextButton(onClick={confirm=false;askReset=false}){Text(t("Cancel","إلغاء"))}},
    confirmButton={TextButton(onClick={
      val delete=confirm;confirm=false;askReset=false
      scope.launch{
        withContext(Dispatchers.IO){
          db.clear(p.id);c.folder(p.id).deleteRecursively()
          if(delete)db.remove(p.id) else db.save(p.copy(state="Ready",pos=0))
        }
        if(delete)back() else {setup=true;detail=-1}
      }
    }){Text(t("Confirm","تأكيد"))}})
 if(crop)CropDialog({preview(c,p,p.duration/5)},p.crop,{crop=false}){v->update(p.copy(crop=v));crop=false}
 BackHandler(busy.isNotEmpty() || selected!=null){if(busy.isEmpty())detail=-1}
 Column(Modifier.padding(horizontal=14.dp)){
   if(selected==null || running || busy.isNotEmpty()){
   val probe=Processor.probeLabel.collectAsState().value
   val taskLabel=if(running && probe.isNotBlank())t("Speed test","اختبار السرعة") else if(running && Processor.exporting.collectAsState().value)Processor.exportLabel.collectAsState().value.ifBlank{"Export…"} else p.state
   if(!setup || running)Text("${slides.count{!it.hidden}} "+(if(p.audioOnly)t("sections","مقطع")else t("slides","شريحة"))+"  ·  "+taskLabel,color=sea,maxLines=2)
   if(active==null && busy.isEmpty() && slides.any{!it.hidden}){
      if(reading && p.live){
         Button({c.startForegroundService(Intent(c,Processor::class.java).setAction("read").putExtra("id",p.id))},Modifier.fillMaxWidth()){
             Text(t("Reprocess · finish reading slides","إعادة المعالجة · إكمال قراءة الشرائح"))
         }
      }else {
          LastLectureFile(p)
          LectureButton(p)
      }
   }
   if(!setup && moreTools && active==null && busy.isEmpty())Diagnostics(p)
   if(running) {
     LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical=10.dp))
     if(probe.isNotEmpty())Text(probe,color=sea,style=MaterialTheme.typography.titleMedium) else if(!p.live || p.duration>0)Text(t("Processing continues in the background","تستمر المعالجة في الخلفية"),style=MaterialTheme.typography.bodySmall)
     else Text(t("Keep shared content visible and the screen unlocked","أبقِ المحتوى المشترك ظاهراً والشاشة مفتوحة"),style=MaterialTheme.typography.bodySmall)
     Button({Processor.pause=true}){Text(if(Processor.exporting.collectAsState().value)t("Cancel export","إلغاء التصدير") else if(p.live && p.duration==0L)t("Stop sharing","إيقاف المشاركة") else t("Pause","إيقاف مؤقت"))}
   }else if(busy.isNotEmpty()){
      Text(busy);LinearProgressIndicator(Modifier.fillMaxWidth())
   }else if(setup){
     val speech=p.voice!="off"
     fun selectOutput(write:Boolean,transcribe:Boolean){
        notes=write
        if(!transcribe)audioChoice=AudioChoice()
        if(speech)lastVoice=p.voice
        if(speech!=transcribe)update(p.copy(voice=if(transcribe)lastVoice else "off"))
     }
     Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical=10.dp),
       verticalArrangement=Arrangement.spacedBy(10.dp)){
       Text(t("What do you need?","شو بدك من المحاضرة؟"),fontSize=22.sp,fontWeight=FontWeight.Bold,color=ink)
       if(!p.audioOnly)OutputChoice(t("Slides only","الشرائح فقط"),
          t("Skip audio for a faster scan","استخراج الصور دون تفريغ الصوت"),!notes && !speech){selectOutput(false,false)}
       OutputChoice(if(p.audioOnly)t("Transcript","تفريغ التسجيل") else t("Slides + transcript","الشرائح مع التفريغ"),
          t("Choose transcription below","اختر طريقة التفريغ بالأسفل"),!notes && speech){selectOutput(false,true)}
       if(BuildConfig.ASSISTED)OutputChoice(t("Study notes","ملاحظات للدراسة"),
          if(p.audioOnly)t("Transcript and a draft for each section","تفريغ مع مسودة لكل مقطع")
          else t("Slides, transcript and notes for each slide","الشرائح والتفريغ وصياغة شرح لكل شريحة"),notes){selectOutput(true,true)}
       if(!p.live && !p.photos)Setting(t("Save HTML to Downloads / SlideExtract","حفظ HTML في التنزيلات / SlideExtract"),autoHtml){autoHtml=it}
       if(speech){
          val codes=listOf("auto","ar","en","de","fr","es","tr")
          Options(t("Spoken language","لغة المحاضر"),listOf(t("Auto","تلقائي"),"العربية","English","Deutsch","Français","Español","Türkçe"),
             codes.indexOf(p.voice).coerceAtLeast(0)){lastVoice=codes[it];update(p.copy(voice=lastVoice))}
       }
       if(speech)AudioPicker(audioChoice,false){audioChoice=it}
       if(!p.audioOnly && p.auto && p.crop.isEmpty())Setting(t("Detect a separate webcam","اكتشاف كاميرا المحاضر تلقائياً"),webinar){
          webinar=it;prefs.edit().putBoolean("webinar_"+p.id,it).apply()
       }
       if(webinar && p.auto && p.crop.isEmpty() && !p.audioOnly)Text(t("Turn off for side-by-side clinical images.","أوقفه عند مقارنة صور طبية متجاورة."),style=MaterialTheme.typography.bodySmall)
       TextButton({advanced=!advanced}){Text(if(advanced)t("Hide settings  −","إخفاء الإعدادات  −") else t("Advanced settings  +","إعدادات متقدمة  +"))}
       if(advanced){
       if(!p.audioOnly){
       Setting(t("Fast scan · fewer OCR passes","مسح سريع · جولات قراءة أقل"),quick){
          quick=it;prefs.edit().putBoolean(fastKey(p.id),it).apply()
       }
       if(quick)Text(t("Short slides or small text may be missed. Speech quality is unchanged.",
          "قد تفوت شرائح قصيرة أو نصوص صغيرة. تبقى جودة التفريغ كما هي."),style=MaterialTheme.typography.bodySmall)
       Setting(t("Detect slide area & webcam","اكتشاف حدود الشريحة والكاميرا"),p.auto){update(p.copy(auto=it))}
       Setting(t("Filmed lecture · slower settling","محاضرة مصوّرة · انتظار ثبات أطول"),p.camera){update(p.copy(camera=it))}
       Setting(t("Recognize text offline","قراءة النص دون إنترنت"),p.ocr){update(p.copy(ocr=it))}
       if(p.ocr){
          ReadingLang(p.language){update(p.copy(language=it))}
          Setting(t("Combine bullet reveals","دمج مراحل ظهور النقاط"),p.collapse){update(p.copy(collapse=it))}
       }
       }
       if(p.audioOnly || notes)Setting(t("Include audio transcription","تضمين تفريغ الصوت"),speech){selectOutput(notes,it)}
       if(p.voice!="off" && audioChoice.mode==0)Text(if(c.qualitySpeech())"Whisper Small" else "Whisper Base")
       if(!p.audioOnly)OutlinedButton({crop=true}){Text(t("Adjust four corners","تحديد الزوايا الأربع")+if(p.crop.isEmpty())"" else " ✓")}
       if(active==null)Diagnostics(p)
       TextButton({confirm=true}){Text(t("Delete project","حذف المشروع"),color=MaterialTheme.colorScheme.error)}
       }
     }
     if(active!=null)Text(t("Wait for the current task to finish","انتظر انتهاء المهمة الحالية"))
     if(notes && BuildConfig.ASSISTED && active==null)BatchButton(p,true,if(speech)audioChoice else AudioChoice(),autoHtml){setup=false}
     else Button({start()},Modifier.fillMaxWidth().padding(vertical=6.dp),enabled=active==null){
        Text(when{
           p.audioOnly && !speech->t("Prepare for captions","تحضير لاستيراد النص الموقّت")
           p.audioOnly->t("Start transcription","ابدأ التفريغ")
           speech->t("Extract and transcribe","ابدأ الاستخراج والتفريغ")
           else->t("Extract slides","استخرج الشرائح")
        })
     }
     return@Column
   }else{
     if(missingAudio && slides.none{it.spoken} && p.duration>0)
       Text(t("No permitted playback audio detected. Use a recording or timed captions.",
          "لم يصل صوت وسائط مسموح. يمكنك ربط تسجيل أو ملف ترجمة موقّت."),style=MaterialTheme.typography.bodySmall)
     if(p.screen && slides.isEmpty() && p.state=="No visible slides")
       Text(t("No stable slide. Check that sharing is allowed and try landscape.","لم تظهر شريحة ثابتة. تأكّد من سماح التطبيق بالمشاركة وجرّب الوضع الأفقي."))
     if(!reading && active==null && slides.any{!it.hidden}){
        val readyDrafts=remember(slides){slides.filterNot{it.hidden || it.draft.isBlank()}
           .map{it.withRepeats(slides)}.filter{it.currentDraft().isNotBlank()}}
        val reviewed=readyDrafts.count{it.approved}
        val usable=readyDrafts.size-reviewed
        val total=slides.count{!it.hidden}
        Text(t("$reviewed reviewed · $usable drafts · ${total-readyDrafts.size} without notes",
          "$reviewed معتمدة · $usable مسودة · ${total-readyDrafts.size} بلا صياغة"),style=MaterialTheme.typography.bodySmall)
        if(usable>0 && (!p.live || moreTools)){
           Button({requestFile(Format.DRAFTS)},Modifier.fillMaxWidth()){
              Text(t("PDF + AI drafts · use saved notes","تصدير المسودات المحفوظة · PDF"))
           }
           Text(t("Offline export. Check flagged notes. Lines with unsupported numbers are hidden. PDF + Notes excludes drafts.",
             "التصدير محلي. راجع التحذيرات. تُحجب أسطر الأرقام غير الموثّقة. خيار PDF + Notes يستثني المسودات."),style=MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
           ExportMenu(Format.entries.filter{
              when{
                 it==Format.HTML->true
                 it==Format.DRAFTS->usable>0 || c.getSharedPreferences("lectureOutput",Context.MODE_PRIVATE).contains("model_"+p.id)
                 it==Format.TXT->slides.any{v->v.transcript.isNotBlank()}
                 p.audioOnly->it==Format.MD || it==Format.STUDY
                 else->true
              }
           }){f->if(f==Format.INK || f==Format.CLEAN)pendingPrint=f else requestFile(f)}
           val remain=remember(slides){slides.count{!it.hidden && it.canWrite() &&
              (it.draft.isEmpty() || it.withRepeats(slides).currentDraft().isEmpty())}}
           if(BuildConfig.ASSISTED && (!p.live || moreTools))BatchButton(p,false){ }
           if(remain>0 && (!BuildConfig.ASSISTED || moreTools))RewriteButton(p)
           else if(slides.any{it.draft.isNotBlank()})Text(
             t("Open a slide to review","افتح شريحة للمراجعة"),Modifier.align(Alignment.CenterVertically),color=sea)
        }
     }
     TextButton({moreTools=!moreTools}){Text(if(moreTools)t("Fewer tools  −","إخفاء الأدوات  −") else t("More tools  +","أدوات إضافية  +"))}
     Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){

        if(!reading && p.screen && p.captions && !p.lightZoom && slides.any{!it.hidden})
           CaptionTools(p,active==null)
        if(!reading && !missingAudio && p.voice!="off" && slides.any{(!it.hidden || it.repeatOf>0) && !it.spoken} && (p.live || p.pos>=p.duration)){
          Button({
            if(p.playbackPackage!=null && c.recording(p).length()<8000)c.message("Audio unavailable · الصوت غير متاح")
            else if(BuildConfig.ASSISTED)resumeMode=1 else resumeAudio(1)
          },enabled=active==null){Text(t("Transcribe","تفريغ الصوت"))}
        }
        if(!p.live && !p.photos && p.pos<p.duration && p.state!="Complete")Button({if(BuildConfig.ASSISTED && p.voice!="off")resumeMode=2 else start()},enabled=active==null){Text(t("Resume","متابعة"))}
        if((moreTools || p.audioOnly || (missingAudio && slides.none{it.spoken})) && !reading && !p.photos && (!p.live || p.screen) && p.pos>=p.duration && slides.any{!it.hidden})
           TranscriptTools(p,db,active==null){busy=it}
        if(p.live && !reading && active==null)SavePlayback(p)
        if(moreTools && !p.live && !p.photos)TextButton({askReset=true}){Text(t("Reprocess","إعادة المعالجة"))}
        if(moreTools)TextButton({confirm=true}){Text(t("Delete project","حذف المشروع"))}
     }
   }
   if(busy.isNotEmpty())return@Column
   Row(verticalAlignment=Alignment.CenterVertically){
      OutlinedTextField(query,{query=it},Modifier.weight(1f),singleLine=true,placeholder={Text(t("Search slides","بحث بالشرائح"))})
      TextButton({hidden=!hidden;detail=-1}){Text(if(hidden)t("Visible","الظاهرة")else t("Hidden","المخفية")+" (${slides.count{it.hidden}})")}
   }
   Spacer(Modifier.height(8.dp))
   }
   BoxWithConstraints(Modifier.fillMaxSize()){
     val wide=maxWidth>=760.dp
     Row(Modifier.fillMaxSize()){
       if(wide || selected==null || running){
         LazyVerticalGrid(GridCells.Adaptive(144.dp),Modifier.weight(1f),
          horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
           itemsIndexed(shown,key={_,s->s.id}){i,s->
              Surface(onClick={if(active==null)detail=s.id},shape=RoundedCornerShape(12.dp),
               border=if(detail==s.id)BorderStroke(2.dp,sea)else null){
                 Column{
                   Thumb(s)
                   Text("${i+1}   ·   "+stamp(s.time),Modifier.padding(8.dp),fontSize=13.sp)
                   if(s.draft.isNotEmpty())Text(when{
                      s.currentDraft().isEmpty() && slides.none{it.repeatOf==s.id}->t("Source changed","تغيّر المصدر")
                      s.approved->t("Reviewed ✓","معتمدة ✓")
                      else->t("Review draft","مراجعة المسودة")
                   },Modifier.padding(horizontal=8.dp,vertical=2.dp),fontSize=12.sp,color=sea)
                   if(s.flag.isNotBlank() || s.quality<55)Text(if(s.discussion)t("Discussion","نقاش المحاضرة") else s.flag.ifBlank{"OCR ?"},Modifier.padding(horizontal=8.dp),fontSize=11.sp,color=sea)
                 }
              }
           }
         }
       }
       if(selected!=null && !running) Box(Modifier.weight(1.25f).padding(start=if(wide)12.dp else 0.dp)){
         key(detail){Inspector(p,selected,slides,db){detail=-1}}
       }
     }
   }
 }
}

@Composable fun Thumb(s:Slide,large:Boolean=false){
 val b by produceState<Bitmap?>(null,s.path,s.crop,large){
    value=withContext(Dispatchers.IO){
       BitmapFactory.decodeFile(s.path,BitmapFactory.Options().apply{inSampleSize=if(large)1 else 4})
         ?.let{warp(it,s.crop.quad())}
    }
 }
 val img=b
 val mod=Modifier.fillMaxWidth().aspectRatio(if(large && img!=null)img.width.toFloat()/img.height else 16f/9)
 if(img==null)Box(mod.background(Color.LightGray)) else Image(img.asImageBitmap(),null,mod,contentScale=ContentScale.Fit)
}
