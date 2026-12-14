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

@Composable fun Inspector(p:Project,s:Slide,all:List<Slide>,db:Store,close:()->Unit){
 val scope=rememberCoroutineScope()
 val c=LocalContext.current
 var play by remember{mutableStateOf(false)}
 var crop by remember{mutableStateOf(false)}
 var busy by remember{mutableStateOf(false)}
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
     if(!p.photos)FilledTonalButton({if(p.live)youtubeLink(p.uri)?.let{c.openLecture(it,s.time)} else play=!play}){Text(if(play)t("Image","الصورة")else t("▶ Video","▶ الفيديو"))}
   }
   if(!p.live && p.source.isNotBlank())TextButton({youtubeLink(p.source)?.let{c.openLecture(it,s.time+it.start)}}){Text("YouTube ↗")}
   if(play)Movie(p,s.time)else StudyPane(s)
   if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
   Row(Modifier.horizontalScroll(rememberScrollState())){
     TextButton({crop=true}){Text(t("Crop","قصّ"))}
     if(pos>0)TextButton({edit{db.swap(s,visible[pos-1])}}){Text(t("Earlier","تقديم"))}
     if(pos>=0 && pos<visible.lastIndex)TextButton({edit{db.swap(s,visible[pos+1])}}){Text(t("Later","تأخير"))}
     TextButton({edit{db.write(s.copy(hidden=!s.hidden,note=note))}}){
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
   Text("OCR  ·  ${s.quality}%")
   SelectionContainer{Text(s.text.ifBlank{"—"},style=MaterialTheme.typography.bodyMedium.copy(
     textDirection=androidx.compose.ui.text.style.TextDirection.Content))}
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
