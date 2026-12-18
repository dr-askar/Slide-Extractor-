package pro.slide
import androidx.compose.runtime.saveable.rememberSaveable

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.*
import kotlin.math.*

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable private fun Movie(p:Project,time:Long){
 val c=LocalContext.current
 val player=remember{ExoPlayer.Builder(c).build().apply{
   setMediaItem(MediaItem.fromUri(Uri.parse(p.uri)))
   setSeekParameters(SeekParameters.EXACT);seekTo(time);prepare();playWhenReady=true
 }}
 DisposableEffect(player){onDispose{player.release()}}
 AndroidView(factory={PlayerView(it).apply{this.player=player}},modifier=Modifier.fillMaxWidth().aspectRatio(16f/9))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun Inspector(p:Project,s:Slide,all:List<Slide>,db:Store,close:()->Unit){
 val scope=rememberCoroutineScope()
 val c=LocalContext.current
 var play by remember{mutableStateOf(false)}
 var speechEdit by remember{mutableStateOf<String?>(null)}
 var crop by remember{mutableStateOf(false)}
 var busy by remember{mutableStateOf(false)}
 var ocr by rememberSaveable{mutableStateOf(false)}
 var lang by rememberSaveable{mutableStateOf(p.language)}
 var replacement by remember{mutableStateOf<Slide?>(null)}
 var note by rememberSaveable{mutableStateOf(s.note)}
 val visible=all.filterNot{it.hidden}
 val pos=visible.indexOfFirst{it.id==s.id}
 fun edit(action:()->Unit){
   if(busy)return
   busy=true
   scope.launch{
     try{withContext(Dispatchers.IO){action()}}
     catch(e:Exception){c.message(e.message?:"Edit failed")}
     finally{busy=false}
   }
 }
 speechEdit?.let{value->
    AlertDialog(onDismissRequest={speechEdit=null},
      title={Text(t("Correct transcript","تصحيح التفريغ")+" · "+stamp(s.time))},
      text={Column{
         Text(t("Edits this occurrence and refreshes its key sentences.","يعدّل هذا المقطع ويحدّث خلاصته."),style=MaterialTheme.typography.bodySmall)
         OutlinedTextField(value,{if(it.length<=200000)speechEdit=it},Modifier.fillMaxWidth(),minLines=4,maxLines=12,
            textStyle=MaterialTheme.typography.bodyMedium.copy(textDirection=androidx.compose.ui.text.style.TextDirection.Content))
      }},
      dismissButton={TextButton({speechEdit=null}){Text(t("Cancel","إلغاء"))}},
      confirmButton={Button({
         speechEdit=null
         edit{db.write(s.copy(transcript=value.trim(),summary=highlights(value,s.text),spoken=true,note=note))}
      },enabled=!busy && value.trim()!=s.transcript){Text(t("Save","حفظ"))}})
 }
 if(ocr)AlertDialog(onDismissRequest={ocr=false},
    title={Text(t("Read again","إعادة قراءة الشريحة"))},
    text={Column(Modifier.verticalScroll(rememberScrollState())){ReadingLang(lang){lang=it}}},
    dismissButton={TextButton({ocr=false}){Text(t("Cancel","إلغاء"))}},
    confirmButton={Button({
       ocr=false
       edit{
          Reader(c,lang).use{reader->
             val b=rendered(s)
             try{replacement=reader.scan(b,s,true)}finally{b.recycle()}
          }
       }
    }){Text(t("Read","قراءة"))}})
 replacement?.let{result->
   AlertDialog(onDismissRequest={replacement=null},title={Text(t("Review OCR","مراجعة النص"))},
     text={Column(Modifier.verticalScroll(rememberScrollState())){
        Text(t("New text","النص الجديد")+" · "+result.quality+"%")
        Text(result.text.ifBlank{"—"})
        HorizontalDivider(Modifier.padding(vertical=12.dp))
        Text(t("Original","السابق")+" · "+s.quality+"%")
        Text(s.text.ifBlank{"—"})
     }},
     dismissButton={TextButton({replacement=null}){Text(t("Keep original","إبقاء السابق"))}},
     confirmButton={Button({replacement=null;edit{
       db.write(s.copy(text=result.text,quality=result.quality,boxes=result.boxes,note=note,
          summary=highlights(s.transcript,result.text)))
     }},enabled=result.text.isNotBlank() && !busy){Text(t("Use new text","حفظ الجديد"))}})
 }
 if(crop)CropDialog({BitmapFactory.decodeFile(s.path)},s.crop,{crop=false}){v->
   crop=false
   edit{
     val new=s.copy(crop=v,note=note)
     if(!p.ocr)db.write(new)else Reader(c,p.language).use{reader->
        val b=rendered(new)
        try{db.write(reader.scan(b,new))}finally{b.recycle()}
     }
   }
 }
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
   Row(verticalAlignment=Alignment.CenterVertically){
     TextButton({close()}){Text(t("‹ Grid","الشرائح"))}
     Text(stamp(s.time),Modifier.weight(1f))
     if(!p.photos && (!p.screen || p.soundUri.isNotEmpty()))FilledTonalButton({if(p.live && !p.screen)youtubeLink(p.uri)?.let{c.openLecture(it,s.time)} else play=!play}){Text(if(play)t("Image","الصورة")else if(p.audioOnly||p.screen)t("▶ Play","▶ استماع")else t("▶ Video","▶ الفيديو"))}
   }
   if(!p.live && p.source.isNotBlank())TextButton({youtubeLink(p.source)?.let{c.openLecture(it,s.time+it.start)}}){Text("YouTube ↗")}
   val combined=remember(s,all){s.withRepeats(all)}
   if(play && p.screen)Movie(p.copy(uri=p.soundUri),s.time+p.offsetMs)
   else if(play)Movie(p,s.time)else StudyPane(combined)
   if(BuildConfig.ASSISTED)StudyAssistant(combined)
   DraftNote(p,combined,!busy && Processor.running.collectAsState().value==null){updated->
      edit{db.write(s.copy(draft=updated.draft,approved=updated.approved,note=note))}
   }
   if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
   FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
     if(s.spoken)TextButton({speechEdit=s.transcript},enabled=!busy){Text(t("Correct transcript","تصحيح التفريغ"))}
     if(!p.audioOnly)TextButton({crop=true}){Text(t("Crop","قصّ"))}
     if(!p.audioOnly)TextButton({ocr=true},enabled=!busy){Text(t("Read again","إعادة القراءة"))}
     if(pos>0)TextButton({edit{db.swap(s,visible[pos-1])}}){Text(t("Earlier","تقديم"))}
     if(pos>=0 && pos<visible.lastIndex)TextButton({edit{db.swap(s,visible[pos+1])}}){Text(t("Later","تأخير"))}
     TextButton({edit{db.write(s.copy(hidden=!s.hidden,note=note,repeatOf=0,flag=if(s.repeatOf>0)"" else s.flag))}}){
       Text(if(s.hidden)t("Restore","استعادة") else t("Hide","إخفاء"))
     }
     if(pos>0)TextButton({edit{
         val prev=visible[pos-1]
         db.write(prev.copy(hidden=true,flag="Merged"))
         db.write(s.copy(note=listOf(prev.note,note).filter{it.isNotBlank()}.joinToString("\n")))
     }}){Text(t("Merge · keep this","دمج مع السابقة وإبقاء الحالية"))}
   }
   OutlinedTextField(note,{note=it},Modifier.fillMaxWidth(),label={Text(t("Note / Anki question","ملاحظة أو سؤال أنكي"))})
   Button({edit{db.write(s.copy(note=note))}},enabled=!busy && note!=s.note){Text(t("Save note","حفظ الملاحظة"))}
   if(!p.audioOnly){
   Text("OCR  ·  ${s.quality}%")
   SelectionContainer{Text(s.text.ifBlank{"—"},style=MaterialTheme.typography.bodyMedium.copy(
     textDirection=androidx.compose.ui.text.style.TextDirection.Content))}
   }
   Spacer(Modifier.height(32.dp))
 }
}

