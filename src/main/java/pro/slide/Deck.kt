package pro.slide

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.text.TextUtils
import org.json.JSONObject
import java.io.*
import java.util.zip.*
import java.security.MessageDigest

// Legacy Anki package (schema 11), with a single basic template.
fun deck(c:Context,p:Project,list:List<Slide>,out:OutputStream,progress:(Int)->Unit){
 val file=File.createTempFile("deck",".anki2",c.cacheDir)
 val now=System.currentTimeMillis()/1000
 val did=p.id; val mid=1792048301L
 val model="""{"id":$mid,"name":"SlideExtract Basic","type":0,"mod":$now,"usn":-1,"sortf":0,"did":$did,
 "tmpls":[{"name":"Review","ord":0,"qfmt":"{{Front}}","afmt":"{{FrontSide}}<hr id=answer>{{Back}}","did":null,"bqfmt":"","bafmt":""}],
 "flds":[{"name":"Front","ord":0,"sticky":false,"rtl":false,"font":"Arial","size":20,"media":[]},{"name":"Back","ord":1,"sticky":false,"rtl":false,"font":"Arial","size":20,"media":[]}],
 "css":".card { font:20px sans-serif; text-align:center } img {max-width:100%}","latexPre":"","latexPost":"","latexsvg":false,"req":[[0,"any",[0]]],"tags":[],"vers":[]}"""
 fun info(id:Long,name:String)="""{"id":$id,"name":${JSONObject.quote(name)},"mod":$now,"usn":-1,"desc":"","dyn":0,"collapsed":false,"browserCollapsed":false,"conf":1,"extendNew":10,"extendRev":50,"newToday":[0,0],"revToday":[0,0],"lrnToday":[0,0],"timeToday":[0,0]}"""
 val config="""{"1":{"id":1,"name":"Default","mod":0,"usn":0,"maxTaken":60,"autoplay":true,"timer":0,"replayq":true,"dyn":false,"new":{"bury":true,"delays":[1,10],"initialFactor":2500,"ints":[1,4,0],"order":1,"perDay":20},"rev":{"bury":true,"ease4":1.3,"ivlFct":1,"maxIvl":36500,"perDay":200,"hardFactor":1.2},"lapse":{"delays":[10],"leechAction":0,"leechFails":8,"minInt":1,"mult":0}}}"""
 val media=JSONObject()
 try{
   SQLiteDatabase.openOrCreateDatabase(file,null).use{db->
     db.beginTransaction()
     try{
       db.execSQL("CREATE TABLE col(id integer primary key,crt integer,mod integer,scm integer,ver integer,dty integer,usn integer,ls integer,conf text,models text,decks text,dconf text,tags text)")
       db.execSQL("CREATE TABLE notes(id integer primary key,guid text,mid integer,mod integer,usn integer,tags text,flds text,sfld integer,csum integer,flags integer,data text)")
       db.execSQL("CREATE TABLE cards(id integer primary key,nid integer,did integer,ord integer,mod integer,usn integer,type integer,queue integer,due integer,ivl integer,factor integer,reps integer,lapses integer,left integer,odue integer,odid integer,flags integer,data text)")
       db.execSQL("CREATE TABLE revlog(id integer primary key,cid integer,usn integer,ease integer,ivl integer,lastIvl integer,factor integer,time integer,type integer)")
       db.execSQL("CREATE TABLE graves(usn integer,oid integer,type integer)")
       val decks="""{"1":${info(1,"Default")},"$did":${info(did,p.title)}}"""
       db.execSQL("INSERT INTO col VALUES(1,?,?,?,11,0,0,0,'{}',?,?,?,'{}')",
          arrayOf<Any>(now,now*1000,now*1000,"""{"$mid":$model}""",decks,config))
       list.forEachIndexed{i,s->
          val name="slide-${p.id}-${s.id}.jpg"
          media.put(i.toString(),name)
          val question=s.note.ifBlank{s.text.lineSequence().firstOrNull().orEmpty().ifBlank{"Slide ${i+1}"}}+" · "+stamp(s.time)
          val front="<div dir=auto>"+TextUtils.htmlEncode(question)+"</div>"
          val back="""<img src="$name"><div dir="auto">${TextUtils.htmlEncode(s.text).replace("\n","<br>")}</div>"""
          val sum=MessageDigest.getInstance("SHA-1").digest(question.toByteArray()).take(4)
             .fold(0L){n,v->n*256+(v.toInt() and 255)}
          val nid=did+i
          db.execSQL("INSERT INTO notes VALUES(?,?,?,?,-1,'',?,?,?,0,'')",
             arrayOf<Any>(nid,"${did.toString(36)}-${s.id.toString(36)}",mid,now,front+"\u001f"+back,question,sum))
          db.execSQL("INSERT INTO cards VALUES(?,?,?,0,?,-1,0,0,?,0,0,0,0,0,0,0,0,'')",arrayOf<Any>(nid,nid,did,now,i+1))
       }
       db.setTransactionSuccessful()
     }finally{db.endTransaction()}
   }
   ZipOutputStream(out).use{zip->
     zip.putNextEntry(ZipEntry("collection.anki2"));file.inputStream().use{it.copyTo(zip)};zip.closeEntry()
     zip.entry("media",media.toString())
     list.forEachIndexed{i,s->zip.image(i.toString(),s);progress(i+1)}
   }
 }finally{SQLiteDatabase.deleteDatabase(file)}
}
