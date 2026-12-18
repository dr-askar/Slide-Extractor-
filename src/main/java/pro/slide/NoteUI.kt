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

private fun exactBytes(n:Long)="%,d".format(java.util.Locale.US,n)

@Composable private fun ImportHelp(error:PackError){
   val pack=error.expected
   val message=when(error.issue){
      ImportProblem.EMPTY->t("Android returned an empty file. Finish the download and select it from internal storage.",
          "لم يقرأ أندرويد أي بيانات. انتظر اكتمال التنزيل واختر الملف من الذاكرة الداخلية.")
      ImportProblem.NOT_GGUF->t("This file is not a GGUF. Select the downloaded model, not a web page or ZIP.",
          "محتوى الملف ليس GGUF. اختر ملف النموذج من التنزيلات، وليس صفحة ويب أو ملف ZIP.")
      ImportProblem.SHORT->t("Fewer bytes arrived than expected. Check that the download finished. Try selecting it again from Downloads.",
          "وصلت بيانات أقل من المطلوب. تأكد من انتهاء التنزيل ثم اختر الملف مجدداً من التنزيلات.")
      ImportProblem.SIZE->t("This size does not match a supported model. Use one of the two Q4_K_M files.",
          "الحجم لا يطابق النماذج المدعومة. اختر إحدى النسختين بصيغة Q4_K_M.")
      ImportProblem.DIGEST->t("Size matches, but the SHA-256 checksum differs. Download the exact file again. It was not installed.",
          "الحجم صحيح لكن بصمة SHA-256 مختلفة. لم يُثبّت الملف. نزّل النسخة المحددة مرة أخرى.")
      ImportProblem.SPACE->t("Not enough storage for the private copy.","المساحة لا تكفي لحفظ النسخة الخاصة.")
      ImportProblem.OPEN->t("Android could not read this selection. Try the other picker or move the file to local Downloads.",
          "تعذّرت قراءة الملف. جرّب مدير ملفات آخر أو انقله إلى التنزيلات على الجهاز.")
      ImportProblem.COPY->t("Could not save the verified copy. Check free space and retry.",
          "تعذّر حفظ نسخة النموذج. تحقّق من المساحة وحاول مجدداً.")
   }
   Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(3.dp)){
      Text(message,color=MaterialTheme.colorScheme.error)
      val style=MaterialTheme.typography.bodySmall.copy(textDirection=TextDirection.Content)
      if(error.displayName.isNotBlank())Text(error.displayName,style=style)
      if(error.issue in setOf(ImportProblem.SHORT,ImportProblem.DIGEST,ImportProblem.SIZE,ImportProblem.EMPTY,ImportProblem.SPACE)){
         val free=error.issue==ImportProblem.SPACE
         Text((if(free)t("Free","المتاح") else t("Read","المقروء"))+" · "+exactBytes(error.actualBytes)+" B",style=style)
         Text(t("Expected","المطلوب")+" · "+exactBytes(if(free)pack.copySpace else pack.bytes)+" B",style=style)
      }
      if(error.issue==ImportProblem.DIGEST)SelectionContainer{
         Text("SHA-256 · "+error.actualSha+"\n"+t("Expected","المطلوب")+" · "+pack.sha,style=style)
      }
   }
}

