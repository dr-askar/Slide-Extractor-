package pro.slide

import org.junit.Assert.*
import org.junit.Test

class LightZoomTest {
    private val lite=Project(id=1,uri=SCREEN_URI,source=LIGHT_ZOOM,captions=true,title="Zoom",duration=12000)
    @Test fun noAudio(){
        assertTrue(lite.lightZoom)
        assertNull(lite.playbackPackage)
        assertFalse(lite.copy(voice="auto").lightZoom)
        assertFalse(lite.copy(source="").lightZoom)
    }
    @Test fun cleanup(){
        val p=lite.copy(voice="auto",source="app",captions=false)
        val s=Slide(project=1,time=0,path="img",spoken=true,transcript="lecture")
        assertTrue(canReleaseAudio(p,true,listOf(s)))
        assertFalse(canReleaseAudio(p,false,listOf(s)))
        assertFalse(canReleaseAudio(p,true,listOf(s,s.copy(spoken=false))))
        assertFalse(canReleaseAudio(p,true,listOf(s.copy(transcript=""))))
        assertFalse(canReleaseAudio(p.copy(soundUri="file"),true,listOf(s)))
    }
    @Test fun textOnlyJournal(){
        val cues=readCcLog(sequenceOf("0\tأهلاً","0\tdup","bad","2000\tشرح","5000\tlate"),4000)
        assertEquals(listOf("أهلاً","شرح"),cues.map{it.text})
        assertEquals(listOf(0L,2000L),cues.map{it.start})
    }
    @Test fun findBand(){
        val dark=IntArray(150){if(it in 77..130)480 else 0}
        val ink=IntArray(150){if(it in 84..97 || it in 105..120)65 else 0}
        assertEquals(77..127,ccBand(dark,ink,640))
        assertNull(ccBand(dark,IntArray(150),640))
        assertNull(ccBand(IntArray(150),ink,640))
    }
}
