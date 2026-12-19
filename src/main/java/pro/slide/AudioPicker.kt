package pro.slide

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import kotlinx.coroutines.*

@Composable internal fun rememberAudioChoice()=rememberSaveable{mutableStateOf(AudioChoice())}

@Composable internal fun AudioPicker(value:AudioChoice,live:Boolean,change:(AudioChoice)->Unit){
    if(!BuildConfig.ASSISTED)return
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    var chosen by remember{mutableIntStateOf(0)}
    val labels=listOf(t("On device","على الجهاز"),t("Groq · free limits","Groq · حدود المجاني"),t("Groq · paid","Groq · مدفوع"))
    Options(t("Transcription","التفريغ"),labels,value.mode){
        if(it==0)change(AudioChoice()) else chosen=it
    }
    if(value.mode>0)TextButton({chosen=value.mode}){Text(t("Manage Groq keys","إدارة مفاتيح Groq"))}
    if(value.mode>0 && live)Text(if(value.during)t("Send while recording","الإرسال أثناء التسجيل") else t("Send after recording","الإرسال بعد التسجيل"))
    if(chosen==0)return
    var slot by remember(chosen){mutableIntStateOf(0)}
    val name=audioSlots(chosen==2)[slot]
    var backups by remember(chosen){mutableStateOf(true)}
    var allowLocal by remember(chosen){mutableStateOf(true)}
    var loading by remember(name){mutableStateOf(true)}
    var saved by remember(name){mutableStateOf<Credential?>(null)}
    var key by remember(name){mutableStateOf("")}
    var during by remember(chosen){mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf(false)}
    LaunchedEffect(name){saved=withContext(Dispatchers.IO){runCatching{Vault.list(c).find{it.kind==GROQ && it.name==name}}.getOrNull()};loading=false}
    val valid=key.startsWith("gsk_") && key.length in 12..256 && key.all{it.code in 33..126}
    fun save(next:Boolean){
          val mode=chosen
          error=false
          busy=true
          scope.launch{
             try{
                val item=saved?:Credential(newId(),name,GROQ,key).also{
                    withContext(Dispatchers.IO){Vault.save(c,it)}
                }
                if(next)slot++ else {
                    change(AudioChoice(mode,item.id,live && during,allowLocal,backups));chosen=0
                }
             }catch(_:Exception){error=true}finally{busy=false}
          }
    }
    AlertDialog(properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
      onDismissRequest={if(!busy)chosen=0},title={Text(labels[chosen])},
      text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
         Options(t("Key for this lecture","مفتاح المحاضرة"),listOf("1","2","3"),slot){if(!busy)slot=it}
         Setting(t("Try saved backup keys in this tier","جرّب مفاتيح احتياطية محفوظة بنفس الفئة"),backups){backups=it}
         if(backups)Text(t("Use keys from one account. After a short shared limit, the next key retries. Long limits use local fallback if enabled. Paid uploads with uncertain delivery are not repeated.",
           "استخدم مفاتيح من حساب واحد. بعد انتظار قصير ينتقل للمفتاح التالي. عند نفاد الحصّة لفترة طويلة يكمل محلياً إذا سمحت. إذا انقطع الاتصال أثناء رفع مدفوع لا نكرّر الطلب تلقائياً."))
         Setting(t("Allow local Whisper if Groq stops","اسمح بالتفريغ المحلي إذا توقّف Groq"),allowLocal){allowLocal=it}
         Text(t("Send only permitted lecture audio to Groq in short clips. Slides stay local. Short limits retry automatically. Longer stops preserve progress.",
             "أرسل فقط صوتاً مأذوناً بمشاركته. يستقبل Groq مقاطع صوتية قصيرة دون الصور. ينتظر التطبيق عند الحد المؤقت ويحفظ التقدّم عند التوقف."))
         Text(if(chosen==1)t("Use a free Groq account only. The app limits clips to 9 requests/minute, 96/day and 29 audio min/hour. It cannot verify your plan. A paid key may incur charges.",
            "استخدم مفتاح حساب Groq مجاني فقط. حد التطبيق ٩ طلبات بالدقيقة و٩٦ باليوم و٢٩ دقيقة صوت بالساعة. لا يمكن التحقّق من خطتك وقد يُحاسبك المزوّد عند استعمال مفتاح مدفوع.")
            else t("Pay per use. App limit 48 audio hours per rolling 30 days, about USD 1.92 at USD 0.04/hour. Provider billing may differ.",
            "الدفع حسب الاستخدام. حد التطبيق ٤٨ ساعة صوت لكل ٣٠ يوماً، حوالي ١٫٩٢ دولار بسعر ٤ سنتات للساعة. قد تختلف الفاتورة."))
         if(live)Setting(t("Send clips while recording","أرسل المقاطع أثناء التسجيل"),during){during=it}
         if(loading)CircularProgressIndicator() else if(saved==null){
            TextButton({runCatching{c.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://console.groq.com/keys")))}}){Text(t("Get a Groq key ↗","إنشاء مفتاح Groq ↗"))}
            OutlinedTextField(key,{key=it.trim()},singleLine=true,label={Text("Groq API key")},
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),visualTransformation=PasswordVisualTransformation())
            Text(t("Encrypted on this device","يُحفظ المفتاح مشفّراً على الجهاز"))
         }else Text(t("Saved key ✓","مفتاح محفوظ ✓"))
         if(!loading && slot<2 && backups)TextButton(enabled=!busy && (saved!=null || valid),onClick={save(true)}){
             Text(t("Save and add another key","احفظ وأضف مفتاحاً آخر"))
         }
         if(error)Text(t("Could not save key","تعذّر حفظ المفتاح"))
      }},
      confirmButton={Button(onClick={save(false)},enabled=!busy && !loading && (saved!=null || valid)){
          Text(t("Allow for this lecture","أوافق لهذه المحاضرة"))
      }},dismissButton={TextButton({chosen=0},enabled=!busy){Text(t("Cancel","إلغاء"))}})
}

@Composable internal fun SavePlayback(p:Project){
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    val file=remember(p.id){c.recording(p)}
    if(file.length()<8000)return
    val picker=rememberLauncherForActivityResult(CreateDocument("audio/wav")){u->
        if(u!=null)scope.launch{
            val ok=withContext(Dispatchers.IO){runCatching{
                requireNotNull(c.contentResolver.openOutputStream(u)).use{out->
                    out.write(waveHeader(file.length().toInt()))
                    file.inputStream().use{it.copyTo(out)}
                }
            }.isSuccess}
            c.message(if(ok)"WAV ✓" else "تعذّر الحفظ · Failed")
        }
    }
    OutlinedButton({picker.launch(p.title+".wav")}){Text(t("Save audio","حفظ الصوت"))}
}
