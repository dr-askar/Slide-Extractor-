package pro.slide

import org.junit.Test
import org.junit.Assert.*
import java.security.*
import java.security.interfaces.RSAPublicKey
import kotlinx.serialization.json.*

class PlanTest {
 @Test fun smartRouting(){
    assertTrue(fastPlanSpeech("smart",true))
    assertFalse(fastPlanSpeech("smart",false))
    assertFalse(fastPlanSpeech("hybrid",true))
    val source=Slide(project=1,time=0,path="",transcript="source")
    val draft=source.copy(draft="existing notes",sourceKey=source.sourceId())
    assertTrue(batchEligible(source))
    assertFalse(batchEligible(draft))
    assertTrue(batchEligible(draft,true))
    assertFalse(batchEligible(draft.copy(approved=true),true))
    assertFalse(batchEligible(draft.copy(hidden=true),true))
    assertFalse(batchEligible(source.copy(transcript=""),true))
 }
 @Test fun proofAndScope(){
    assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    assertFalse(authorizedScope("openid email"))
    assertTrue(authorizedScope("resource.invoke chatgpt.tokens.use.direct"))
 }
 @Test fun identity(){
    val pair=KeyPairGenerator.getInstance("RSA").apply{initialize(2048)}.generateKeyPair()
    val key=pair.public as RSAPublicKey
    val keys=buildJsonObject{putJsonArray("keys"){addJsonObject{
        put("kid","k");put("kty","RSA");put("n",b64(key.modulus.toByteArray()));put("e",b64(key.publicExponent.toByteArray()))
    }}}
    val header=b64("""{"alg":"RS256","kid":"k"}""".toByteArray())
    val payload=b64("""{"iss":"https://auth.openai.com","sub":"x","exp":1200,"nonce":"abc","aud":"app"}""".toByteArray())
    val signer=Signature.getInstance("SHA256withRSA")
    signer.initSign(pair.private)
    signer.update("$header.$payload".toByteArray())
    val jwt="$header.$payload."+b64(signer.sign())
    assertEquals("x",verified(jwt,keys,"app","abc",1000))
    assertTrue(runCatching{verified(jwt,keys,"app","bad",1000)}.isFailure)
    assertTrue(runCatching{verified(jwt,keys,"bad","abc",1000)}.isFailure)
    assertTrue(runCatching{verified(jwt,keys,"app","abc",1200)}.isFailure)
    assertTrue(runCatching{verified(jwt+"f",keys,"app","abc",1000)}.isFailure)
 }
 @Test fun stream(){
    val delta="""data: {"type":"response.output_text.delta","delta":"مرحبا"}"""
    assertEquals("مرحبا",readPlan(sequenceOf(delta,"","""data: {"type":"response.completed"}""")))
    assertTrue(runCatching{readPlan(sequenceOf(delta,"data: [DONE]"))}.isFailure)
    val json=Json.parseToJsonElement(planBody("test","Arabic","x")).jsonObject
    assertEquals("false",json.str("store"));assertEquals("true",json.str("stream"))
    assertTrue(json["input"] is JsonArray)
 }
 @Test fun catalog(){
    assertEquals(listOf("a" to "Name"),modelList("""{"models":[{"slug":"a","visibility":"list","display_name":"Name"},{"slug":"b","visibility":"hide"}]}"""))
 }
 @Test fun chunks(){
    val text="a".repeat(11499)+"🎓"+"ب".repeat(17000)
    val parts=batchParts(text)
    assertEquals(text,parts.joinToString(""))
    assertTrue(parts.all{it.length<=11500 && !it.last().isHighSurrogate()})
    assertTrue(shouldSend(true,45,"123",""))
    assertFalse(shouldSend(true,95,"abc",""))
    assertTrue(shouldSend(false,95,"abc",""))
    assertFalse(canReplay("extractBatch",false))
    assertFalse(canReplay("batch",false))
 }
}
