package pro.slide

import android.content.*
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import kotlinx.coroutines.*

@Composable private fun Usage(){
    val c=LocalContext.current
    TextButton({runCatching{c.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://chatgpt.com/settings/usage")))}}){
        Text(t("Manage usage ↗","إدارة استخدام ChatGPT ↗"))
    }
}
@Composable internal fun AccountSettings(enabled:Boolean=true,changed:()->Unit={}){
    var open by remember{mutableStateOf(false)}
    FilledTonalButton({open=true},enabled=enabled,modifier=Modifier.fillMaxWidth()){
        Text(t("Online · accounts and API keys","الإنترنت · الحسابات ومفاتيح API"))
    }
    if(!open)return
    val c=LocalContext.current
    val ar=LocalArabic.current
    val scope=rememberCoroutineScope()
    var name by remember{mutableStateOf("")}
    var key by remember{mutableStateOf("")}
    var index by remember{mutableIntStateOf(0)}
    var error by remember{mutableStateOf("")}
    var work by remember{mutableStateOf<Job?>(null)}
    var items by remember{mutableStateOf(emptyList<Credential>())}
    var remove by remember{mutableStateOf<Credential?>(null)}
    var welcome by remember{mutableStateOf(false)}
    val prefs=remember{c.getSharedPreferences("plan-host",0)}
    LaunchedEffect(Unit){items=withContext(Dispatchers.IO){runCatching{Vault.list(c)}.getOrDefault(emptyList())}}
    fun run(action:suspend ()->Boolean){
        error=""
        work=scope.launch{
            try{
                val ok=withContext(Dispatchers.IO){action()}
                items=withContext(Dispatchers.IO){Vault.list(c)}
                if(!ok)error=if(ar)"حُذف محلياً. راجع إلغاء الوصول عند المزوّد." else "Removed locally. Check revocation with provider."
                name="";key="";changed()
            }catch(e:CancellationException){throw e}
            catch(e:Exception){error=if(ar)"تعذّر الربط أو الحفظ. تحقق من الاتصال وأهلية الحساب." else "Could not connect or save. Check eligibility and connection."}
            finally{work=null}
        }
    }
    fun login(chat:Boolean){
        val label=name.trim().ifEmpty{if(chat)"ChatGPT #${items.count{it.plan}+1}" else "OpenRouter ${items.size+1}"}
        run{
            val item=connectAccount(c,chat,label)
            currentCoroutineContext().ensureActive()
            Vault.save(c,item)
            if(chat && !prefs.getBoolean("welcome",false))withContext(Dispatchers.Main){welcome=true}
            true
        }
    }
    AlertDialog(properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
      onDismissRequest={work?.cancel();open=false},title={Text(t("Accounts & keys","الحسابات والمفاتيح"))},
      text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        if(work!=null){LinearProgressIndicator();Text(t("Waiting for sign-in or secure storage…","بانتظار تسجيل الدخول أو الحفظ الآمن…"))}
        else{
            items.forEach{item->
                Row{
                    Text(item.kind+" · "+item.name,Modifier.weight(1f))
                    TextButton({remove=item}){Text(t("Remove","حذف"))}
                }
            }
            OutlinedTextField(name,{name=it.take(40)},singleLine=true,label={Text(t("Account or key label","اسم الحساب أو المفتاح"))})
            Button({login(true)},Modifier.fillMaxWidth()){Text(t("Continue with ChatGPT","المتابعة باستخدام ChatGPT"))}
            Text(t("Eligible plans or credits. This opens the browser and requests AI access.","للاشتراكات المؤهّلة أو الرصيد. سيُفتح المتصفح لطلب إذن استخدام النموذج."))
            Usage()
            OutlinedButton({login(false)},Modifier.fillMaxWidth()){Text(t("Connect OpenRouter","ربط OpenRouter"))}
            Text(t("Creates an API key on your OpenRouter account. Revoke it there if needed.","ينشئ مفتاحاً على حساب OpenRouter. ألغِه من حسابك عند الحاجة."))
            HorizontalDivider()
            Options(t("Manual API key","مفتاح API يدوي"),Provider.entries.map{it.label},index){index=it;key=""}
            OutlinedTextField(key,{key=it.trim()},singleLine=true,label={Text("API key")},
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),visualTransformation=PasswordVisualTransformation())
            Text(t("Keys are encrypted on this device. Choose one per job. No automatic switching.","تُشفّر المفاتيح على الجهاز. اختر واحداً لكل مهمة، دون تبديل تلقائي."))
            Button({val item=Credential(newId(),name.trim(),Provider.entries[index].name,key)
                run{Vault.save(c,item);true}},enabled=name.isNotBlank() && key.length in 8..4096 && key.all{it.code in 33..126} && !name.contains(key) &&
                    items.none{it.kind==Provider.entries[index].name && it.name==name.trim()}){
                Text(t("Save new key","حفظ مفتاح جديد"))
            }
        }
      }},
      confirmButton={TextButton({work?.cancel();open=false}){Text(t("Close","إغلاق"))}})
    remove?.let{item->AlertDialog(onDismissRequest={remove=null},title={Text(item.name)},
        text={Text(if(item.plan)t("Sign out of ChatGPT here?","تسجيل الخروج من ChatGPT هنا؟") else t("Remove locally? This does not revoke the provider key.","حذف محلي؟ يبقى المفتاح فعّالاً عند المزوّد."))},
        confirmButton={Button({remove=null;run{removeKey(c,item)}}){Text(t("Remove","حذف"))}},
        dismissButton={TextButton({remove=null}){Text(t("Cancel","إلغاء"))}})}
    if(welcome)AlertDialog(onDismissRequest={welcome=false;prefs.edit().putBoolean("welcome",true).apply()},
        title={Text("ChatGPT")},text={Text(t("Eligible requests use your plan or credits. Manage usage in ChatGPT settings.","الطلبات المؤهلة تستهلك من اشتراكك أو رصيدك. راجع الاستخدام في إعدادات ChatGPT."))},
        confirmButton={TextButton({welcome=false;prefs.edit().putBoolean("welcome",true).apply()}){Text(t("OK","حسناً"))}})
}

