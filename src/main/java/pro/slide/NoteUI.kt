package pro.slide

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable fun RewriteButton(p:Project?=null,one:Long=0,enabled:Boolean=true,replace:Boolean=false){
   val c=LocalContext.current
   var open by rememberSaveable{mutableStateOf(false)}
   val arabic=LocalArabic.current
   var lang by rememberSaveable{mutableStateOf(if(arabic)"ar" else "source")}
   var progress by remember{mutableIntStateOf(-1)}
   var installed by remember{mutableStateOf(c.hasWriter())}
   var confirmDelete by remember{mutableStateOf(false)}
   var failure by remember{mutableStateOf("")}
   val scope=rememberCoroutineScope()
   val picker=rememberLauncherForActivityResult(StartActivityForResult()){res->
      val uri=res.data?.data
      if(res.resultCode==Activity.RESULT_OK && uri!=null)scope.launch{
         progress=0
         try{
            withContext(Dispatchers.IO){importWriter(c,uri,{isActive}){progress=it}}
            installed=c.hasWriter()
            failure=""
         }catch(e:CancellationException){throw e}
         catch(e:Exception){failure=e.message?:"Could not import GGUF"}
         finally{progress=-1}
      }
   }
   val label=when{
      p==null->t("Local writing model","نموذج الصياغة المحلي")
      one==0L->t("Draft lecture notes","صياغة المحاضرة")
      replace->t("Regenerate","إعادة الصياغة")
      else->t("Draft a note","صياغة ذكية")
   }
   FilledTonalButton(onClick={installed=c.hasWriter();open=true;confirmDelete=false;failure=""},enabled=enabled){
      Text(label)
   }
   if(!open)return
   AlertDialog(onDismissRequest={if(progress<0)open=false},title={Text(label)},text={
      Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
         Text("Qwen3 1.7B   ·   Q4_K_M   ·   1.11 GB",fontWeight=FontWeight.Bold)
         Text(t("Runs on this device. No account or API. Your files stay here.",
                "يعمل على جهازك دون حساب أو اشتراك. تبقى ملفاتك هنا."))
         if(!installed){
            Text(t("Download once in your browser or copy this exact file from a computer. Keep 1.25 GB free after downloading. The app verifies the file and keeps a private copy.",
              "نزّل الملف مرة واحدة بالمتصفح أو انقله من الكمبيوتر. اترك ١٫٢٥ غيغابايت فارغة بعد التنزيل ليتحقق التطبيق من الملف ويحفظ نسخة خاصة."))
            SelectionContainer{Text(WRITER_FILE,style=MaterialTheme.typography.labelLarge)}
            if(progress>=0){
               LinearProgressIndicator(progress={progress/100f},modifier=Modifier.fillMaxWidth())
               Text(t("Copying and verifying","نسخ وتحقق")+"  $progress%")
            }else{
               TextButton({
                  try{c.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(WRITER_URL)))}
                  catch(_:android.content.ActivityNotFoundException){failure="No browser installed"}
               }){Text(t("Download in browser ↗","تنزيل بالمتصفح ↗"))}
               Button({picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
                   addCategory(Intent.CATEGORY_OPENABLE);type="*/*";putExtra(Intent.EXTRA_LOCAL_ONLY,true)
               })}){Text(t("Select local GGUF","اختيار ملف GGUF"))}
               if(failure.isNotEmpty())Text(failure,color=MaterialTheme.colorScheme.error)
            }
         }else if(p==null){
            Text(t("Ready. Open a lecture or a slide to draft notes. Removing the model keeps your notes.",
               "جاهز. افتح محاضرة أو شريحة لبدء الصياغة. حذف النموذج يُبقي الملاحظات."))
            TextButton({
               if(confirmDelete){
                  if(c.writerFile().delete())installed=false
                  confirmDelete=false
               }else confirmDelete=true
            },enabled=enabled){
               Text(if(confirmDelete)t("Confirm removal","تأكيد الحذف")else t("Remove model","حذف النموذج"),
                  color=MaterialTheme.colorScheme.error)
            }
         }else{
            Text(t("Combines slide text and speech when available. Check facts before approving. Originals are preserved.",
                "يدمج نص الشريحة وكلام المحاضر عند توفرهما. راجع المعلومات قبل الاعتماد. تبقى النصوص الأصلية محفوظة."))
            if(one==0L)Text(t("Only visible slides without a current draft. To continue after pausing, start again.",
              "للشرائح الظاهرة التي لم تُصغ بعد. للمتابعة بعد الإيقاف اضغط ابدأ من جديد."))
            if(replace)Text(t("This replaces the previous note and clears approval.","ستُستبدل الصياغة السابقة ويُلغى اعتمادها."),color=MaterialTheme.colorScheme.error)
            Text(t("Note language","لغة الصياغة"),fontWeight=FontWeight.Bold)
            listOf("source" to t("Automatic","تلقائي"),"ar" to "العربية","en" to "English","de" to "Deutsch")
               .chunked(2).forEach{options->
                  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                     options.forEach{(key,title)->
                        FilterChip(lang==key,{lang=key},{Text(title)},Modifier.weight(1f))
                     }
                  }
               }
         }
      }
   },confirmButton={
      if(installed && p!=null)Button({
          open=false
          c.startForegroundService(Intent(c,Processor::class.java).setAction("rewrite")
             .putExtra("id",p.id).putExtra("slide",one).putExtra("lang",lang))
      },enabled=enabled){Text(t("Start","ابدأ"))}
   },dismissButton={TextButton({open=false},enabled=progress<0){Text(t("Close","إغلاق"))}})
}

