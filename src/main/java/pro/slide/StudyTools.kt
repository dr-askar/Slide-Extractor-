package pro.slide

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

private fun localDocument()=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
    addCategory(Intent.CATEGORY_OPENABLE)
    type="*/*"
    putExtra(Intent.EXTRA_LOCAL_ONLY,true)
}

@Composable fun SpeechSettings(enabled:Boolean){
 val c=LocalContext.current
 val scope=rememberCoroutineScope()
 var installed by remember{mutableStateOf(c.smallInstalled())}
 var small by remember{mutableStateOf(c.qualitySpeech())}
 var dialog by rememberSaveable{mutableStateOf(false)}
 var progress by remember{mutableIntStateOf(-1)}
 val picker=rememberLauncherForActivityResult(StartActivityForResult()){res->
    val u=res.data?.data
    if(res.resultCode==Activity.RESULT_OK && u!=null)scope.launch{
       progress=0
       try{
          withContext(Dispatchers.IO){installPack(c,u){progress=it}}
          c.getSharedPreferences("speech",0).edit().putBoolean("quality",true).apply()
          installed=true;small=true
       }catch(e:Exception){c.message(e.message?:"Pack not installed")}
       finally{progress=-1}
    }
 }
 TextButton({dialog=true},enabled=enabled){
    Text(if(small)"Whisper Small  ✓" else if(installed)"Whisper Base  ▾" else t("Whisper Base · Install Small","Whisper Base · تثبيت Small"))
 }
 if(dialog)AlertDialog(onDismissRequest={if(progress<0)dialog=false},
    title={Text(t("Speech accuracy","دقّة التفريغ"))},
    text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
       Text(t("Base is built in. Small is optional, uses more memory and can be slower. Pick the speaker’s language for a single-language lecture. For medical lectures, select the main language even with English terms.",
       "نموذج Base مدمج. نموذج Small اختياري، أبطأ ويحتاج ذاكرة أكبر. حدّد لغة المحاضر إذا كانت واحدة، واختر لغة الشرح الأساسية حتى مع المصطلحات الإنكليزية."))
       var light by remember{mutableStateOf(c.speechThreads()==1)}
       Setting(t("Multitasking · experimental","تعدد المهام · تجريبي"),light){
          light=it;c.getSharedPreferences("speech",0).edit().putBoolean("singleWorker",it).apply()
       }
       Text(t("Use one Whisper thread instead of two for the next run. This may reduce contention or take longer.",
          "يستخدم التفريغ مسار معالجة واحداً بدل اثنين في التشغيل التالي. قد يخفّ التنافس مع التطبيقات الأخرى أو يطول التفريغ."))
       if(installed)Setting(t("Use Whisper Small","استخدام Whisper Small"),small){
          small=it;c.getSharedPreferences("speech",0).edit().putBoolean("quality",it).apply()
       }else{
          Text(t("Select Whisper-Small-Offline.zip without unzipping. Keep 430 MB free for installation.",
             "اختر ملف Whisper-Small-Offline.zip كما هو دون فك الضغط. اترك ٤٣٠ ميغابايت فارغة للتثبيت."))
          if(progress>=0){
             LinearProgressIndicator(progress={progress/100f},modifier=Modifier.fillMaxWidth())
             Text("$progress %")
          }else OutlinedButton({picker.launch(localDocument())}){Text(t("Select ZIP","اختيار ملف ZIP"))}
       }
    }},
    confirmButton={TextButton({dialog=false},enabled=progress<0){Text(t("Done","تم"))}})
}

