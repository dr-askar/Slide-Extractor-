package pro.slide

import java.net.URI
import java.net.URLDecoder

data class LectureLink(val id:String,val start:Long=0) {
 fun url(ms:Long=start)="https://www.youtube.com/watch?v=$id&t="+ms.coerceAtLeast(0)/1000+"s"
}

fun youtubeLink(raw:String):LectureLink? {
 val token=Regex("""(?i)(?:https?://)?(?:(?:m|www|music)\.)?(?:youtube\.com|youtu\.be)/[^\s<>]+""")
    .find(raw.take(8192))?:return null
 if(token.range.first>0 && !raw[token.range.first-1].isWhitespace())return null
 return runCatching {
   val value=token.value.trimEnd('.',',',')','،','"')
   val uri=URI(if("://" in value)value else "https://$value")
   require(uri.userInfo==null && uri.port==-1)
   val path=uri.path.trim('/').split('/')
   val args=uri.rawQuery.orEmpty().split('&').associate{
     it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=',""),"UTF-8")
   }
   val id=when(uri.host.lowercase().removePrefix("www.")){
     "youtu.be"->path.singleOrNull()
     "youtube.com","m.youtube.com","music.youtube.com"->when(path.first()){
       "watch"->args["v"]
       "live","shorts","embed"->path.getOrNull(1)
       else->null
     }
     else->null
   }?:return null
   require(Regex("[A-Za-z0-9_-]{11}").matches(id))
   val t=args["t"]?:args["start"]?:uri.fragment?.removePrefix("t=")?:""
   val seconds=Regex("""(\d{1,6})([hms]?)""").findAll(t).sumOf{
     it.groupValues[1].toLong()*when(it.groupValues[2]){"h"->3600L;"m"->60L;else->1L}
   }
   LectureLink(id,seconds.coerceIn(0,604800)*1000)
 }.getOrNull()
}
