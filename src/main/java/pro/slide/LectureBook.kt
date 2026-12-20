package pro.slide

import android.content.*
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import android.util.Base64OutputStream
import kotlinx.coroutines.CancellationException
import java.io.*
import java.security.MessageDigest

internal fun lectureSlides(p:Project,all:List<Slide>):List<Slide>{
    return reviewCards(if(p.audioOnly)all else reviewRows(all,p.screen && p.captions))
}
private fun digestBook(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).hex()
internal fun bookId(slides:List<Slide>)=digestBook(slides.joinToString("|"){it.id.toString()+":"+it.sourceId()+":"+digestBook(it.currentDraft())})
internal class LecturePlan(c:Context,p:Project,val slides:List<Slide>,model:String,private val lang:String){
    val fingerprint=bookId(slides)
    val items=lectureInputs(if(model.isEmpty())slides else slides.map{if(it.approved)it else it.copy(draft="",sourceKey="")},p.screen && p.captions)
    private val dir=File(c.folder(p.id),"lecture-cache")
    val files=items.associate{it.key to File(dir,digestBook("v1|$model|$lang|"+it.raw.sourceId()+"|"+it.input)+".txt")}
    fun cached(item:NoteInput):String?=files.getValue(item.key).takeIf{it.length()>0}?.readText()
        ?.takeIf{lectureLanguage(it,lang=="Arabic")}
    val missing=lectureBatches(items.filter{cached(it)==null})
    fun store(item:NoteInput,text:String){
        dir.mkdirs()
        val tmp=File.createTempFile("part",".tmp",dir)
        try{tmp.writeText(text);check(tmp.renameTo(files.getValue(item.key)))}finally{tmp.delete()}
    }
}
private fun escapeHtml(s:String)=s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
private fun OutputStream.html(s:String){write(s.toByteArray())}

