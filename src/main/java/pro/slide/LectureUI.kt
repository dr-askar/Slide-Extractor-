package pro.slide

import android.content.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable internal fun LectureButton(p:Project){
    val c=LocalContext.current
    val ar=LocalArabic.current
    var open by remember{mutableStateOf(false)}
    var pending by remember{mutableStateOf<Intent?>(null)}
    val save=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){res->
        val job=pending
        pending=null
        val uri=res.data?.data
        if(res.resultCode==android.app.Activity.RESULT_OK && uri!=null && job!=null){
            try{c.startForegroundService(job.setData(uri));open=false}
            catch(e:Exception){c.message(if(ar)"تعذّر البدء" else "Could not start")}
        }
    }
    Button({open=true},Modifier.fillMaxWidth()){Text(t("Review & create lecture","مراجعة وإنشاء ملف المحاضرة"))}
    if(!open)return
    var slides by remember{mutableStateOf<List<Slide>?>(null)}
    var failed by remember{mutableStateOf(false)}
    var ai by remember{mutableStateOf(false)}
    var reload by remember{mutableIntStateOf(0)}
    var account by remember{mutableStateOf<Credential?>(null)}
    var models by remember{mutableStateOf(emptyList<Pair<String,String>>())}
    var model by remember{mutableStateOf("")}
    var loading by remember{mutableStateOf(false)}
    var language by remember{mutableIntStateOf(if(ar)0 else 1)}
    var limit by remember{mutableIntStateOf(0)}
    LaunchedEffect(p.id){
        try{slides=withContext(Dispatchers.IO){lectureSlides(p,Library.of(c).forExport(p.id))}}
        catch(e:CancellationException){throw e}
        catch(e:Exception){failed=true}
    }
    LaunchedEffect(ai,reload){
        account=null;models=emptyList();model="";loading=ai
        if(ai)try{
            val key=withContext(Dispatchers.IO){Vault.list(c).firstOrNull{it.plan}}
            account=key
            if(key!=null){
                models=withContext(Dispatchers.IO){catalog(c,key.id)}
                model=c.preferredPlanModel(key.id,models)
            }
        }catch(e:CancellationException){throw e}
        catch(_:Exception){model=""}
        finally{loading=false}
    }
    val lang=if(language==0)"Arabic" else "English"
    val plan=key(slides,model,lang,ai){
        produceState<LecturePlan?>(null){
            val list=slides?:return@produceState
            try{value=withContext(Dispatchers.IO){LecturePlan(c,p,list,if(ai)model else "",lang)}}
            catch(e:CancellationException){throw e}
            catch(e:Exception){failed=true}
        }.value
    }
    val cap=if(!ai || plan==null)0 else minOf(plan.missing.size,listOf(5,20,Int.MAX_VALUE)[limit])
    val kb=remember(plan,cap){((plan?.missing?.take(cap)?.sumOf{groupPrompt(it).toByteArray().size.toLong()}?:0L)+1023)/1024}
    AlertDialog(onDismissRequest={open=false},title={Text(t("Lecture review","مراجعة المحاضرة"))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(failed)Text(t("Could not check the slides","تعذّر فحص الشرائح"))
            else if(slides==null)LinearProgressIndicator()
            slides?.let{list->
                val n=list.count{it.transcript.isBlank()}
                Text(t("${list.size} slides · $n without speech","${list.size} شريحة · $n بلا تفريغ"))
                if(n>0)Text(list.filter{it.transcript.isBlank()}.take(4).joinToString(" · "){stamp(it.time)})
                if(p.captions)Text(t("Visible captions can miss speech.","ترجمة الشاشة قد تفوّت بعض الكلام."))
            }
            Text(t("Offline HTML with clear slides and expandable saved text.","ملف HTML يفتح دون إنترنت. تظهر كل شريحة ومعها النص المحفوظ."))
            if(BuildConfig.ASSISTED)Setting(t("Explain with ChatGPT","صياغة الشرح عبر ChatGPT"),ai){ai=it}
            if(ai){
                if(loading)LinearProgressIndicator()
                else if(account==null)AccountSettings{reload++}
                else if(models.isEmpty())TextButton({reload++}){Text(t("Retry connection","إعادة الاتصال"))}
                else{
                    Text(account!!.name)
                    PlanPicker(account!!.id,models,model){model=it}
                    Options(t("Language","اللغة"),listOf("العربية","English"),language){language=it}
                    Options(t("Request limit","سقف طلبات الصياغة"),listOf("5","20",t("All","الكل")),limit){limit=it}
                    if(plan!=null && model.isNotBlank()){
                        Text(t("Changing models can require new requests.","تغيير النموذج قد يحتاج طلبات جديدة."),style=MaterialTheme.typography.bodySmall)
                        val remaining=plan.missing.size
                        Text(t("$cap of $remaining requests · about $kb KiB of source text","$cap من $remaining طلب صياغة · نحو $kb كيلوبايت من نص المصدر"))
                        Text(t("Only permitted OCR and transcript text goes to ChatGPT. Uses plan quota. The provider may retain it. Saved replies are reused. Remaining parts keep their source.","تُرسل نصوص الشرائح والتفريغ فقط إلى ChatGPT من حصتك وقد يحتفظ بها. أرسل ما يحق لك مشاركته فقط. تُحفظ الأجوبة الناجحة وتبقى الأجزاء المتبقية بنصها الأصلي."))
                    }
                }
            }
        }
    },confirmButton={TextButton({
        val ready=plan?:return@TextButton
        pending=Intent(c,Processor::class.java).setAction("export").putExtra("id",p.id)
            .putExtra("lectureBook",true).putExtra("snapshot",ready.fingerprint)
            .putExtra("cap",cap).putExtra("lang",if(language==0)"ar" else "en")
            .putExtra("account",if(ai)account?.id.orEmpty() else "").putExtra("model",if(ai)model else "")
        save.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply{
            addCategory(Intent.CATEGORY_OPENABLE);type="text/html"
            putExtra(Intent.EXTRA_LOCAL_ONLY,true);putExtra(Intent.EXTRA_TITLE,p.title+"-Lecture.html")
        })
    },enabled=!failed && pending==null && plan!=null && plan.slides.isNotEmpty() && (!ai || (!loading && model.isNotEmpty() && models.any{it.first==model} && account!=null))){
        Text(if(cap>0)t("Agree & save","أوافق وأحفظ")else t("Save locally","حفظ محلي"))
    }},dismissButton={TextButton({open=false}){Text(t("Close","إغلاق"))}})
}