@Composable fun RewriteButton(p:Project?=null,one:Long=0,enabled:Boolean=true,replace:Boolean=false){
   val c=LocalContext.current
   var open by rememberSaveable{mutableStateOf(false)}
   val arabic=LocalArabic.current
   var lang by rememberSaveable{mutableStateOf(if(arabic)"ar" else "source")}
   var progress by remember{mutableIntStateOf(-1)}
   var active by remember{mutableStateOf(c.activeWriter())}
   var selected by rememberSaveable{mutableStateOf(active?:WriterPack.ORIGINAL)}
   var confirmDelete by remember{mutableStateOf(false)}
   var failure by remember{mutableStateOf<PackError?>(null)}
   val scope=rememberCoroutineScope()
   val scroll=rememberScrollState()
   val noBrowser=t("No browser installed","لم يتم العثور على متصفح")
   val picker=rememberLauncherForActivityResult(StartActivityForResult()){res->
      val uri=res.data?.data
      if(res.resultCode==Activity.RESULT_OK && uri!=null)scope.launch{
         progress=0
         failure=null
         val requested=selected
         scroll.scrollTo(0)
         try{
            val pack=withContext(Dispatchers.IO){
               importWriter(c,uri,requested,{isActive}){progress=it}
            }
            selected=pack
            active=pack
         }catch(e:CancellationException){throw e}
         catch(e:PackError){failure=e}
         catch(_:Exception){failure=PackError(ImportProblem.OPEN,requested)}
         finally{progress=-1}
      }
   }
   fun selectFile(alternate:Boolean){
      val intent=Intent(if(alternate)Intent.ACTION_GET_CONTENT else Intent.ACTION_OPEN_DOCUMENT).apply{
         addCategory(Intent.CATEGORY_OPENABLE)
         type="*/*"
         putExtra(Intent.EXTRA_LOCAL_ONLY,true)
         if(!alternate)putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,
            android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Download"))
      }
      try{picker.launch(intent)}
      catch(_:android.content.ActivityNotFoundException){failure=PackError(ImportProblem.OPEN,selected)}
   }
   val label=when{
      p==null->t("Local writing model","نموذج الصياغة المحلي")
      one==0L->t("Draft lecture notes","صياغة المحاضرة")
      replace->t("Regenerate","إعادة الصياغة")
      else->t("Draft a note","صياغة ذكية")
   }
   FilledTonalButton(onClick={
      active=c.activeWriter()
      selected=active?:WriterPack.ORIGINAL
      open=true;confirmDelete=false;failure=null
      scope.launch{scroll.scrollTo(0)}
   },enabled=enabled){Text(label)}
   if(!open)return
   val ready=selected==active && selected.installed(c)
   AlertDialog(onDismissRequest={if(progress<0)open=false},title={Text(label)},text={
      Column(Modifier.verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(10.dp)){
         if(progress>=0){
            Text(t("Copying and verifying","نسخ وتحقق")+"  $progress%")
            LinearProgressIndicator(progress={progress/100f},modifier=Modifier.fillMaxWidth())
         }
         failure?.let{ImportHelp(it)}
         if(p==null || !ready){
            WriterPack.entries.forEach{pack->
               val installed=pack.installed(c)
               val status=when{
                  pack==active->t("Active","مفعّل")
                  installed->t("Installed","مثبّت")
                  pack==WriterPack.ORIGINAL->t("Lighter","أخف")
                  else->t("Newer","أحدث")
               }
               Surface(onClick={selected=pack;failure=null;confirmDelete=false},enabled=progress<0,
                  shape=MaterialTheme.shapes.medium,modifier=Modifier.fillMaxWidth(),
                  color=if(pack==selected)MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface){
                  Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,modifier=Modifier.padding(10.dp)){
                     RadioButton(selected==pack,onClick=null)
                     Spacer(Modifier.width(10.dp))
                     Column{
                        Text(pack.label,fontWeight=FontWeight.Bold)
                        Text(pack.displaySize+"  ·  "+status,style=MaterialTheme.typography.bodySmall)
                     }
                  }
               }
            }
         }else Text(selected.label+"  ·  "+t("On device","على الجهاز"),fontWeight=FontWeight.Bold)
         if(!selected.installed(c)){
            Text(t("Already downloaded? Choose the file directly. Its contents identify the model automatically.",
               "إذا نزّلت الملف من قبل، اختره مباشرة. يتعرّف التطبيق تلقائياً على النموذج من محتواه."))
            SelectionContainer{Text(selected.fileName+"\n"+exactBytes(selected.bytes)+" B",style=MaterialTheme.typography.labelLarge.copy(textDirection=TextDirection.Ltr))}
            if(progress<0){
               Button({selectFile(false)},Modifier.fillMaxWidth()){Text(t("Select local GGUF","اختيار ملف GGUF"))}
               if(failure!=null)OutlinedButton({selectFile(true)},Modifier.fillMaxWidth()){
                  Text(t("Try another file picker","جرّب مدير ملفات آخر"))
               }
               TextButton({
                  try{c.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(selected.url)))}
                  catch(_:android.content.ActivityNotFoundException){c.message(noBrowser)}
               }){Text(t("Download in browser ↗","تنزيل بالمتصفح ↗"))}
            }
            Text(t("No account. Files stay on this device. Keep "+
                 (if(selected==WriterPack.ORIGINAL)"1.25" else "1.40")+" GB free after downloading for a private copy.",
                 "بلا حساب. تبقى ملفاتك على الجهاز. بعد التنزيل اترك "+
                 (if(selected==WriterPack.ORIGINAL)"١٫٢٥" else "١٫٤٠")+" غيغابايت فارغة للنسخة الخاصة."),
                 style=MaterialTheme.typography.bodySmall)
         }else if(!ready || p==null){
            if(!ready)Button({c.selectWriter(selected);active=selected;confirmDelete=false},enabled=enabled){
               Text(t("Use this model","استخدام هذا النموذج"))
            }
            else Text(t("Ready. Open a slide or lecture to draft notes. Removing the model keeps your notes.",
               "جاهز. افتح شريحة أو محاضرة لبدء الصياغة. تبقى الملاحظات عند حذف النموذج."))
            TextButton({
               if(confirmDelete){
                  if(selected.file(c).delete())active=c.activeWriter()
                  confirmDelete=false
               }else confirmDelete=true
            },enabled=enabled && progress<0){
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
      if(ready && p!=null && progress<0)Button({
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
             SelectionContainer{Text(if(s.approved)current else remember(current){readableDraft(current)},style=style)}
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
             Text(t("PDF + Notes and Markdown use approved notes. Draft export is separate.","تُضاف الملاحظات المعتمدة إلى PDF + Notes وMarkdown. للمسودات خيار تصدير منفصل."))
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