internal fun Context.lectureBook(p:Project,all:List<Slide>,job:Intent,dest:Uri,progress:(String)->Unit):String{
    val lang=if(job.getStringExtra("lang")=="ar")"Arabic" else "English"
    val model=job.getStringExtra("model").orEmpty()
    val keyId=job.getStringExtra("account").orEmpty()
    val cap=job.getIntExtra("cap",0).coerceAtLeast(0)
    val rows=if(p.audioOnly)all else reviewRows(all,p.screen && p.captions){Processor.pause}
    val cards=reviewCards(rows)
    val plan=LecturePlan(this,p,cards,model,lang)
    if(job.getBooleanExtra("fromVideo",false))check(cards.isNotEmpty()){"No visible slides"}
    else check(plan.fingerprint==job.getStringExtra("snapshot")){"Slides changed · راجع المحاضرة مجدداً"}
    fun checkStop(){if(Processor.pause)throw CancellationException("Paused")}
    val groups=plan.missing.take(cap)
    var error=""
    val ar=lang=="Arabic"
    val retry=if(job.getBooleanExtra("allParts",false) && cap>0) minOf(6,groups.size*2) else 0
    var calls=0
    var delayed=false
    fun ask(g:List<NoteInput>,again:Boolean):String{
        checkStop()
        check(BuildConfig.ASSISTED && keyId.isNotBlank() && model.isNotBlank())
        val key=currentKey(this,keyId)
        checkStop()
        calls++
        progress("ChatGPT · "+if(again)"↻ $calls" else "$calls / ${groups.size}")
        Metrics.smartRequest(true)
        val start=android.os.SystemClock.elapsedRealtime()
        return try{planAnswer(key,model,lang,groupPrompt(g),true,heading=true)}
            finally{Metrics.requestTime(android.os.SystemClock.elapsedRealtime()-start)}
    }
    try{
        runLectureBatches(groups,ar,retry,{g,_,again->
            if(again && calls>=groups.size+retry)return@runLectureBatches "[]"
            try{ask(g,again)}catch(e:Exception){
                if(e is CancellationException)throw e
                val temporary=(e is ServiceError && e.status in listOf(502,503,504)) ||
                    e is java.net.SocketTimeoutException || e is java.net.SocketException ||
                    (e is IllegalStateException && e.message=="Disconnected")
                if(!temporary || retry==0 || delayed || again)throw e
                delayed=true
                repeat(12){checkStop();Thread.sleep(250)}
                ask(g,true)
            }
        },{item,note->plan.store(item,note);Metrics.groupResult(1);Metrics.savedDraft()})
    }catch(e:CancellationException){throw e}
    catch(e:Exception){error=aiFailure(e)}
    fun pick(en:String,arabic:String)=if(ar)arabic else en
    val tmp=File.createTempFile("book",".html",cacheDir)
    val bySlide=plan.items.groupBy{it.raw.id}
    val available=plan.items.mapNotNull{item->plan.cached(item)?.let{item.key to it}}.toMap()
    val waiting=plan.items.size-available.size
    val deck=plan.slides.filterNot{it.meetingInterval()}
    val breaks=plan.slides.filter{it.meetingInterval()}
    val gaps=deck.count{it.transcript.isBlank()}
    val title=escapeHtml(p.title)
    try{
        tmp.outputStream().buffered().use{out->
            out.html("""<!doctype html><html dir="${pick("ltr","rtl")}"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:; style-src 'unsafe-inline'"><title>$title</title>
            <style>body{background:#edf4f4;color:#163547;font:18px/1.75 sans-serif;margin:auto;max-width:900px}article,header{background:white;margin:12px 0;padding:16px;border-radius:12px}h1,h2,summary,a{font-size:1.04em;color:#006658}p{white-space:pre-wrap;overflow-wrap:anywhere}summary{cursor:pointer}img{width:100%;height:auto}small{color:#8e5017}details{padding:10px;background:#eff7f7;margin-top:8px}article:target{outline:2px solid teal}</style>
            <header id="top"><h1>$title</h1>${deck.size} ${pick("slides","شريحة")} · $gaps ${pick("without transcript","بلا تفريغ")}<br>""")
            if(breaks.isNotEmpty())out.html("<a href='#intervals'>"+pick("Meeting intervals and captions","فترات الاجتماع والنصوص المحفوظة")+" ("+breaks.size+")</a><br>")
            if(p.captions)out.html(pick("On-screen captions may have gaps.","ترجمة الشاشة قد تفوّت بعض الكلام.")+"<br>")
            if(model.isNotBlank()){
                out.html("${available.size} / ${plan.items.size} "+pick("parts explained","جزء تم شرحه")+" · $calls "+pick("requests","طلب")+"<br>")
                if(waiting>0)out.html(pick("Resume with the same model and language in Reprocess lecture.","للاستكمال افتح إعادة معالجة المحاضرة واختر نفس النموذج واللغة.")+"<br>")
            }
            if(model.isNotEmpty() && waiting>0)out.html("$waiting "+pick("parts without AI notes","جزء بلا صياغة آلية")+"<br>")
            if(error.isNotBlank())out.html(escapeHtml(error)+"<br>")
            out.html("</header>")
            if(deck.isNotEmpty()){
                out.html("<nav id='contents' style='background:white;padding:16px;margin:12px 0;border-radius:12px'><details open><summary><b>"+pick("Contents","فهرس المحاضرة")+"</b></summary>")
                deck.forEachIndexed{idx,slide->
                    val note=bySlide[slide.id].orEmpty().firstNotNullOfOrNull{available[it.key]}?:slide.currentDraft()
                    val label=contentsTitle(slide,note,ar,idx+1)
                    out.html("<a style='display:block;padding:6px;border-bottom:1px solid #dfeaea;text-decoration:none' href='#s$idx'><bdi>${idx+1} · ${stamp(slide.time)}</bdi>　<bdi>"+escapeHtml(label)+"</bdi></a>")
                }
                out.html("</details></nav>")
            }
            (deck+breaks).forEachIndexed{i,s->
                if(i==deck.size)out.html("<header id='intervals'>"+pick("Meeting intervals · kept locally","فترات الاجتماع · محفوظة محلياً")+"</header>")
                checkStop()
                progress("HTML · ${i+1} / ${plan.slides.size}")
                val side=s.meetingInterval()
                val label=if(side)pick("Interval","فاصل")+" "+(i-deck.size+1) else "${i+1} / ${deck.size}"
                out.html("""<article id="s$i"><h2>$label · <bdi>${stamp(s.time)}</bdi></h2>""")
                if(!side && !p.audioOnly && !s.discussion && File(s.path).isFile){
                    val image=rendered(s)
                    try{
                        out.html("""<img loading="lazy" alt="" src="data:image/jpeg;base64,""")
                        Base64OutputStream(out,Base64.NO_WRAP or Base64.NO_CLOSE).use{check(image.compress(Bitmap.CompressFormat.JPEG,89,it))}
                        out.html("\">")
                    }finally{image.recycle()}
                }
                fun para(text:String){if(text.isNotBlank())out.html("<p dir=auto>"+escapeHtml(text)+"</p>")}
                val notes=bySlide[s.id].orEmpty().mapNotNull{available[it.key]}
                val saved=if((model.isNotBlank() || side || notes.isNotEmpty()) && !s.approved)"" else s.currentDraft()
                val body=if(saved.isNotEmpty())saved else notes.joinToString("\n\n")
                if(notes.isNotEmpty() && notes.size<bySlide[s.id].orEmpty().size)out.html("<small>"+pick("Partial explanation · full saved source below","شرح جزئي · النص المحفوظ كاملاً بالأسفل")+"</small><br>")
                if(body.isNotEmpty()){
                    if(!s.approved)out.html("<small>"+pick("AI draft · check against source","مسودة آلية · راجع الأصل")+"</small>")
                    val flags=review(s,body,if(ar)"ar" else "en")
                    if(flags.added.isNotEmpty() || flags.meaningCheck || flags.languageMismatch)
                        out.html("<br><small>"+pick("Check numbers, wording and language","راجع الأرقام والمعنى واللغة")+"</small>")
                    para(body)
                }
                val readingCopy=p.captions && !side && s.transcript.isNotBlank()
                if(!side && model.isNotBlank() && body.isBlank() && !bySlide[s.id].isNullOrEmpty())
                    out.html("<strong>"+pick("Explanation pending · original below","الشرح قيد الانتظار · النص الأصلي بالأسفل")+"</strong><br>")
                if(readingCopy && body.isBlank()){
                    out.html("<small>"+pick("On-screen captions · unverified","ترجمة الشاشة · تحتاج مراجعة")+"</small>")
                    val cleaned=studySpeech(s.transcript)
                    if(cleaned.length<=1800)para(cleaned) else{
                        val cut=cleaned.lastIndexOf(' ',900).takeIf{it>500}?:900
                        para(cleaned.take(cut))
                        out.html("<details><summary>"+pick("Continue reading","متابعة القراءة")+"</summary>")
                        para(cleaned.drop(cut))
                        out.html("</details>")
                    }
                }
                para(s.note)
                if(s.transcript.isBlank())out.html("<small>"+pick("No saved speech","لا يوجد كلام محفوظ")+"</small>")
                out.html("<details"+(if(!side && !readingCopy && (body.isBlank() || notes.size<bySlide[s.id].orEmpty().size))" open" else "")+"><summary>"+pick("Saved source","النص المحفوظ")+"</summary>")
                para(s.transcript)
                para(s.readableText())
                out.html("</details>")
                val archive=rows.filter{(it.id==s.id || it.repeatOf==s.id) && it.draft.isNotBlank() && it.draft!=saved}
                if(archive.isNotEmpty()){
                    out.html("<details><summary>"+pick("Previous drafts","المسودات السابقة")+"</summary>")
                    for(old in archive)para("["+stamp(old.time)+"] "+old.draft)
                    out.html("</details>")
                }
                out.html("<a href='#top'>↑</a></article>")
            }
            out.html("</html>")
        }
        checkStop()
        requireNotNull(contentResolver.openOutputStream(dest,"wt")).use{out->tmp.inputStream().use{it.copyTo(out)}}
    }finally{tmp.delete()}
    if(model.isNotBlank() && available.isNotEmpty()){
        getSharedPreferences("lectureOutput",Context.MODE_PRIVATE).edit()
            .putString("model_"+p.id,model).putString("lang_"+p.id,if(ar)"ar" else "en").apply()
    }
    if(job.getBooleanExtra("applyReview",false) && rows!=all)Library.of(this).applyReview(p.id,all,rows)
    return if(model.isEmpty())"✓ HTML" else if(error.isNotEmpty())"$error · $waiting" else "✓ HTML · "+pick("Pending","متبقّي")+" $waiting"
}

