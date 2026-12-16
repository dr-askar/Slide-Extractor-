package pro.slide
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class SpeechQualityTest {
 @Test fun microphones(){
    val a=floatArrayOf(.2f,-.2f,.4f)
    assertArrayEquals(a,mixStereo(a.copyOf(),FloatArray(3)),0f)
    assertArrayEquals(a,mixStereo(FloatArray(3),a.copyOf()),0f)
    assertArrayEquals(a,mixStereo(a.copyOf(),FloatArray(3){-a[it]}),0f)
    assertArrayEquals(floatArrayOf(.3f,.1f),mixStereo(floatArrayOf(.2f,.2f),floatArrayOf(.4f,0f)),.0001f)
 }
 @Test fun softAudio(){
    var accepted=0
    val chunks=PauseChunks{v,_->accepted+=speechWindow(v).size}
    chunks.add(FloatArray(16000){.0018f*sin(it*.2).toFloat()})
    chunks.finish()
    assertEquals(16000,accepted)
 }
 @Test fun boundary(){
    val b=SpeechBoundary()
    repeat(20){b.observe(FloatArray(320){.003f})}
    assertFalse(b.ready(400))
    assertTrue(b.ready(900))
    repeat(5){b.observe(FloatArray(320))}
    assertFalse(b.ready(420))
    b.observe(FloatArray(320))
    assertFalse(b.ready(-421))
    assertTrue(b.ready(-420))
 }
 @Test fun silence(){
    val v=FloatArray(16000*8){when(it/16000){0->.1f;4->.002f;7->-.1f;else->0f}}
    val out=compactSilence(v)
    assertEquals(3*16000+4*5120,out.size)
    assertEquals(16000,out.count{it==.002f})
    assertEquals(16000,out.count{it==-.1f})
    assertSame(out,compactSilence(out))
 }
 @Test fun sources(){
    assertTrue(protectSources("Granulocytic sarcoma in AML","هذا شرح طويل من التسجيل الصوتي"))
    assertTrue(protectSources("gradual, painless, unilateral",""))
    assertFalse(preserveMeaning("painless","آلام خفيفة"))
    assertTrue(painConflict("بدون ألم","بدون علاج مع آلام خفيفة"))
    assertFalse(painConflict("painless","بدون ألم"))
    assertFalse(needsActualText("العين","نيعلا"))
    assertTrue(needsActualText("العين","     "))
    assertTrue(needsActualText("RAPD","RAPD"))
 }
}