@Composable fun TranscriptTools(p:Project,db:Store,enabled:Boolean,onBusy:(String)->Unit){
 val c=LocalContext.current
 val scope=rememberCoroutineScope()
 var confirm by rememberSaveable{mutableStateOf(false)}
 var audioChoice by rememberAudioChoice()
 var rerun by rememberSaveable{mutableStateOf(false)}
 var lang by rememberSaveable{mutableStateOf(if(p.voice=="off")"auto" else p.voice)}
 var offset by rememberSaveable{mutableStateOf("")}
 val position=parseOffset(offset)
 fun transcribe(uri:Uri?){
   scope.launch{
     onBusy("Whisper")
     try{
        withContext(Dispatchers.IO){
           val linked=if(uri!=null){
              val start=requireNotNull(position)
              c.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
              val reader=MediaMetadataRetriever()
              try{
                 reader.setDataSource(c,uri)
                 val duration=reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0L
                 require(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)=="yes" && duration>start){"Check audio and start time"}
              }finally{reader.release()}
              p.copy(soundUri=uri.toString(),offsetMs=start)
           }else p
           db.restartSpeech(linked.copy(voice=lang,state="Audio paused"))
        }
        c.startForegroundService(audioChoice.attach(Intent(c,Processor::class.java).setAction("speech").putExtra("id",p.id)))
        audioChoice=AudioChoice()
     }catch(e:Exception){c.message(e.message?:"Could not start")}
     finally{onBusy("")}
   }
 }
 val recording=rememberLauncherForActivityResult(StartActivityForResult()){res->
    if(res.resultCode==Activity.RESULT_OK)res.data?.data?.let{transcribe(it)}
 }
 val picker=rememberLauncherForActivityResult(StartActivityForResult()){res->
    val u=res.data?.data
    if(res.resultCode==Activity.RESULT_OK && u!=null)scope.launch{
      onBusy("VTT / SRT")
      try{
        val n=withContext(Dispatchers.IO){attachCaptions(c,p,db,u,position?:0L)}
        c.message("✓  $n")
      }catch(e:Exception){c.message(e.message?:"Check file")}
      finally{onBusy("")}
    }
 }
 OutlinedButton({confirm=true},enabled=enabled){Text("Zoom · VTT / SRT")}
 OutlinedButton({audioChoice=AudioChoice();rerun=true},enabled=enabled){Text(if(p.screen)t("Attach recording","ربط تسجيل")else t("New transcript","تفريغ جديد"))}
 if(confirm || rerun)AlertDialog(onDismissRequest={confirm=false;rerun=false},
   title={Text(if(confirm)"Zoom · VTT / SRT" else if(p.screen)t("Attach audio or video","ربط صوت أو فيديو") else t("New transcript","تفريغ جديد"))},
   text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
     if(rerun){
        SpokenLang(lang){lang=it}
        if(lang!="off")AudioPicker(audioChoice,false){audioChoice=it}
        if(audioChoice.mode==0)Text(if(c.qualitySpeech())"Whisper Small" else "Whisper Base")
     }else if(!p.screen)Text(t("Choose a timed VTT or SRT file starting at the same time as this recording.",
              "اختر ملف VTT أو SRT بتوقيت يبدأ مع التسجيل نفسه."))
     if(p.screen){
        Text(t("Where does this capture begin in the file? Leave blank if both start together.",
           "عند أي توقيت من الملف بدأ التقاط الشاشة؟ اتركه فارغاً إذا بدآ معاً."))
        OutlinedTextField(offset,{offset=it.take(10)},singleLine=true,isError=position==null,
           label={Text("MM:SS / HH:MM:SS")},placeholder={Text("00:00")})
     }
     Text(t("Replaces existing speech and summaries. Your slides, OCR and notes stay unchanged.",
      "سيحلّ التفريغ الجديد محلّ التفريغ والخلاصة السابقين. تبقى الشرائح ونصوصها وملاحظاتك."))
   }},
   confirmButton={Button({
      if(confirm){confirm=false;picker.launch(localDocument())}
      else{
        rerun=false
        if(p.screen)recording.launch(localDocument().apply{
           putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("video/*","audio/*","application/mp4"))
        })else transcribe(null)
      }
   },enabled=(confirm || lang!="off") && (!p.screen || position!=null)){
     Text(if(confirm || p.screen)t("Choose file","اختيار ملف") else t("Transcribe","تفريغ"))}},
   dismissButton={TextButton({confirm=false;rerun=false}){Text(t("Cancel","إلغاء"))}})
}

@Composable fun CaptionTools(p:Project,enabled:Boolean){
 val c=LocalContext.current
 val scope=rememberCoroutineScope()
 var open by rememberSaveable{mutableStateOf(false)}
 var crop by rememberSaveable{mutableStateOf(false)}
 var selection by rememberSaveable{mutableStateOf("")}
 var lang by rememberSaveable{mutableStateOf(p.language)}
 var removed by remember{mutableStateOf(false)}
 val frames by produceState<List<java.io.File>?>(null,p.id,p.state){
    value=withContext(Dispatchers.IO){c.stripFiles(p)}
 }
 val list=frames?:return
 if(removed || list.isEmpty())return
 var index by rememberSaveable{mutableIntStateOf(list.size/2)}
 val file=list[index.coerceIn(list.indices)]
 OutlinedButton({open=true},enabled=enabled){Text(t("Read captions","قراءة الترجمة"))}
 if(crop)CropDialog({BitmapFactory.decodeFile(file.path)},selection,{crop=false}){v->selection=v;crop=false}
 else if(open)AlertDialog(onDismissRequest={open=false},title={Text(t("On-screen captions","الترجمة على الشاشة"))},
   text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
      Text(t("Find a sample with captions and crop to the caption lines. The same crop is used on all strips. Existing transcripts will be replaced. Strips are deleted on success.",
         "اختر عيّنة تظهر فيها الترجمة، واقصصها حول السطور فقط. يُطبّق القص على كل العينات ويستبدل التفريغ السابق. تُحذف صور الشريط بعد النجاح."))
      val bitmap by produceState<android.graphics.Bitmap?>(null,file,selection){
         value=withContext(Dispatchers.IO){BitmapFactory.decodeFile(file.path)?.let{warp(it,selection.quad())}}
      }
      bitmap?.let{Image(it.asImageBitmap(),null,Modifier.fillMaxWidth().heightIn(max=140.dp))}
      if(list.size>1)Slider(index.toFloat(),{index=it.toInt()},valueRange=0f..list.lastIndex.toFloat())
      OutlinedButton({crop=true}){Text(stamp(file.nameWithoutExtension.toLong())+" · "+t("Crop","تحديد السطور"))}
      ReadingLang(lang){lang=it}
      TextButton({open=false;scope.launch{
         withContext(Dispatchers.IO){c.stripDir(p).deleteRecursively()}
         removed=true
      }}){Text(t("Delete caption strips","حذف صور الترجمة"))}
   }},
   confirmButton={Button({
      open=false
      c.startForegroundService(Intent(c,Processor::class.java).setAction("captions").putExtra("id",p.id)
        .putExtra("lang",lang).putExtra("crop",selection))
   },enabled=enabled){Text(t("Read","قراءة"))}},
   dismissButton={TextButton({open=false}){Text(t("Cancel","إلغاء"))}})
}