internal fun Context.videoHtml(p:Project,slides:List<Slide>,input:Intent,progress:(String)->Unit):Pair<Uri,String>{
    val job=Intent().putExtra("fromVideo",true).putExtra("lang",input.getStringExtra("lang"))
    if(input.action=="videoBook"){
        val cap=input.getIntExtra("cap",0)
        require(cap==5 || cap==20 || cap==Int.MAX_VALUE)
        job.putExtra("model",input.getStringExtra("model"))
           .putExtra("account",input.getStringExtra("account"))
           .putExtra("cap",cap).putExtra("allParts",cap==Int.MAX_VALUE)
    }
    val title=p.title.substringBeforeLast('.').map{if(it.isLetterOrDigit() || it in " -_")it else '_'}.joinToString("").take(48).ifBlank{"Lecture"}
    val values=ContentValues().apply{
        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME,"$title-${System.currentTimeMillis()}.html")
        put(android.provider.MediaStore.MediaColumns.MIME_TYPE,"text/html")
        put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,android.os.Environment.DIRECTORY_DOWNLOADS+"/SlideExtract")
        put(android.provider.MediaStore.MediaColumns.IS_PENDING,1)
    }
    val dest=requireNotNull(contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,values))
    try{
        val result=lectureBook(p,slides,job,dest,progress)
        if(Processor.pause)throw CancellationException("Paused")
        val publish=ContentValues().apply{put(android.provider.MediaStore.MediaColumns.IS_PENDING,0)}
        check(contentResolver.update(dest,publish,null,null)==1)
        return dest to result
    }catch(e:Exception){
        runCatching{contentResolver.delete(dest,null,null)}
        throw e
    }
}

internal fun Context.withLectureDrafts(p:Project,all:List<Slide>,fallback:List<Slide>):List<Slide>{
    val prefs=getSharedPreferences("lectureOutput",Context.MODE_PRIVATE)
    val model=prefs.getString("model_"+p.id,null)?:return fallback
    val code=prefs.getString("lang_"+p.id,"en")?:"en"
    val cards=lectureSlides(p,all)
    val plan=LecturePlan(this,p,cards,model,if(code=="ar")"Arabic" else "English")
    val parts=plan.items.groupBy{it.raw.id}
    var matched=false
    val result=cards.map{s->
        val group=parts[s.id].orEmpty()
        val notes=group.mapNotNull{plan.cached(it)}
        if(s.approved || notes.isEmpty())s else{
            matched=true
            val prefix=if(notes.size==group.size)"" else if(code=="ar")"شرح جزئي\n" else "Partial notes\n"
            s.copy(draft=prefix+notes.joinToString("\n\n"),sourceKey=s.sourceId(),draftLanguage=code,approved=false)
        }
    }
    return if(matched)result else fallback
}