private fun validQuad(a:List<Float>):Boolean=(0..3).all{i->
  val j=i*2; val k=(j+2)%8; val l=(j+4)%8
  (a[k]-a[j])*(a[l+1]-a[k+1])-(a[k+1]-a[j+1])*(a[l]-a[k])>.015f
}

@Composable fun CropDialog(load:()->Bitmap,initial:String,dismiss:()->Unit,save:(String)->Unit){
 var q by remember{mutableStateOf(initial.quad())}
 val c=LocalContext.current
 val bmp by produceState<Bitmap?>(null){
    try{value=withContext(Dispatchers.IO){load()}}catch(e:Exception){c.message("Preview unavailable");dismiss()}
 }
 Dialog(onDismissRequest=dismiss,properties=DialogProperties(usePlatformDefaultWidth=false)){
    Surface(Modifier.fillMaxSize(),color=Color(0xFF102F3E),contentColor=Color.White){
      Column(Modifier.safeDrawingPadding().padding(20.dp)){
         Text(t("Drag the four corners to fit the screen","اسحب الزوايا الأربع لتطابق حدود الشاشة"))
         Box(Modifier.fillMaxWidth().weight(1f),contentAlignment=Alignment.Center){
           val b=bmp
           if(b!=null)Box(Modifier.aspectRatio(b.width.toFloat()/b.height)){
              Image(b.asImageBitmap(),null,Modifier.fillMaxSize())
              Canvas(Modifier.fillMaxSize().pointerInput(Unit){
                var corner=0
                detectDragGestures(onDragStart={p->
                  corner=(0..3).minBy{i->hypot(q[i*2]*size.width-p.x,q[i*2+1]*size.height-p.y)}*2
                }){change,amount->
                   change.consume()
                   val area=size; q=q.toMutableList().apply{
                     this[corner]=(this[corner]+amount.x/area.width).coerceIn(0f,1f)
                     this[corner+1]=(this[corner+1]+amount.y/area.height).coerceIn(0f,1f)
                   }
                }
              }){
                fun pt(i:Int)=Offset(q[i*2]*size.width,q[i*2+1]*size.height)
                val color=if(validQuad(q))mint else Color.Red
                for(i in 0..3){drawLine(color,pt(i),pt((i+1)%4),3.dp.toPx());drawCircle(color,9.dp.toPx(),pt(i))}
              }
           }
         }
         Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
           TextButton(dismiss){Text(t("Cancel","إلغاء"),color=Color.White)}
           TextButton({
             bmp?.let{image->q=panel(signature(image),image.width.toFloat()/image.height).takeIf{it!=full}?:screenCorners(signature(image))?:q.also{c.message("No clear screen border")}}
           }){Text(t("Auto","تلقائي"),color=mint)}
           TextButton({q=full}){Text(t("Reset","إعادة"),color=mint)}
           Button({save(if(q==full)"" else q.joinToString(","))},enabled=validQuad(q)){Text(t("Apply","تطبيق"))}
         }
      }
    }
 }
}
