package pro.slide

import android.app.Activity
import android.content.Intent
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
       Text(t("Base is built in. Small is optional, uses more memory and can be slower. Pick the speaker’s language for a single-language lecture. For mixed speech try Auto.",
       "نموذج Base مدمج. نموذج Small اختياري، أبطأ ويحتاج ذاكرة أكبر. حدّد لغة المحاضر إذا كانت واحدة، وجرّب التلقائي إذا كان يخلط بين لغتين."))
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
 var rerun by rememberSaveable{mutableStateOf(false)}
 var lang by rememberSaveable{mutableStateOf(if(p.voice=="off")"auto" else p.voice)}
 val picker=rememberLauncherForActivityResult(StartActivityForResult()){res->
    val u=res.data?.data
    if(res.resultCode==Activity.RESULT_OK && u!=null)scope.launch{
      onBusy("VTT / SRT")
      try{
        val n=withContext(Dispatchers.IO){attachCaptions(c,p,db,u)}
        c.message("✓  $n")
      }catch(e:Exception){c.message(e.message?:"Check file")}
      finally{onBusy("")}
    }
 }
 OutlinedButton({confirm=true},enabled=enabled){Text("Zoom · VTT / SRT")}
 OutlinedButton({rerun=true},enabled=enabled){Text(t("New transcript","تفريغ جديد"))}
 if(confirm || rerun)AlertDialog(onDismissRequest={confirm=false;rerun=false},
   title={Text(if(confirm)"Zoom · VTT / SRT" else t("New transcript","تفريغ جديد"))},
   text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
     if(rerun){
        SpokenLang(lang){lang=it}
        Text(if(c.qualitySpeech())"Whisper Small" else "Whisper Base")
     }else Text(t("Choose a timed VTT or SRT file starting at the same time as this recording.",
              "اختر ملف VTT أو SRT بتوقيت يبدأ مع التسجيل نفسه."))
     Text(t("Replaces existing speech and summaries. Your slides, OCR and notes stay unchanged.",
      "سيحلّ التفريغ الجديد محلّ التفريغ والخلاصة السابقين. تبقى الشرائح ونصوصها وملاحظاتك."))
   }},
   confirmButton={Button({
      if(confirm){confirm=false;picker.launch(localDocument())}
      else{
        rerun=false
        scope.launch{
          onBusy("Whisper")
          try{
             withContext(Dispatchers.IO){
                db.writeBatch(db.timeline(p.id).map{it.copy(spoken=false)})
                db.save(p.copy(voice=lang,state="Audio paused"))
             }
             c.startForegroundService(Intent(c,Processor::class.java).setAction("speech").putExtra("id",p.id))
          }catch(e:Exception){c.message(e.message?:"Could not start")}
          finally{onBusy("")}
        }
      }
   },enabled=confirm || lang!="off"){Text(if(confirm)t("Choose file","اختيار ملف") else t("Transcribe","تفريغ"))}},
   dismissButton={TextButton({confirm=false;rerun=false}){Text(t("Cancel","إلغاء"))}})
}
