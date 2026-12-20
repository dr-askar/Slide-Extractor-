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
    Button({open=true},Modifier.fillMaxWidth()){Text(t("Reprocess & save HTML","إعادة معالجة المحاضرة وحفظ HTML"))}
    if(!open)return
    var slides by remember{mutableStateOf<List<Slide>?>(null)}
    var before by remember{mutableStateOf(emptyList<Slide>())}
    var after by remember{mutableStateOf(emptyList<Slide>())}
    var saving by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    var failed by remember{mutableStateOf(false)}
    var ai by remember{mutableStateOf(false)}
    var reload by remember{mutableIntStateOf(0)}
    var accounts by remember{mutableStateOf(emptyList<Credential>())}
    var selectedId by remember{mutableStateOf("")}
    var account by remember{mutableStateOf<Credential?>(null)}
    var models by remember{mutableStateOf(emptyList<Pair<String,String>>())}
    var model by remember{mutableStateOf("")}
    var loading by remember{mutableStateOf(false)}
    var language by remember{mutableIntStateOf(if(ar)0 else 1)}
    var limit by remember{mutableIntStateOf(0)}
    LaunchedEffect(p.id){
        try{
            val result=withContext(Dispatchers.IO){
                val rows=Library.of(c).forExport(p.id)
                val updated=if(p.audioOnly)rows else reviewRows(rows,p.screen && p.captions){!isActive}
                Triple(rows,updated,reviewCards(updated))
            }
            before=result.first
            after=result.second
            slides=result.third
        }
        catch(e:CancellationException){throw e}
        catch(e:Exception){failed=true}
    }
    LaunchedEffect(ai,reload,selectedId){
        account=null;models=emptyList();model="";loading=ai
        if(ai)try{
            accounts=withContext(Dispatchers.IO){Vault.list(c).filter{it.plan}}
            val key=accounts.firstOrNull{it.id==selectedId}?:accounts.firstOrNull()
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
    fun applyLocal(undo:Boolean){
        saving=true
        scope.launch{
            try{
                withContext(Dispatchers.IO){
                    val db=Library.of(c)
                    if(undo)db.undoReview(p.id) else db.applyReview(p.id,before,after)
                }
                open=false
            }catch(e:CancellationException){throw e}
            catch(_:Exception){failed=true}
            finally{saving=false}
        }
    }
    AlertDialog(onDismissRequest={if(!saving)open=false},title={Text(t("Reprocess lecture","إعادة معالجة المحاضرة"))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(failed)Text(t("Could not check the slides","تعذّر فحص الشرائح"))
            else if(slides==null || saving){
                Text(t("Checking saved images on this device…","فحص الصور المحفوظة على الجهاز…"))
                LinearProgressIndicator()
            }
            slides?.let{list->
                val original=before.count{!it.hidden}
                val removed=original-list.size
                if(removed>0)Text(t("$original captures → ${list.size} groups","دمج $original لقطة في ${list.size} مجموعة"))
                else Text(t("No new repeats detected","ما في تكرارات جديدة مؤكدة"))
                val deck=list.filterNot{it.meetingInterval()}
                val n=deck.count{it.transcript.isBlank()}
                if(deck.size<list.size)Text(t("${list.size-deck.size} meeting intervals saved separately and excluded from AI","حُفظت ${list.size-deck.size} فترات اجتماع منفصلة دون إرسالها للذكاء الاصطناعي"))
                Text(t("${deck.size} slides · $n without speech","${deck.size} شريحة · $n بلا تفريغ"))
                if(n>0)Text(deck.filter{it.transcript.isBlank()}.take(4).joinToString(" · "){stamp(it.time)})
                if(p.captions)Text(t("Visible captions can miss speech.","ترجمة الشاشة قد تفوّت بعض الكلام."))
            }
            Text(t("Local grouping keeps original images and speech. Save an offline HTML copy or apply in the app.","الدمج محلي ويحافظ على الصور والنص. احفظ ملف HTML أو طبّق الدمج داخل التطبيق."))
            if(BuildConfig.ASSISTED)Setting(t("Add ChatGPT explanation","إضافة شرح بالذكاء الاصطناعي · ChatGPT"),ai){ai=it}
            if(!ai && slides!=null && !failed && !saving){
                if(before!=after)Button({applyLocal(false)},Modifier.fillMaxWidth()){Text(t("Apply grouping only","دمج التكرار داخل التطبيق"))}
                if(before.any{it.reviewRepeat() || it.meetingInterval()})TextButton({applyLocal(true)}){Text(t("Undo previous grouping","تراجع عن الدمج السابق"))}
            }
            if(ai){
                if(accounts.isNotEmpty())CredentialPicker(accounts,account?.id?:selectedId,true){if(it!=account?.id){account=null;models=emptyList();model="";selectedId=it;reload++}}
                AccountSettings{reload++}
                if(loading)LinearProgressIndicator()
                else if(account==null || models.isEmpty())TextButton({reload++}){Text(t("Retry connection","إعادة الاتصال"))}
                else{
                    PlanPicker(account!!.id,models,model){model=it}
                    Options(t("Language","اللغة"),listOf("العربية","English"),language){language=it}
                    Options(t("Request limit","سقف طلبات الصياغة"),listOf("5","20",t("All","الكل")),limit){limit=it}
                    if(plan!=null && model.isNotBlank()){
                        Text(t("Rewrites unapproved drafts. Changing models can require new requests.","يعيد صياغة المسودات غير المعتمدة. تغيير النموذج قد يحتاج طلبات جديدة."),style=MaterialTheme.typography.bodySmall)
                        val remaining=plan.missing.size
                        if(limit==2 && remaining>0)Text(t("All pending parts · up to ${minOf(6,remaining*2)} extra requests for missing replies.","كل الأجزاء الناقصة · حتى ${minOf(6,remaining*2)} طلبات إضافية عند التعثر."))
                        if(plan.items.size>plan.missing.sumOf{it.size})Text(t("Saved explanations will be reused.","سيتم استكمال الشرح من حيث توقف."))
                        Text(t("$cap of $remaining requests · about $kb KiB of source text","$cap من $remaining طلب صياغة · نحو $kb كيلوبايت من نص المصدر"))
                        Text(t("Only permitted OCR and transcript text goes to ChatGPT. Uses plan quota. The provider may retain it. Saved replies are reused. Remaining parts keep their source.","تُرسل نصوص الشرائح والتفريغ فقط إلى ChatGPT من حصتك وقد يحتفظ بها. أرسل ما يحق لك مشاركته فقط. تُحفظ الأجوبة الناجحة وتبقى الأجزاء المتبقية بنصها الأصلي."))
                    }
                }
            }
        }
    },confirmButton={TextButton({
        val ready=plan?:return@TextButton
        pending=Intent(c,Processor::class.java).setAction("export").putExtra("id",p.id)
            .putExtra("lectureBook",true).putExtra("applyReview",true).putExtra("snapshot",ready.fingerprint)
            .putExtra("allParts",ai && limit==2).putExtra("cap",cap).putExtra("lang",if(language==0)"ar" else "en")
            .putExtra("account",if(ai)account?.id.orEmpty() else "").putExtra("model",if(ai)model else "")
        save.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply{
            addCategory(Intent.CATEGORY_OPENABLE);type="text/html"
            putExtra(Intent.EXTRA_LOCAL_ONLY,true);putExtra(Intent.EXTRA_TITLE,p.title+"-Lecture.html")
        })
    },enabled=!saving && !failed && pending==null && plan!=null && plan.slides.isNotEmpty() && (!ai || (!loading && model.isNotEmpty() && models.any{it.first==model} && account!=null))){
        Text(if(cap>0 && plan!=null && plan.items.size>plan.missing.sumOf{it.size})t("Resume & save","استكمال الشرح وحفظه")else if(cap>0)t("Agree, group & save","أوافق على الدمج والحفظ")else t("Group & save HTML","دمج وحفظ HTML"))
    }},dismissButton={TextButton({open=false},enabled=!saving){Text(t("Close","إغلاق"))}})
}

@Composable internal fun LastLectureFile(p:Project){
    val c=LocalContext.current
    val prefs=c.getSharedPreferences("videoHtml",Context.MODE_PRIVATE)
    val raw=prefs.getString("uri_"+p.id,null)
    val status=prefs.getString("status_"+p.id,null)
    if(status!=null)Text(status,style=MaterialTheme.typography.bodySmall)
    if(raw!=null)OutlinedButton({
        try{
            c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse(raw),"text/html")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }catch(e:Exception){c.message("Downloads / SlideExtract · التنزيلات")}
    },Modifier.fillMaxWidth()){Text(t("Open last HTML · Downloads / SlideExtract","فتح آخر ملف HTML · التنزيلات / SlideExtract"))}
}
