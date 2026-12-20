package pro.slide

import android.app.Activity
import android.content.*
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

private data class SourceApp(val label:String,val pkg:String)
@Suppress("DEPRECATION")
private fun audioSources(c:Context):List<SourceApp>{
 val intent=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
 return c.packageManager.queryIntentActivities(intent,0).mapNotNull{info->
   val entry=info.activityInfo?:return@mapNotNull null
   if(entry.applicationInfo.uid==c.applicationInfo.uid)return@mapNotNull null
   SourceApp(info.loadLabel(c.packageManager).toString().take(80),entry.packageName)
 }.distinctBy{it.pkg}.sortedBy{it.label.lowercase()}
}

@Composable private fun SourcePicker(selected:String,choose:(String)->Unit){
 val c=LocalContext.current
 val apps by produceState<List<SourceApp>?>(null){
    value=withContext(Dispatchers.IO){runCatching{audioSources(c)}.getOrDefault(emptyList())}
 }
 var dialog by rememberSaveable{mutableStateOf(false)}
 OutlinedButton({dialog=true},Modifier.fillMaxWidth()){
   Text(apps?.find{it.pkg==selected}?.label?:t("Choose the audio app","اختر تطبيق الصوت"))
 }
 if(dialog){
    var query by rememberSaveable{mutableStateOf("")}
    AlertDialog(onDismissRequest={dialog=false},title={Text(t("Audio source","مصدر صوت الوسائط"))},
      text={Column{
        OutlinedTextField(query,{query=it},singleLine=true,placeholder={Text(t("App name","اسم التطبيق"))})
        val filtered=apps?.filter{it.label.contains(query,true)||it.pkg.contains(query,true)}
        if(filtered==null)LinearProgressIndicator()
        else if(filtered.isEmpty())Text(t("No matching app","لم أجد تطبيقاً مطابقاً"))
        else LazyColumn(Modifier.heightIn(max=340.dp)){
           items(filtered,key={it.pkg}){app->
              Column(Modifier.fillMaxWidth().clickable{choose(app.pkg);dialog=false}.padding(vertical=10.dp)){
                 Text(app.label,fontWeight=FontWeight.Bold)
                 Text(app.pkg,style=MaterialTheme.typography.labelSmall)
              }
           }
        }
      }},
      confirmButton={TextButton({dialog=false}){Text(t("Close","إغلاق"))}})
 }
}

