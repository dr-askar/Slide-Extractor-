package pro.slide

import android.content.Context
import android.graphics.*
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import java.io.File

val Project.photos get()=uri=="pictures"
val languages=listOf("ara" to "العربية","eng" to "English","deu" to "Deutsch","fra" to "Français","spa" to "Español","tur" to "Türkçe")
@Composable fun ReadingLang(code:String,set:(String)->Unit){
  Text(t("Slide text · choose up to 3","نص الشريحة · اختر حتى ٣ لغات"))
  Column {
    languages.chunked(3).forEach{group->
      Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
        group.forEach{(value,label)->
          val picks=code.split("+")
          FilterChip(value in picks,{
             if(value in picks && picks.size>1)set((picks-value).joinToString("+"))
             if(value !in picks && picks.size<3)set((picks+value).joinToString("+"))
          },{Text(label)})
        }
      }
    }
  }
}

@Composable fun SpokenLang(code:String,set:(String)->Unit){
  Setting(t("Transcribe & summarize locally","تفريغ الصوت وتلخيصه على الجهاز"),code!="off"){set(if(it)"auto" else "off")}
  if(code=="off")return
  Text(t("Choose the main spoken language. Auto may lock after 3–5 windows.","اختر لغة الشرح الأساسية حتى مع المصطلحات الإنكليزية. التلقائي يحاول تثبيت اللغة بعد ٣ إلى ٥ مقاطع."),style=MaterialTheme.typography.bodySmall)
  Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(5.dp)){
     (listOf("auto" to t("Auto","تلقائي"))+languages.mapIndexed{i,p->listOf("ar","en","de","fr","es","tr")[i] to p.second}).forEach{(k,v)->
       FilterChip(code==k,{set(k)},{Text(v)})
     }
  }
}

@Composable fun StudyPane(s:Slide){
 if(s.transcript.isBlank()){Thumb(s,true);return}
 var view by rememberSaveable(s.draft.isNotBlank()){mutableIntStateOf(if(s.currentDraft().isNotBlank())0 else 1)}
 Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
   listOf(t("Slide","الشريحة"),t("Key sentences","الخلاصة"),t("Transcript","التفريغ")).forEachIndexed{i,v->
     FilterChip(view==i,{view=i},{Text(v)})
   }
 }
 val content:@Composable ()->Unit={
   Surface(color=MaterialTheme.colorScheme.secondaryContainer,shape=MaterialTheme.shapes.medium){
     Column(Modifier.fillMaxWidth().padding(12.dp)){
       Text(t("Automatic transcript · verify details","تفريغ آلي · راجع التفاصيل"),style=MaterialTheme.typography.labelSmall)
       Spacer(Modifier.height(6.dp))
       SelectionContainer{Text(if(view==1)s.summary else s.transcript,
         style=MaterialTheme.typography.bodyMedium.copy(textDirection=androidx.compose.ui.text.style.TextDirection.Content))}
     }
   }
 }
 BoxWithConstraints(Modifier.fillMaxWidth()){
   if(view==0)Thumb(s,true) else if(maxWidth>=550.dp){
     Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
       Box(Modifier.weight(1.3f)){Thumb(s,true)}
       Box(Modifier.weight(1f)){content()}
     }
   }else Column(verticalArrangement=Arrangement.spacedBy(10.dp)){Thumb(s,true);content()}
 }
}

fun pictures(c:Context,uris:List<Uri>,language:String,db:Store):Long{
 val p=Project(uri="pictures",title="Screenshots · "+uris.size,duration=0,language=language,state="Complete")
 val folder=c.folder(p.id)
 try{
   Reader(c,language).use{reader->
     uris.forEachIndexed{i,u->
        val b=ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver,u)){d,info,_->
          d.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
          val w=info.size.width;val h=info.size.height
          val ratio=minOf(1f,2300f/maxOf(w,h))
          d.setTargetSize(maxOf(1,(w*ratio).toInt()),maxOf(1,(h*ratio).toInt()))
        }
        val file=File(folder,"$i.jpg")
        val crop=panel(signature(b),b.width.toFloat()/b.height)
        storeImage(b,file)
        val part=warp(b,crop)
        try{
           val s=Slide(project=p.id,time=i*1000L,path=file.path,crop=crop.joinToString(","),
               flag=if(crop==full)"" else "Auto crop")
           db.write(reader.scan(part,s))
        }finally{part.recycle()}
     }
   }
   hideRepeats(db,p.id)
   db.save(p)
   return p.id
 }catch(e:Exception){db.clear(p.id);folder.deleteRecursively();throw e}
}
