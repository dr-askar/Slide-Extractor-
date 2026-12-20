package pro.slide

import org.junit.Assert.*
import org.junit.Test

class MeetingReviewTest {
    private fun slide(i:Long)=Slide(id=i,project=1,time=i*1000,path="img",text="Slide $i",transcript="Review $i")
    @Test fun panelExcludedButTranscriptPreserved(){
        val room=slide(1).copy(flag=BREAK_FLAG)
        val second=slide(2).copy(flag=REVIEW_REPEAT,hidden=true,repeatOf=1)
        val cards=reviewCards(listOf(room,second,slide(3)))
        assertTrue(cards[0].transcript.contains("Review 1"))
        assertTrue(cards[0].transcript.contains("Review 2"))
        assertEquals(3L,lectureInputs(cards,true).single().raw.id)
        assertTrue(meetingOnly(IntArray(N),IntArray(N),.5f))
        assertFalse(meetingOnly(IntArray(N){210},IntArray(N){0xffffff},2f))
        assertFalse(meetingOnly(IntArray(N){35},IntArray(N){0x800000},2f))
    }
    @Test fun longDiscussionDoesNotStarveNextSlide(){
        val parts=lectureInputs(listOf(slide(3).copy(transcript="Alpha ".repeat(1100)),slide(4)),true)
        assertEquals(listOf(3L,4L,3L),spreadLecture(parts).map{it.raw.id})
    }
    @Test fun meetingLinkIsLocal(){
        assertEquals("Finding",meetingText("Finding\nexample.zoom.us/j/123"))
        assertTrue(studySpeech("The pressure in the left eye is 21\nNo pressure in the left eye is 21").contains("No pressure"))
    }
    @Test fun cleanOverlapOnlyInReadingCopy(){
        val raw="[00:00:01] We saw the left eye\n[00:00:02] saw the left eye at 12 mmHg\nNot 21 mmHg"
        assertEquals("We saw the left eye at 12 mmHg\nNot 21 mmHg",studySpeech(raw))
    }
}
