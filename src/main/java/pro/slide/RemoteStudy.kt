package pro.slide

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.*

internal class ServiceError(val status:Int):IOException()
internal suspend fun requestStudy(query:StudyQuery,token:String):StudyReply=withContext(Dispatchers.IO){
    requestStudyBlocking(query,token,coroutineContext)
}
internal fun requestStudyBlocking(query:StudyQuery,token:String,coroutineContext:kotlin.coroutines.CoroutineContext):StudyReply{
    check(BuildConfig.ASSISTED && token.isNotBlank() && token.all{it.code in 33..126})
    val bytes=query.payload().toByteArray()
    coroutineContext.ensureActive()
    val conn=URL(query.provider.endpoint).openConnection() as HttpsURLConnection
    return try{
        conn.instanceFollowRedirects=false
        conn.useCaches=false
        conn.connectTimeout=15000
        conn.readTimeout=90000
        conn.requestMethod="POST"
        conn.doOutput=true
        conn.setFixedLengthStreamingMode(bytes.size)
        conn.setRequestProperty("Content-Type","application/json; charset=utf-8")
        conn.setRequestProperty("Authorization","Bearer $token")
        coroutineContext.ensureActive()
        conn.outputStream.use{it.write(bytes)}
        val status=conn.responseCode
        if(status !in 200..299)throw ServiceError(status)
        val out=ByteArrayOutputStream()
        conn.inputStream.use{stream->
            val buf=ByteArray(8192)
            while(true){
                coroutineContext.ensureActive()
                val n=stream.read(buf)
                if(n<0)break
                check(out.size()+n<=1024*1024)
                out.write(buf,0,n)
            }
        }
        parseReply(out.toString("UTF-8"))
    }finally{conn.disconnect()}
}
