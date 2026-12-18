package pro.slide

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.json.*

internal data class Credential(val id:String,val name:String,val kind:String,val secret:String,
    val client:String="",val sub:String="",val refresh:String="",val expires:Long=0,val identity:String="",val scope:String=""){
    val plan get()=kind=="ChatGPT"
    fun encode()=buildJsonObject{
        put("id",id);put("name",name);put("kind",kind);put("secret",secret);put("client",client)
        put("sub",sub);put("refresh",refresh);put("expires",expires);put("identity",identity);put("scope",scope)
    }
    override fun toString()="Credential(redacted)"
}
internal fun newId()=UUID.randomUUID().toString()
internal object Vault {
    private const val alias="slide.credentials.1"
    private fun key():SecretKey{
        val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        return store.getKey(alias,null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }
    private fun file(c:Context)=AtomicFile(File(c.noBackupFilesDir,"keys.v1"))
    @Synchronized fun list(c:Context):List<Credential>{
        val file=file(c)
        if(!file.baseFile.exists())return emptyList()
        val bytes=file.readFully()
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes,0,12))
        return Json.parseToJsonElement(cipher.doFinal(bytes,12,bytes.size-12).decodeToString()).jsonArray.map{
            with(it.jsonObject){Credential(str("id"),str("name"),str("kind"),str("secret"),str("client"),
                str("sub"),str("refresh"),str("expires").toLong(),str("identity"),str("scope"))}
        }
    }
    @Synchronized fun save(c:Context,item:Credential,remove:Boolean=false){
        val items=list(c).filterNot{it.id==item.id}.toMutableList()
        if(!remove)items.add(item)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key())
        require(cipher.iv.size==12)
        val data=cipher.iv+cipher.doFinal(JsonArray(items.map{it.encode()}).toString().toByteArray())
        val f=file(c)
        val out=f.startWrite()
        try{out.write(data);f.finishWrite(out)}catch(e:Exception){f.failWrite(out);throw e}
    }
}