@Composable private fun Details(s:Slide,draft:String){
   val flags=remember(s,draft){review(s,draft,s.draftLanguage)}
   val color=MaterialTheme.colorScheme.error
   if(flags.added.isNotEmpty())Text(t("Correct numbers absent from both sources","صحّح الأرقام غير الموجودة في المصدرين")+" · "+flags.added.joinToString(),color=color)
   if(flags.omitted.isNotEmpty())Text(t("Numbers omitted","أرقام لم ترد في الصياغة")+" · "+flags.omitted.joinToString(),color=color)
   if(flags.diverge)Text(t("Slide and speech contain different numbers.","تختلف الأرقام بين الشريحة والتفريغ."),color=color)
   if(flags.meaningCheck)Text(t("Check negation and left vs right.","راجع النفي واليمين واليسار."),color=color)
   if(flags.languageMismatch)Text(t("Check output language.","تحقّق من لغة الصياغة."),color=color)
}

@Composable fun DraftNote(p:Project,s:Slide,enabled:Boolean,onSave:(Slide)->Unit){
    if(s.hidden || !s.canWrite())return
    val current=remember(s){s.currentDraft()}
    var editing by remember(s.draft,s.sourceKey,current){mutableStateOf<String?>(null)}
    val style=MaterialTheme.typography.bodyMedium.copy(textDirection=TextDirection.Content)
    Surface(color=MaterialTheme.colorScheme.surface,shape=MaterialTheme.shapes.large){
       Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
          if(current.isNotBlank()){
             Text(if(s.approved)t("Reviewed note","صياغة معتمدة") else t("AI draft · check the sources","مسودة ذكية · راجع المصدرين"),fontWeight=FontWeight.Bold)
             SelectionContainer{Text(current,style=style)}
             if(!s.approved)Details(s,current)
          }else if(s.draft.isNotEmpty())Text(t("Sources changed. Regenerate to export.","تغيّر النص الأصلي. أعد الصياغة قبل التصدير."))
          else Text(if(s.transcript.isNotBlank() && s.readableText().isNotBlank())t("Slide + transcript","الشريحة والتفريغ")
             else if(s.transcript.isNotBlank())t("Transcript only","التفريغ فقط")
             else t("Slide text only · add speech first to include it","نص الشريحة فقط · فرّغ الصوت أولاً لدمجه"),style=MaterialTheme.typography.labelMedium)
          Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
             if(current.isNotBlank())Button({editing=current},enabled=enabled){Text(t("Review & edit","مراجعة وتعديل"))}
             RewriteButton(p,s.id,enabled,current.isNotEmpty())
          }
       }
    }
    editing?.let{value->
       AlertDialog(onDismissRequest={editing=null},title={Text(t("Review before export","مراجعة قبل التصدير"))},text={
          Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
             OutlinedTextField(value,{editing=it},Modifier.fillMaxWidth(),minLines=3,maxLines=8,textStyle=style)
             Details(s,value)
             Text(t("Only approved notes appear in the study PDF and Markdown.","تُضاف الصياغة المعتمدة فقط إلى ملف الدراسة وMarkdown."))
             if(s.readableText().isNotBlank()){
                Text(t("Original slide text","نص الشريحة الأصلي"),fontWeight=FontWeight.Bold)
                SelectionContainer{Text(s.text,style=style)}
             }
             if(s.transcript.isNotBlank()){
                Text(t("Original transcript","التفريغ الأصلي"),fontWeight=FontWeight.Bold)
                SelectionContainer{Text(s.transcript,style=style)}
             }
          }
       },confirmButton={Button({onSave(s.revised(value,true));editing=null},
          enabled=enabled && value.isNotBlank() && review(s,value,s.draftLanguage).added.isEmpty()){
          Text(t("Approve","اعتماد"))
       }},dismissButton={
          TextButton({onSave(s.revised(value,false));editing=null},enabled=enabled && value.isNotBlank()){
             Text(t("Save draft","حفظ كمسودة"))
          }
       })
    }
}
