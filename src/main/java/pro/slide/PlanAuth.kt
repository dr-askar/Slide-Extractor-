package pro.slide

import android.content.*
import android.net.Uri
import android.os.SystemClock
import java.net.*
import java.security.SecureRandom
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

private const val tokenEndpoint="$issuer/api/accounts/oauth/token"
private fun randomCode()=b64(ByteArray(32).also{SecureRandom().nextBytes(it)})
private fun form(fields:Map<String,String>)=fields.entries.joinToString("&"){
    it.key+"="+URLEncoder.encode(it.value,"UTF-8")
}
private fun call(url:String,body:String?=null,token:String="",encoded:Boolean=false,stream:Boolean=false):String{
    check(BuildConfig.ASSISTED)
    val conn=URL(url).openConnection() as HttpsURLConnection
    try{
        conn.instanceFollowRedirects=false
        conn.useCaches=false
        conn.connectTimeout=15000
        conn.readTimeout=90000
        if(token.isNotBlank())conn.setRequestProperty("Authorization","Bearer $token")
        if(body!=null){
            val bytes=body.toByteArray()
            conn.requestMethod="POST"
            conn.doOutput=true
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.setRequestProperty("Content-Type",if(encoded)"application/x-www-form-urlencoded" else "application/json")
            conn.outputStream.use{it.write(bytes)}
        }
        val status=conn.responseCode
        if(status !in 200..299)throw ServiceError(status)
        return conn.inputStream.bufferedReader().use{reader->
            if(stream)readPlan(reader.lineSequence(),Metrics::usage) else buildString{
                val buf=CharArray(4096)
                while(true){
                    val n=reader.read(buf)
                    if(n<0)break
                    require(length+n<2000000)
                    append(buf,0,n)
                }
            }
        }
    }finally{conn.disconnect()}
}
private fun obj(raw:String)=Json.parseToJsonElement(raw).jsonObject
private fun token(fields:Map<String,String>)=obj(call(tokenEndpoint,form(fields+("resource" to resource)),encoded=true))
private fun now()=System.currentTimeMillis()/1000
private fun Credential.updated(response:JsonObject):Credential{
    val granted=response.str("scope").ifBlank{scope}
    require(authorizedScope(granted) && response.str("access_token").isNotBlank())
    return copy(secret=response.str("access_token"),refresh=response.str("refresh_token").ifBlank{refresh},
        expires=now()+response.str("expires_in").toLong(),scope=granted)
}
@Synchronized internal fun currentKey(c:Context,id:String):Credential{
    val key=Vault.list(c).single{it.id==id}
    if(!key.plan || key.expires>now()+120)return key
    check(key.refresh.isNotBlank())
    val updated=key.updated(token(mapOf("grant_type" to "refresh_token","client_id" to key.client,"refresh_token" to key.refresh)))
    Vault.save(c,updated)
    return updated
}
internal fun removeKey(c:Context,k:Credential):Boolean{
    val revoked=!k.plan || runCatching{
        val discovery=obj(call("$issuer/.well-known/openid-configuration"))
        val url=discovery.str("revocation_endpoint")
        require(url.startsWith("$issuer/") && k.refresh.isNotBlank())
        call(url,form(mapOf("token" to k.refresh,"token_type_hint" to "refresh_token","client_id" to k.client)),encoded=true)
        true
    }.getOrDefault(false)
    Vault.save(c,k,true)
    return revoked
}
internal fun catalog(c:Context,id:String)=modelList(call("$resource/models",token=currentKey(c,id).secret))
internal fun planAnswer(key:Credential,model:String,language:String,text:String,multiple:Boolean=false,heading:Boolean=false):String{
    require(key.plan && authorizedScope(key.scope))
    return call("$resource/responses",planBody(model,language,text,multiple,heading),key.secret,stream=true)
}
private suspend fun callback(server:ServerSocket,state:String):Uri{
    val end=SystemClock.elapsedRealtime()+180000
    server.soTimeout=750
    while(SystemClock.elapsedRealtime()<end){
        currentCoroutineContext().ensureActive()
        val socket=try{server.accept()}catch(e:SocketTimeoutException){continue}
        socket.use{
            it.soTimeout=2500
            val line=runCatching{
                val input=it.getInputStream().buffered()
                buildString{
                    while(length<16384){
                        val ch=input.read()
                        if(ch<0 || ch==10)break
                        append(ch.toChar())
                    }
                }
            }.getOrNull().orEmpty()
            val path=line.substringAfter("GET ","").substringBefore(' ')
            val uri=Uri.parse(path)
            val ok=line.startsWith("GET /auth/callback?") && uri.getQueryParameters("state")==listOf(state)
            val text=if(ok)"Request received. Return to SlideExtract." else "Invalid request."
            runCatching{it.getOutputStream().write(("HTTP/1.1 "+(if(ok)"200 OK" else "400 Bad Request")+
                "\r\nContent-Type: text/plain\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n"+text).toByteArray())}
            if(ok)return uri
        }
    }
    error("Timeout")
}
internal suspend fun connectAccount(c:Context,chat:Boolean,label:String):Credential{
    val state=randomCode()
    val verifier=randomCode()
    val nonce=randomCode()
    val config=c.getSharedPreferences("plan-host",0)
    val host=config.getString("host",null)?:"urn:uuid:"+newId().also{check(config.edit().putString("host","urn:uuid:"+it).commit())}
    val prior=config.getString("client",null)
    val address=if(chat)"127.0.0.1" else "localhost"
    val result=ServerSocket(0,4,InetAddress.getByName("127.0.0.1")).use{server->
        val redirect="http://$address:${server.localPort}/auth/callback"
        val fields=mutableMapOf("state" to state,"code_challenge" to challenge(verifier),"code_challenge_method" to "S256")
        if(chat){
            fields+=mapOf("response_type" to "code","nonce" to nonce,"redirect_uri" to redirect,
                "client_id" to (prior?:"dynamic_agent_client"),"ext_agent_host_id" to host,
                "scope" to "openid profile email offline_access resource.invoke $direct","resource" to resource)
            if(prior==null)fields["agent_name_hint"]="SlideExtract"
        }else fields+=mapOf("callback_url" to redirect,"key_label" to "SlideExtract")
        val url=if(chat)"$issuer/api/accounts/authorize" else "https://openrouter.ai/auth"
        withContext(Dispatchers.Main){
            c.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url+"?"+form(fields))).addCategory(Intent.CATEGORY_BROWSABLE))
        }
        callback(server,state) to redirect
    }
    val uri=result.first
    require(uri.getQueryParameter("error")==null)
    val code=uri.getQueryParameters("code").single().also{require(it.isNotBlank())}
    if(!chat){
        val payload=buildJsonObject{put("code",code);put("code_verifier",verifier);put("code_challenge_method","S256")}
        val key=obj(call("https://openrouter.ai/api/v1/auth/keys",payload.toString())).str("key")
        require(key.isNotBlank())
        return Credential(newId(),label,Provider.ROUTER.name,key)
    }
    val client=uri.getQueryParameter("client_id")?:prior?:error("Registration")
    require(client.isNotBlank() && client!="dynamic_agent_client" && (prior==null || prior==client))
    val response=token(mapOf("client_id" to client,"code" to code,"redirect_uri" to result.second,
        "code_verifier" to verifier,"grant_type" to "authorization_code"))
    val identity=response.str("id_token")
    val sub=verified(identity,obj(call("$issuer/.well-known/jwks.json")),client,nonce,now())
    val old=Vault.list(c).firstOrNull{it.plan && it.client==client && it.sub==sub}
    val key=Credential(old?.id?:newId(),label,"ChatGPT","",client,sub,identity=identity).updated(response)
    check(config.edit().putString("client",client).commit())
    return key
}
