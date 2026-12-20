package pro.slide

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

private val deep=Color(0xFF132D38)
private val muted=Color(0xFF526971)
private val teal=Color(0xFF046D63)
private enum class Symbol { LIVE,LINK,PHOTO,AUDIO,PLAY,TOOLS,BOOK }

@Composable private fun Glyph(which:Symbol,color:Color,modifier:Modifier=Modifier.size(24.dp)){
    Canvas(modifier){
        scale(size.width/24f,size.height/24f,pivot=Offset.Zero){
            val pen=Stroke(width=1.8f,cap=StrokeCap.Round,join=StrokeJoin.Round)
            fun line(x:Float,y:Float,u:Float,v:Float)=drawLine(color,Offset(x,y),Offset(u,v),1.8f,StrokeCap.Round)
            fun frame(x:Float,y:Float,w:Float,h:Float,r:Float=3f)=drawRoundRect(color,Offset(x,y),Size(w,h),CornerRadius(r),style=pen)
            fun play()=drawPath(Path().apply{moveTo(10f,8f);lineTo(16.5f,12f);lineTo(10f,16f);close()},color)
            when(which){
                Symbol.LIVE->{frame(2f,3.5f,20f,14f);line(9f,21f,15f,21f)
                   drawCircle(color,2.6f,Offset(12f,10.5f))}
                Symbol.LINK->{frame(1.7f,5f,20.6f,14f,4f);play()}
                Symbol.PLAY->{drawCircle(color,10f,Offset(12f,12f),style=pen);play()}
                Symbol.PHOTO->{frame(3f,3f,18f,18f);drawCircle(color,1.8f,Offset(15.5f,8f))
                   line(3.5f,16f,9f,10.5f);line(9f,10.5f,14f,16f);line(14f,16f,17f,13f);line(17f,13f,21f,17f)}
                Symbol.AUDIO->listOf(3,6,10,5,2).forEachIndexed{i,h->line(4f+i*4f,12f-h,4f+i*4f,12f+h)}
                Symbol.TOOLS->{listOf(8f,16f,10f).forEachIndexed{i,x->
                   val y=i*7f+5f;line(3f,y,x-2.2f,y);line(x+2.2f,y,21f,y)
                   drawCircle(color,2.2f,Offset(x,y),style=pen)
                }}
                Symbol.BOOK->{frame(3f,3f,18f,18f);line(8f,3f,8f,21f);line(12f,9f,17f,9f);line(12f,13f,15f,13f)}
            }
        }
    }
}

@Composable fun Logo(){
   Box(Modifier.padding(end=10.dp).size(36.dp).background(teal,RoundedCornerShape(11.dp)),contentAlignment=Alignment.Center){
      Glyph(Symbol.BOOK,Color.White,Modifier.size(23.dp))
   }
}

@Composable fun Models(enabled:Boolean,compact:Boolean){
   var open by rememberSaveable{mutableStateOf(false)}
   TextButton({open=true},enabled=enabled,contentPadding=PaddingValues(horizontal=if(compact)4.dp else 10.dp)){
      if(!compact){
         Glyph(Symbol.TOOLS,teal,Modifier.size(19.dp))
         Spacer(Modifier.width(6.dp))
      }
      Text(t("Models","النماذج"))
   }
   if(open)AlertDialog(onDismissRequest={open=false},title={Text(t("Models and accounts","النماذج والحسابات"))},
      text={
         Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            if(BuildConfig.ASSISTED)AccountSettings(enabled)
            Text(t("Speech recognition","تفريغ الصوت"),fontWeight=FontWeight.Bold)
            Text(t("Base is included. Import Small for more detail on supported devices.",
                   "نموذج Base مدمج. استورد Small لدقة أعلى على الأجهزة المناسبة."),color=muted)
            SpeechSettings(enabled)
            HorizontalDivider()
            Text(t("Study notes","صياغة للمراجعة"),fontWeight=FontWeight.Bold)
            Text(t("Choose Qwen3 or Qwen3.5 to combine slide text and speech.",
              "اختر Qwen3 أو Qwen3.5 لدمج نص الشريحة مع التفريغ."),color=muted)
            RewriteButton(enabled=enabled)
         }
      },confirmButton={TextButton({open=false}){Text(t("Done","تم"))}})
}

