package pro.slide

import android.content.Intent
import android.net.Uri
import android.util.AtomicFile
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.*
import java.io.File

@Composable internal fun Options(title:String,options:List<String>,selected:Int,choose:(Int)->Unit){
    var open by remember{mutableStateOf(false)}
    Box {
        OutlinedButton({open=true},Modifier.fillMaxWidth()){
            Text(title+" · "+options[selected]+" ▾")
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false}){
            options.forEachIndexed{i,name->DropdownMenuItem(text={Text(name)},onClick={open=false;choose(i)})}
        }
    }
}

@Composable internal fun StudyAssistant(slide:Slide){
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    var open by remember{mutableStateOf(false)}
    var saved by remember{mutableStateOf("")}
    val file=remember(slide.id){AtomicFile(File(c.noBackupFilesDir,"slides/${slide.project}/assistant-${slide.id}.txt"))}
    LaunchedEffect(file){saved=withContext(Dispatchers.IO){runCatching{file.readFully().decodeToString()}.getOrDefault("")}}
    OutlinedButton({open=true},Modifier.fillMaxWidth()){Text(t("Study assistant · optional","مساعد الدراسة · اختياري"))}
    if(saved.isNotEmpty()){
        ElevatedCard{
            Column(Modifier.padding(12.dp)){
                Text(t("External AI · saved separately","مساعد خارجي · محفوظ بشكل منفصل"),color=MaterialTheme.colorScheme.primary)
                SelectionContainer{Text(saved)}
                TextButton({scope.launch{withContext(Dispatchers.IO){file.delete()};saved=""}}){
                    Text(t("Remove saved answer","حذف الإجابة المحفوظة"))
                }
            }
        }
    }
    if(!open)return
    val localScope=rememberCoroutineScope()
    var mode by remember{mutableIntStateOf(0)}
    var provider by remember{mutableStateOf(Provider.ROUTER)}
    var task by remember{mutableStateOf(StudyTask.VERIFY)}
    var model by remember{mutableStateOf(provider.defaultModel)}
    var token by remember{mutableStateOf("")}
    var lang by remember{mutableIntStateOf(0)}
    var excerpt by remember{mutableStateOf("")}
    var pending by remember{mutableStateOf<StudyQuery?>(null)}
    var answer by remember{mutableStateOf<StudyReply?>(null)}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    val ar=LocalArabic.current
    val scroll=rememberScrollState()
    fun top(){localScope.launch{scroll.scrollTo(0)}}
    val languages=listOf("the language of the supplied material","Arabic","English","German")
    val query=StudyQuery(provider,model.trim(),task,languages[lang],excerpt)
    val reviewing=pending
    val reply=answer
    val fail=t("Could not save locally.","تعذر الحفظ على الجهاز.")
    val saving=remember{mutableStateOf(false)}
    AlertDialog(
        properties=DialogProperties(securePolicy=SecureFlagPolicy.SecureOn),
        onDismissRequest={if(!busy && !saving.value)open=false},
        title={Text(when{
            reply!=null->t("External AI · verify","معلومات خارجية · راجعها")
            reviewing!=null->t("Review before sending","مراجعة قبل الإرسال")
            else->t("Study assistant","مساعد الدراسة")
        })},
        text={Column(Modifier.verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
            when{
                reply!=null && reviewing!=null->{
                    Text(reviewing.provider.label+" · "+reviewing.target)
                    Text(t("Generated separately from the lecture. Check facts and links.","إجابة مولّدة منفصلة عن كلام المحاضر. تحقّق من المعلومات والروابط."))
                    SelectionContainer{Text(reply.body)}
                    if(reviewing.web && reply.links.isEmpty())Text(t("No source links returned.","لم يرجع المزوّد روابط مصادر."))
                    reply.links.forEachIndexed{i,url->
                        TextButton({runCatching{c.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))}.onFailure{error=if(ar)"تعذّر فتح الرابط" else "Cannot open link"}}){
                            Text("${i+1} · "+url+" ↗")
                        }
                    }
                }
                busy->{LinearProgressIndicator(Modifier.fillMaxWidth());Text(t("Waiting for the provider…","بانتظار المزوّد…"))}
                reviewing!=null->{
                    Text(reviewing.provider.endpoint+"\n"+reviewing.target)
                    Text(t("This provider may retain the text and charge your account. Remove sensitive information. Only send material you may share.",
                        "قد يحتفظ المزوّد بالنص ويخصم من رصيدك. احذف المعلومات الحساسة وأرسل فقط ما يحق لك مشاركته."))
                    if(reviewing.provider==Provider.ROUTER)Text(t("OpenRouter forwards requests to a model provider.","يمرّر OpenRouter الطلب لمزوّد النموذج."))
                    if(reviewing.web)Text(t("Search can share queries with third parties and may cost extra.","قد تُشارك الاستعلامات مع محركات بحث خارجية بتكلفة إضافية."))
                    Text(t("Lecture text to send","نص المحاضرة المُرسل"),color=MaterialTheme.colorScheme.primary)
                    SelectionContainer{Text(reviewing.excerpt)}
                    var raw by remember{mutableStateOf(false)}
                    TextButton({raw=!raw}){Text(t("Full request body","تفاصيل الطلب كاملة"))}
                    if(raw)SelectionContainer{Text(reviewing.payload(),style=MaterialTheme.typography.bodySmall)}
                }
                else->{
                    Options(t("Mode","الوضع"),listOf(t("Offline","محلي"),t("Hybrid · excerpt","هجين · مقتطف"),t("Cloud · slide + speech","سحابي · شريحة وتفريغ")),mode){
                        if(mode!=it){
                            mode=it
                            excerpt=if(it==2)listOf(slide.text,slide.transcript).filter{v->v.isNotBlank()}.joinToString("\n\n")
                                else ""
                            if(it==0)token=""
                        }
                    }
                    if(mode==0)Text(t("No request. Close to use local tools. Online modes only send reviewed text, never images, audio or video.",
                        "لا إرسال. أغلق النافذة لاستخدام الأدوات المحلية. الأوضاع المتصلة ترسل فقط النص الذي تراجعه، دون صور أو صوت أو فيديو."))
                    else{
                        Options(t("Provider","المزوّد"),Provider.entries.map{it.label},provider.ordinal){
                            if(provider.ordinal!=it){
                                provider=Provider.entries[it];model=provider.defaultModel;token=""
                                if(provider==Provider.GOOGLE && task==StudyTask.WEB)task=StudyTask.EXPLAIN
                            }
                        }
                        val tasks=StudyTask.entries.filter{it!=StudyTask.WEB || provider!=Provider.GOOGLE}
                        Options(t("Task","المهمة"),tasks.map{if(ar)it.ar else it.en},tasks.indexOf(task)){task=tasks[it]}
                        Options(t("Answer","لغة الإجابة"),listOf(t("Original","الأصلية"),"العربية","English","Deutsch"),lang){lang=it}
                        if(task==StudyTask.WEB && provider==Provider.OPENAI)Text(query.target)
                        else OutlinedTextField(model,{model=it.take(120)},label={Text(t("Model ID","معرّف النموذج"))},singleLine=true)
                        if(mode==1){
                            Text(t("Paste a term or start with one source and trim it.","اكتب مصطلحاً أو اختر نصاً واختصره قبل إرساله."))
                            Row{
                                TextButton({excerpt=slide.text},enabled=slide.text.isNotBlank()){Text("OCR")}
                                TextButton({excerpt=slide.transcript},enabled=slide.transcript.isNotBlank()){Text(t("Speech","التفريغ"))}
                            }
                        }
                        OutlinedTextField(excerpt,{excerpt=it},Modifier.fillMaxWidth(),minLines=3,maxLines=8,
                            label={Text(t("Editable text","نص قابل للتعديل"))},isError=excerpt.length>12000,
                            supportingText={Text("${excerpt.length} / 12000")})
                        OutlinedTextField(token,{token=it.trim()},singleLine=true,label={Text(provider.label+" API key")},
                            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),
                            visualTransformation=PasswordVisualTransformation())
                        Text(t("Key stays in memory until you close this dialog. Use your own API key. Charges may apply.",
                            "المفتاح في الذاكرة حتى إغلاق النافذة. استخدم مفتاح API خاصاً بك. قد تترتب رسوم."),style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }},
        confirmButton={
            when{
                reply!=null && reviewing!=null->Button(onClick={
                    saving.value=true
                    localScope.launch{
                        try{
                            val content=(listOf(reviewing.provider.label+" · "+reviewing.target+" · "+stamp(slide.time),reply.body)+reply.links).joinToString("\n\n")
                            withContext(Dispatchers.IO){
                                val output=file.startWrite()
                                try{output.write(content.toByteArray());file.finishWrite(output)}
                                catch(e:Exception){file.failWrite(output);throw e}
                            }
                            saved=content;open=false
                        }catch(e:Exception){error=fail}finally{saving.value=false}
                    }
                },enabled=!saving.value){Text(if(saved.isBlank())t("Save separately","حفظ منفصل") else t("Replace saved answer","استبدال الإجابة المحفوظة"))}
                reviewing!=null && !busy->Button(onClick={
                    busy=true;error="";top()
                    localScope.launch{
                        try{answer=requestStudy(reviewing,token)}
                        catch(e:CancellationException){throw e}
                        catch(e:Exception){
                            error=when((e as? ServiceError)?.status){
                                401,403->if(ar)"تحقق من المفتاح وصلاحياته" else "Check your key and access"
                                402,429->if(ar)"تحقق من الرصيد أو حد الاستخدام" else "Check balance or rate limit"
                                400,404,422->if(ar)"تحقق من معرّف النموذج ودعم المهمة" else "Check model ID and task support"
                                else->if(ar)"تعذّرت الإجابة. تحقق من الاتصال والمزوّد." else "Request failed. Check connection and provider."
                            }
                            pending=null
                        }finally{busy=false;top()}
                    }
                }){Text(t("Agree & send once","موافق، أرسل مرة واحدة"))}
                mode!=0 && !busy->Button({pending=query;error="";top()},enabled=query.valid() && token.isNotBlank() && token.all{it.code in 33..126} && !excerpt.contains(token)){
                    Text(t("Review","معاينة"))
                }
            }
        },
        dismissButton={TextButton({
            if(reviewing!=null && !busy && reply==null){pending=null;top()}else open=false
        },enabled=!saving.value){Text(if(reviewing!=null && !busy && reply==null)t("Edit","تعديل") else t("Close","إغلاق"))}}
    )
}