@Composable fun ScreenDialog(db:Store,lite:Boolean,dismiss:()->Unit,opened:(Long)->Unit){
 val c=LocalContext.current
 val scope=rememberCoroutineScope()
 var title by rememberSaveable{mutableStateOf("")}
 var lang by rememberSaveable{mutableStateOf("eng+ara")}
 var audioChoice by rememberAudioChoice()
 var speech by rememberSaveable{mutableStateOf("auto")}
 var mode by rememberSaveable{mutableIntStateOf(if(lite)1 else 0)}
 var temporary by rememberSaveable{mutableStateOf(true)}
 var pkg by rememberSaveable{mutableStateOf("")}
 var denied by rememberSaveable{mutableStateOf(false)}
 var busy by remember{mutableStateOf(false)}
 val fallback=if(lite)"Zoom" else t("Screen lecture","محاضرة مباشرة")
 val projection=rememberLauncherForActivityResult(StartActivityForResult()){res->
    val data=res.data
    if(res.resultCode==Activity.RESULT_OK && data!=null && Processor.running.value==null){
      val project=Project(uri=SCREEN_URI,title=title.trim().ifBlank{fallback+" · "+
        java.text.SimpleDateFormat("dd/MM HH:mm",java.util.Locale.getDefault()).format(java.util.Date())},
        duration=0,state="Starting",language=lang,captions=mode==1,source=if(lite)LIGHT_ZOOM else if(mode==2)pkg else "",
        voice=if(mode==2)speech else "off")
      scope.launch{
        busy=true
        try{
           withContext(Dispatchers.IO){db.save(project);if(mode==2 && temporary)c.temporaryAudio(project).createNewFile()}
           c.startForegroundService((if(mode==2)audioChoice else AudioChoice()).attach(Intent(c,Processor::class.java).putExtra("id",project.id).putExtra("consent",data).putExtra("finishAudio",true)))
           opened(project.id)
        }catch(e:Exception){
           withContext(Dispatchers.IO){db.remove(project.id)}
           c.message(e.message?:"Capture unavailable")
        }finally{busy=false}
      }
    }
 }
 fun askForWindow(){
    projection.launch(c.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
 }
 val audio=rememberLauncherForActivityResult(RequestPermission()){ok->
    if(ok)askForWindow()else{mode=0;denied=true}
 }
 if(lite){
    AlertDialog(onDismissRequest={if(!busy)dismiss()},
       title={Text(t("Zoom Lite","زوم خفيف"))},
       text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
          Text(t("Enable Show captions (CC) in Zoom. Keep captions in the bottom quarter, then share only the Zoom window.","فعّل إظهار الترجمة (CC) في زوم، وخلّيها بالربع السفلي من الشاشة. اختر نافذة زوم فقط عند المشاركة."))
          Text(t("Saves slide images and text on this device. No audio or video recording. Missed words cannot be recovered. Use PDF + Notes to read saved captions with slides.","يحفظ صور الشرائح والنص على الجهاز دون تسجيل صوت أو فيديو. لا يمكن استعادة الكلام الذي فات الترجمة. اختر PDF + Notes لقراءة النص المحفوظ مع كل شريحة."))
          Text(t("Use with permission. Stop from the notification. Full screen sharing may capture other apps.","استخدمه بإذن. أوقف المشاركة من الإشعار. مشاركة الشاشة كاملة قد تلتقط تطبيقات أخرى."),style=MaterialTheme.typography.bodySmall)
       }},
       confirmButton={Button({askForWindow()},enabled=!busy){Text(t("Start sharing","ابدأ المشاركة"))}},
       dismissButton={TextButton(dismiss,enabled=!busy){Text(t("Cancel","إلغاء"))}})
    return
 }
 AlertDialog(onDismissRequest={if(!busy)dismiss()},
   title={Text(t("Live lecture","محاضرة مباشرة"))},
   text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
     Text(if(Build.VERSION.SDK_INT>=34)
        t("Open Zoom or your lecture first. Choose that app in Android’s sharing prompt. Capture starts after 3.5 seconds.",
          "افتح زوم أو تطبيق المحاضرة أولاً. اختر نافذته في شاشة المشاركة بأندرويد. يبدأ الالتقاط بعد ٣٫٥ ثوانٍ.")
        else t("Open your lecture, then share the screen and switch back within 3.5 seconds.",
            "افتح المحاضرة، ثم شارك الشاشة وارجع للمحاضرة خلال ٣٫٥ ثوانٍ."))
     Text(t("Use with permission. Full-screen sharing can include private messages. Protected content can appear black. Stop with the system indicator or notification.",
         "استخدمه بإذن. مشاركة كامل الشاشة قد تحفظ رسائل خاصة، والمحتوى المحمي قد يظهر أسود. أوقف المشاركة من مؤشر النظام أو الإشعار."),
         style=MaterialTheme.typography.bodySmall)
     OutlinedTextField(title,{title=it.take(100)},Modifier.fillMaxWidth(),singleLine=true,label={Text(t("Title (optional)","العنوان (اختياري)"))})
     Text(t("What to keep","المحتوى المطلوب"),fontWeight=FontWeight.Bold)
     listOf(t("Slides only","الشرائح فقط"),t("Slides and visible captions","الشرائح والترجمة الظاهرة"),t("Slides and media audio","الشرائح وصوت الوسائط")).forEachIndexed{i,item->
        Row(Modifier.fillMaxWidth().clickable{mode=i;denied=false}.padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
           RadioButton(mode==i,null)
           Spacer(Modifier.width(10.dp));Text(item)
        }
     }
     if(denied)Text(t("Audio permission denied. You can continue with slides.","رُفض إذن الصوت. يمكنك المتابعة بالشرائح."))
     if(mode==1)Text(t("For Zoom, enable visible captions in the meeting and keep them in the bottom quarter. That area is excluded from change detection. After stopping, choose Read captions and crop to the words. Temporary strips stay private until read or deleted.",
        "فعّل عرض الترجمة في زوم وثبّتها ضمن الربع السفلي. سيُستثنى الربع من مقارنة الشرائح. بعد الإيقاف اختر «قراءة الترجمة» وحدّد سطورها. تُحفظ صور الشريط محلياً لحين القراءة أو الحذف."),
        style=MaterialTheme.typography.bodySmall)
     if(mode==2){
        Text(t("Choose the same app here and in the system prompt. Only allowed playback from this app is captured. Call audio is blocked by Android. No microphone. Transcription finishes automatically.",
           "اختر نفس التطبيق هنا وفي نافذة المشاركة. يُلتقط صوت الوسائط المسموح من التطبيق المحدد فقط. أندرويد يحجب صوت المكالمات. لا نستخدم الميكروفون. يُستكمل التفريغ تلقائياً."),style=MaterialTheme.typography.bodySmall)
        Setting(t("Delete temporary audio after transcription","احذف الصوت بعد نجاح التفريغ"),temporary){temporary=it}
        AudioPicker(audioChoice,true){audioChoice=it}
        SourcePicker(pkg){pkg=it}
        SpokenLang(speech){if(it=="off")mode=0 else speech=it}
     }
     ReadingLang(lang){lang=it}
     Text(t("You can also attach local audio or timed captions afterwards.","يمكنك أيضاً ربط تسجيل صوتي أو ملف ترجمة موقّت بعد الالتقاط."),style=MaterialTheme.typography.bodySmall)
   }},
   confirmButton={Button({
       if(mode==2)audio.launch(android.Manifest.permission.RECORD_AUDIO)else askForWindow()
   },enabled=!busy && (mode!=2 || pkg.isNotEmpty())){Text(t("Share screen","مشاركة الشاشة"))}},
   dismissButton={TextButton(dismiss,enabled=!busy){Text(t("Cancel","إلغاء"))}})
}