@Composable private fun StackArt(){
   Box(Modifier.size(110.dp,100.dp),contentAlignment=Alignment.Center){
      Box(Modifier.offset(x=5.dp,y=(-11).dp).rotate(12f).size(80.dp,56.dp).background(Color(0xFF467875),RoundedCornerShape(9.dp)))
      Box(Modifier.offset(x=1.dp,y=(-5).dp).rotate(2f).size(86.dp,59.dp).background(mint,RoundedCornerShape(9.dp)))
      Column(Modifier.offset(y=6.dp).rotate(-8f).size(88.dp,61.dp).background(Color(0xFFF4FFFD),RoundedCornerShape(9.dp)).padding(10.dp),
             verticalArrangement=Arrangement.SpaceBetween){
         Box(Modifier.width(29.dp).height(5.dp).background(teal,CircleShape))
         Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.Bottom){
            Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
               listOf(31,35,22).forEach{Box(Modifier.width(it.dp).height(3.dp).background(Color(0xFFB6CDCC),CircleShape))}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(3.dp),verticalAlignment=Alignment.Bottom){
               listOf(11,17,25).forEach{Box(Modifier.width(5.dp).height(it.dp).background(teal,CircleShape))}
            }
         }
      }
   }
}

@Composable private fun RowScope.Input(symbol:Symbol,label:String,tint:Color,enabled:Boolean,onClick:()->Unit){
   Surface(onClick=onClick,modifier=Modifier.weight(1f),shape=RoundedCornerShape(18.dp),enabled=enabled,color=Color.White){
      Row(Modifier.heightIn(min=72.dp).padding(horizontal=11.dp,vertical=10.dp).alpha(if(enabled)1f else .45f),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
         Box(Modifier.size(36.dp).background(tint.copy(alpha=.095f),RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){
            Glyph(symbol,tint,Modifier.size(21.dp))
         }
         Text(label,style=MaterialTheme.typography.labelLarge,fontWeight=FontWeight.SemiBold)
      }
   }
}

@Composable fun LectureLibrary(projects:List<Project>,db:Store,importing:Boolean,free:Boolean,
  video:()->Unit,screen:()->Unit,zoom:()->Unit,link:()->Unit,audio:()->Unit,photos:()->Unit,select:(Long)->Unit){
  var sources by rememberSaveable{mutableStateOf(false)}
  Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter){
    LazyColumn(Modifier.widthIn(max=810.dp).fillMaxWidth(),contentPadding=PaddingValues(16.dp,4.dp,16.dp,24.dp),
       verticalArrangement=Arrangement.spacedBy(10.dp)){
       item{
          Surface(onClick=video,enabled=!importing,shape=RoundedCornerShape(24.dp),contentColor=Color.White,color=deep){
             Row(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=20.dp),verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){
                   Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
                      Box(Modifier.size(7.dp).background(mint,CircleShape))
                      Text((if(BuildConfig.ASSISTED)t("Local · optional AI","محلي · مساعد اختياري") else t("On device","المعالجة على جهازك"))+"  ·  v"+BuildConfig.VERSION_NAME,color=mint,style=MaterialTheme.typography.labelMedium)
                   }
                   Text(t("Import video","اختيار فيديو"),fontWeight=FontWeight.Bold,fontSize=24.sp,lineHeight=30.sp)
                   Text(t("Slides, transcript and notes","شرائح وتفريغ وملاحظات"),color=Color(0xFFDAE9E9),style=MaterialTheme.typography.bodyMedium)
                }
                StackArt()
             }
          }
       }
       item{FilledTonalButton(onClick=zoom,enabled=free,modifier=Modifier.fillMaxWidth()){
          Glyph(Symbol.LIVE,teal,Modifier.size(21.dp))
          Spacer(Modifier.width(10.dp))
          Text(t("Zoom Lite · slides + captions","زوم خفيف · شرائح وترجمة"),fontWeight=FontWeight.Bold)
       }}
       item{OutlinedButton({sources=!sources},Modifier.fillMaxWidth()){
          Text(if(sources)t("Hide sources  −","إخفاء المصادر  −") else t("Audio, YouTube, screen or images  +","صوت، يوتيوب، شاشة أو صور  +"))
       }}
       if(sources){
       item{Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
          Input(Symbol.LIVE,t("Zoom or any app","زوم أو أي تطبيق"),teal,free,screen)
          Input(Symbol.LINK,"YouTube",Color(0xFFAB3C46),!importing,link)
       }}
       item{Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
          Input(Symbol.AUDIO,t("Recording","تسجيل محفوظ"),Color(0xFF7251A5),!importing,audio)
          Input(Symbol.PHOTO,t("Screenshots","لقطات شاشة"),Color(0xFF3664AD),free,photos)
       }}
       }
       if(importing)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
       item{Row(Modifier.padding(top=14.dp,bottom=3.dp),verticalAlignment=Alignment.CenterVertically){
          Text(t("My lectures","محاضراتي"),Modifier.weight(1f),fontSize=20.sp,fontWeight=FontWeight.Bold)
          Text(projects.size.toString(),color=teal,fontWeight=FontWeight.Bold,modifier=Modifier.background(Color(0xFFDCEEE9),CircleShape).padding(12.dp,4.dp))
       }}
       if(projects.isEmpty())item{
          Text(t("Your lectures will appear here.",
              "ستظهر محاضراتك هنا بعد اختيار أول ملف."),color=muted,style=MaterialTheme.typography.bodyMedium)
       }
       items(projects,key={it.id}){p->
          val cover by produceState<Slide?>(null,p.id,p.state){
             value=withContext(Dispatchers.IO){db.last(p.id)}
          }
          Surface(onClick={select(p.id)},shape=RoundedCornerShape(18.dp),color=Color.White){
             Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Box(Modifier.size(84.dp,54.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFE7F3F0)),contentAlignment=Alignment.Center){
                   val image=cover
                   if(image!=null && !p.audioOnly)Thumb(image)
                   else Glyph(if(p.audioOnly)Symbol.AUDIO else Symbol.PLAY,teal)
                }
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                   Text(p.title,maxLines=2,fontWeight=FontWeight.SemiBold,overflow=TextOverflow.Ellipsis)
                   val state=when(p.state){"Complete"->t("Ready to review","جاهزة للمراجعة");"Ready"->t("New","جديدة");else->p.state}
                   Text((if(p.photos)"" else stamp(p.duration)+"   ·   ")+state,color=muted,style=MaterialTheme.typography.bodySmall,maxLines=2)
                }
             }
          }
       }
    }
  }
}

@Composable fun ExportMenu(formats:List<Format>,save:(Format)->Unit){
   var open by remember{mutableStateOf(false)}
   Box{
      Button({open=true}){Text(t("Export  ▾","تصدير  ▾"))}
      DropdownMenu(open,{open=false}){
         formats.forEach{f->DropdownMenuItem(text={Text(when(f){
            Format.HTML->t("HTML · interactive index","HTML مع فهرس تفاعلي")
            Format.DRAFTS->t("PDF with AI drafts","PDF مع المسودات")
            Format.STUDY->t("PDF with reviewed notes or excerpts","PDF مع الملاحظات المعتمدة أو مقتطفات")
            Format.PDF->t("Slides only · PDF","الشرائح فقط · PDF")
            Format.TXT->t("Full transcript · TXT","التفريغ الكامل · TXT")
            Format.FOUR->t("4 slides per page","٤ شرائح في الصفحة")
            Format.SIX->t("6 slides per page","٦ شرائح في الصفحة")
            Format.INK->t(f.label,"توفير الحبر")
            Format.CLEAN->t(f.label,"سبورة بيضاء")
            else->f.label
         })},onClick={open=false;save(f)})}
      }
   }
}