@Composable internal fun BatchButton(project:Project,before:Boolean,audio:AudioChoice=AudioChoice(),autoHtml:Boolean=false,started:()->Unit){
    var open by remember{mutableStateOf(false)}
    val label=if(before)t("Continue to study notes","متابعة إلى إعداد الملاحظات")
        else t("Study notes","صياغة الملاحظات")
    Button({open=true},modifier=if(before)Modifier.fillMaxWidth() else Modifier){Text(label)}
    if(!open)return
    val c=LocalContext.current
    val ar=LocalArabic.current
    var reload by remember{mutableIntStateOf(0)}
    var keys by remember{mutableStateOf(emptyList<Credential>())}
    var selected by remember{mutableStateOf("")}
    var mode by remember{mutableIntStateOf(if(before)3 else 0)}
    var simple by remember{mutableStateOf(before)}
    var target by remember{mutableIntStateOf(0)}
    var fast by remember{mutableStateOf(false)}
    var grouped by remember{mutableStateOf(true)}
    var pipeline by remember{mutableStateOf(true)}
    val canStream=before && project.voice!="off" && !project.live && !project.photos
    val smart=mode==3
    var language by remember{mutableIntStateOf(if(before && ar)1 else if(before && autoHtml)2 else 0)}
    var budget by remember{mutableIntStateOf(0)}
    val book=before && autoHtml && smart && language in 1..2
    var model by remember{mutableStateOf("")}
    var models by remember{mutableStateOf(emptyList<Pair<String,String>>())}
    var failure by remember{mutableStateOf(false)}
    var consent by remember{mutableStateOf(false)}
    var loading by remember{mutableStateOf(false)}
    val local=remember{c.activeWriter()}
    LaunchedEffect(reload){
        keys=withContext(Dispatchers.IO){runCatching{Vault.list(c).filterNot{it.kind==GROQ}}.getOrDefault(emptyList())}
        selected=keys.firstOrNull{it.id==selected}?.id?:keys.firstOrNull{!smart || it.plan}?.id.orEmpty()
    }
    val account=keys.find{it.id==selected}
    val online=mode>0
    LaunchedEffect(selected,online,reload){
        models=emptyList();model="";failure=false;loading=false
        if(online && account!=null){
            if(account.plan){
                loading=true
                try{
                    models=withContext(Dispatchers.IO){catalog(c,account.id)}
                    check(models.isNotEmpty())
                    model=c.preferredPlanModel(account.id,models)
                }catch(e:CancellationException){throw e}
                catch(e:Exception){failure=true}
                finally{loading=false}
            }else model=Provider.valueOf(account.kind).defaultModel
        }
    }
    val modes=listOf(t("Local Qwen","محلي Qwen"),t("Online","عبر الإنترنت"),t("Hybrid · Qwen","هجين · Qwen"),t("Smart · ChatGPT","ذكي · ChatGPT"))
    val langs=listOf(t("Source","الأصلية"),"العربية","English","Deutsch")
    val estimate=if(smart && !before)key(project.id,target,grouped){
        produceState<Pair<Int,Int>?>(null){
            value=withContext(Dispatchers.IO){
                val items=smartItems(Library.of(c).timeline(project.id),NoteScope.entries[target])
                items.size to estimatedRequests(items,grouped)
            }
        }.value
    }else null
    val valid=(!smart || (account?.plan==true && (before || (estimate?.first?:0)>0))) && (smart || mode==1 || local!=null) && (!online || (account!=null && !loading && !failure &&
        model.matches(Regex("[A-Za-z0-9._:/-]{1,120}")) && (!account.plan || models.any{it.first==model})))
    val scroll=rememberScrollState()
    LaunchedEffect(consent){scroll.scrollTo(0)}
    AlertDialog(onDismissRequest={open=false},title={Text(if(simple)t("Study notes","ملاحظات الدراسة") else if(consent)t("Confirm lecture","تأكيد المحاضرة") else label)},
       text={Column(Modifier.verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(8.dp)){
         if(book){
            if(!consent)Options(t("ChatGPT requests","طلبات ChatGPT"),listOf("5","20",t("All","الكل")),budget){budget=it}
            Text(t("After transcription · HTML in Downloads / SlideExtract","بعد التفريغ · ملف HTML في التنزيلات / SlideExtract"))
            if(budget==2)Text(t("All missing parts, up to 6 extra retries. Uses your plan.","كل الأجزاء الناقصة مع ٦ محاولات إضافية كحد أقصى من حصتك."))
         }
         if(simple){
            if(!book)Text(if(audio.mode!=0 && canStream)t("Groq transcribes the audio. ChatGPT receives the text.","يفرّغ Groq الصوت ويتلقى ChatGPT النص.") else if(canStream)t("The transcript stays on your device until each section is ready. ChatGPT writes notes as the lecture progresses.","يفرّغ جهازك الصوت ويصيغ ChatGPT ملاحظات كل مقطع فور اكتماله.") else t("ChatGPT writes notes from slide text.","يصيغ ChatGPT الملاحظات من نص الشرائح."))
            Options(t("Notes language","لغة الملاحظات"),langs,language){language=it}
            if(account?.plan==true){
                CredentialPicker(keys.filter{it.plan},selected,true){if(it!=selected){model="";models=emptyList();selected=it}}
                AccountSettings{reload++}
                if(loading)LinearProgressIndicator()
                if(failure)TextButton({reload++}){Text(t("Retry connection","إعادة الاتصال"))}
                if(models.isNotEmpty())PlanPicker(account.id,models,model){model=it}
            }else AccountSettings{reload++}
            TextButton({simple=false}){Text(t("Other models and settings","نماذج وإعدادات أخرى"))}
         }else if(!consent){
            Options(t("Mode","الوضع"),modes,mode){
                mode=it
                target=0
                if(it==3)keys.firstOrNull{key->key.plan}?.let{key->selected=key.id}
            }
            Options(t("Language","اللغة"),langs,language){language=it}
            if(smart && language==0)Text(t("Source may mix languages. Select a language for all notes.",
                "قد تجمع «الأصلية» أكثر من لغة. اختر «العربية» لشرح جميع الشرائح بالعربية."))
            if(online){
                AccountSettings{reload++}
                if(account!=null){
                    CredentialPicker(keys,selected,true){if(it!=selected){model="";models=emptyList();selected=it}}
                    if(account.plan){
                        Text(t("Using ChatGPT plan","باستخدام اشتراك ChatGPT"))
                        Usage()
                        if(loading)LinearProgressIndicator()
                        if(failure)TextButton({reload++}){Text(t("Model list unavailable · retry","تعذّر تحميل النماذج · إعادة المحاولة"))}
                        if(models.isNotEmpty())PlanPicker(account.id,models,model){model=it}
                    }else OutlinedTextField(model,{model=it.trim()},singleLine=true,label={Text(t("Model ID","معرّف النموذج"))})
                }
            }
         }else{
            Text(project.title)
            Text(modes[mode]+" · "+langs[language])
            if(online)Text(account?.kind+" · "+account?.name+"\n"+model)
         }
         if(book && simple){
            Text(t("ChatGPT receives only authorised slide and transcript text in batches of up to 16 parts. Plan usage applies. The provider may retain the text.","أرسل فقط ما يحق لك مشاركته. يتلقى ChatGPT نص الشرائح والتفريغ فقط ضمن دفعات حتى ١٦ جزءاً. تُستهلك حصتك وقد يُحتفظ بالنص."))
         }else if(simple){
            Text(t("Uses your ChatGPT plan. Only send content you may share. Slide text and transcripts for this lecture are sent in groups of up to four. Failed groups may use extra requests. The provider may retain text. ChatGPT receives no audio, video or images.","يُرسل نص الشرائح والتفريغ لهذه المحاضرة إلى ChatGPT ضمن مجموعات من أربع شرائح كحد أقصى. قد تُعاد الطلبات وتُستهلك حصة إضافية من اشتراكك. أرسل فقط ما يحق لك مشاركته. قد يُحتفظ بالنص. لا يتلقى ChatGPT الصور أو الصوت أو الفيديو."),style=MaterialTheme.typography.bodySmall)
         }else{
         if(smart){
            Text(t("ChatGPT plan for all pending notes. No Qwen or API fallback.","اشتراك ChatGPT لكل المسودات المطلوبة دون Qwen أو تحويل إلى API."))
            if(account?.plan!=true)Text(t("Connect and select ChatGPT.","اربط حساب ChatGPT واختره."))
            if(!consent && !book){
                Setting(t("Group up to four slides","تجميع حتى أربع شرائح في الطلب"),grouped){grouped=it}
                if(canStream)Setting(t("Write notes during transcription","بدء الصياغة أثناء التفريغ"),pipeline){pipeline=it}
            }
            if(grouped && !book)Text(t("Malformed groups retry as individual slides and can use extra quota.",
              "إذا تعذّر مطابقة الرد، تُعاد المجموعة كطلبات فردية وقد تُستهلك حصة إضافية."))
            if(canStream && pipeline && !book)Text(t("Only finished intervals are sent while Whisper continues.",
              "تُرسل نصوص المقاطع المكتملة أثناء متابعة التفريغ محلياً."))
            if(before && project.voice!="off"){
                if(audio.mode!=0)Text("Groq · Whisper Large V3 Turbo") else if(!consent && c.qualitySpeech())Row{
                    Checkbox(fast,{fast=it})
                    Text(t("Fast local speech · Whisper Base (may miss terms)","تفريغ محلي سريع · Whisper Base (قد يخطئ بالمصطلحات)"))
                }else Text(if(fast)"Whisper Base" else if(c.qualitySpeech())"Whisper Small" else "Whisper Base")
            }else Text(if(before)t("Speech is off. Slides only.","الصوت معطّل. الشرائح فقط.") else
                t("Uses existing text. No new transcription.","يستخدم النص الموجود دون إعادة التفريغ."))
            if(!before){
                val targets=listOf(t("Missing only","الناقص فقط"),t("Missing + problem drafts","الناقص والمسودات المتعثّرة"),t("All unapproved","كل غير المعتمد"))
                if(!consent)Options(t("Slides","الشرائح"),targets,target){target=it}
                else Text(targets[target])
                if(estimate==null)LinearProgressIndicator()
                estimate?.let{(n,calls)->
                    Text(t("$n slides · about $calls requests","$n شريحة · حوالي $calls طلب"))
                    if(n==0)Text(t("No eligible text. Change the selection or export saved drafts.","لا نصوص مؤهلة. غيّر نطاق الشرائح أو صدّر المسودات المحفوظة."))
                }
            }
         }
         if(!smart && mode!=1)Text(local?.label?:t("Install Qwen from Models first.","ثبّت Qwen أولاً من النماذج."))
         if(mode==2)Text(t("Online for low OCR confidence, warnings or conflicting sources. Other slides use local Qwen.","الإنترنت للقراءة الضعيفة أو التحذيرات أو تعارض النصوص. البقية محلياً عبر Qwen."))
         if(smart && target==1)Text(t("Retries missing notes, raw source copies and notes with unsupported numbers. May replace unapproved work. Uses your plan.",
            "يشمل الناقص والنص الخام والمسودات ذات الأرقام غير الموثّقة. قد تُستبدل مسودات غير معتمدة وتُستهلك حصة من الاشتراك."))
         else if(smart && target==2)Text(t("All unapproved drafts will be rewritten. This uses the plan again. Approved notes stay untouched.","ستُعاد كتابة كل المسودات غير المعتمدة وسيُستهلك الاشتراك مجدداً. تبقى المعتمدة محفوظة."))
         else Text(t("Skips current drafts and approved slides. Pause between requests. Run again to continue missing drafts.",
            "يتجاوز المسودات الحالية والشرائح المعتمدة. التوقف بين الطلبات. أعد التشغيل لاستكمال الناقص."))
         if(online){
            Text(t("One consent covers all eligible slides, including new ones extracted in this run. OCR and speech text including repeat visits go to the selected provider. Long slides may require several requests. The notes provider receives no video, audio or images.",
               "موافقة واحدة لكل الشرائح المؤهّلة، بما فيها المستخرجة في هذه الجولة. يُرسل نص الشريحة والتفريغ بما فيه تكرار الشرح للمزوّد المحدّد. قد تحتاج الشريحة الطويلة عدة طلبات. لا يتلقى مزوّد الملاحظات ملفات الصوت أو الفيديو أو الصور."))
            Text(t("Only send authorised content. The provider may retain it. Plan usage or charges apply. OpenRouter routes text to other model providers.",
               "أرسل فقط ما يحق لك مشاركته. قد يحتفظ المزوّد بالنص. تُستهلك حصّة أو رصيد وقد تُحتسب رسوم. يمرّر OpenRouter النص لمزوّدين آخرين."))
         }
       }}},
       confirmButton={Button(onClick={
           if(!consent && !simple)consent=true
           else{
              val intent=Intent(c,Processor::class.java).setAction(if(book)"videoBook" else if(before)"extractBatch" else "batch")
                .putExtra("id",project.id).putExtra("batch",listOf("local","remote","hybrid","smart")[mode])
                .putExtra("overlapSpeech",smart && canStream && pipeline)
                .putExtra("grouped",smart && grouped)
                .putExtra("fastSpeech",smart && before && fast)
                .putExtra("noteScope",NoteScope.entries[target].name)
                .putExtra("lang",listOf("source","ar","en","de")[language])
              intent.putExtra("autoHtml",before && autoHtml).putExtra("cap",listOf(5,20,Int.MAX_VALUE)[budget]).putExtra("allParts",budget==2)
              if(online)intent.putExtra("account",selected).putExtra("model",model)
              try{c.startForegroundService(audio.attach(intent));open=false;started()}
              catch(e:Exception){c.message(if(ar)"تعذّر بدء المهمة" else "Could not start")}
           }
       },enabled=valid){Text(if(!consent && !simple)t("Review","مراجعة")else if(book)t("Agree & create HTML","أوافق وأبدأ إنشاء HTML")else if(online)t("Agree and start","أوافق وأبدأ") else t("Start","ابدأ"))}},
       dismissButton={TextButton({if(consent)consent=false else open=false}){Text(t("Back","رجوع"))}})
}

@Composable internal fun CredentialPicker(items:List<Credential>,selected:String,enabled:Boolean,onPick:(String)->Unit){
    var expanded by remember{mutableStateOf(false)}
    val active=items.firstOrNull{it.id==selected}
    Box{
        OutlinedButton({expanded=true},enabled=enabled,modifier=Modifier.fillMaxWidth()){
            Text((active?.let{it.kind+" · "+it.name}?:t("Choose saved key","اختيار مفتاح محفوظ"))+" ▾")
        }
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}){
            items.forEachIndexed{index,item->
                DropdownMenuItem(text={Text((if(item.id==selected)"✓ " else "")+"${index+1} · "+item.kind+" · "+item.name)},
                    onClick={expanded=false;onPick(item.id)})
            }
        }
    }
}
