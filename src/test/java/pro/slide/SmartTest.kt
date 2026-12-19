package pro.slide

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SmartTest {
    private fun entry(id:Int,speech:String="تفسير بلغة ثانية"):NoteInput {
        val s=Slide(id=id.toLong(),project=1,time=id*1000L,path="",text="Tumor $id",transcript=speech)
        return NoteInput(s,s)
    }
    private fun record(item:NoteInput,note:String)=buildJsonObject{
        put("id",item.key);put("note",note)
    }
    @Test fun mixedHeadingKeepsStoredText(){
        val s=entry(1).raw.copy(text="Rhabdomyosarcoma",summary="raw summary")
        val d=s.copy(sourceKey=s.sourceId(),draft="## **شرح الحالة**\n- وصف موضع الكتلة")
        assertTrue(protectSources(d.text,d.transcript))
        val out=d.studyNote(true)
        assertTrue(out.warning.isNotBlank())
        assertEquals("شرح الحالة\n• وصف موضع الكتلة",out.body)
        assertEquals(s.summary,d.studyNote(false).body)
        assertFalse(d.copy(text="changed").studyCopy(true).contains("شرح الحالة"))
        assertEquals(d.draft,d.copy(approved=true).studyNote(true).body)
        assertFalse(d.copy(draft=sourcePair(d.text,d.transcript,"ar"),draftLanguage="ar")
            .studyCopy(true).contains("مسودة ذكية"))
    }
    @Test fun keepSupportedLines(){
        val s=entry(3).raw.copy(text="IOP 18, left eye")
        val out=s.copy(sourceKey=s.sourceId(),draft="IOP 18\nIOP 28\n**Check left eye**").studyNote(true)
        assertTrue(out.body.contains("18"))
        assertFalse(out.body.contains("28"))
        assertTrue(out.body.endsWith("Check left eye"))
        assertTrue(out.warning.isNotBlank())
    }
    @Test fun removeRunsOnly(){
        val text="وصف الحالة "+"المستخدمة ".repeat(26)+"ثم التقييم"
        assertEquals("وصف الحالة المستخدمة […] ثم التقييم",withoutLoops(text))
        assertEquals("معنى آخر هنا […]",withoutLoops("معنى آخر هنا ".repeat(4).trim()))
        for(s in listOf("0 0 0 0","OD OD OS OS","نعم نعم نعم","RAPD + + +","20 * 200 cGy","- 2.5 D","2*3*4"))
            assertEquals(s,readableDraft(s))
        assertEquals(text,entry(1,text).source.transcript)
        assertFalse(entry(1,text).speech.contains("المستخدمة المستخدمة"))
    }
    @Test fun mapByKeyOrReject(){
        val items=listOf(entry(1),entry(2))
        val a=record(items[0],"first")
        val b=record(items[1],"ثاني")
        assertEquals(listOf("first","ثاني"),groupAnswers(items,JsonArray(listOf(b,a)).toString()))
        for(s in listOf("broken","{}","[]","[$a]","[$a,$a]","[$a,$b,$a]","[$a,null]",
            "[$a,"+record(entry(3),"wrong")+"]","[$a,"+record(items[1]," /no_think")+"]"))
            assertNull(groupAnswers(items,s))
        val p=Json.parseToJsonElement(planBody("demo","English",groupPrompt(items),true)).jsonObject
        assertTrue(p.str("instructions").contains("JSON array"))
        assertEquals("false",p.str("store"))
    }
    @Test fun downgradeOnBadFormatButNeverReplayBillingErrors(){
        val items=listOf(entry(1),entry(2))
        val saved=mutableListOf<String>()
        val calls=mutableListOf<Boolean>()
        val writer=SmartWriter{_,multi->calls+=multi;if(multi)"[bad]" else "valid"}
        repeat(3){writer.write(items){_,s->saved+=s}}
        assertEquals(listOf(true,false,false,true,false,false,false,false),calls)
        assertEquals(List(6){"valid"},saved)
        var requests=0
        val error=SmartWriter{_,_->requests++;throw ServiceError(429)}
        assertTrue(runCatching{error.write(items){_,_->fail()}}.exceptionOrNull() is ServiceError)
        assertEquals(1,requests)
    }
    @Test fun repairOnlyMissingNumbersAndFallback(){
        fun pending(id:Int,body:String):Slide{
            val s=entry(id).raw
            return s.copy(draft=body,sourceKey=s.sourceId())
        }
        val mix=listOf(entry(1).raw,pending(2,"useful 2"),pending(3,"unknown 42"),
            pending(4,"unknown 42").copy(approved=true),entry(5).raw.copy(hidden=true),
            pending(6,sourcePair(entry(6).ocr,entry(6).speech,"source")))
        val repair=smartItems(mix,NoteScope.REPAIR)
        assertEquals(listOf(1L,3L,6L),repair.map{it.raw.id})
        assertEquals(1,estimatedRequests(repair,true))
        assertEquals(3,estimatedRequests(repair,false))
        assertEquals(1,smartItems(mix,NoteScope.MISSING).size)
        assertEquals(4,smartItems(mix,NoteScope.ALL).size)
    }
    @Test fun boundedGroupsAndCompleteLongSlides(){
        val items=(1..89).map{entry(it)}
        assertEquals(23,noteGroups(items.asSequence(),true).count())
        assertEquals(89,noteGroups(items.asSequence(),false).count())
        val long=entry(3,"a".repeat(24000))
        val input=listOf(entry(1),long,entry(2))
        val groups=noteGroups(input.asSequence(),true).toList()
        assertEquals(input,groups.flatten())
        assertEquals(3,groups.size)
        var assembled=""
        SmartWriter{v,_->assembled+=v;"valid"}.write(listOf(long)){_,_->}
        assertEquals(long.input,assembled)
    }
    @Test fun earlyBoundariesMatchFinal(){
        val starts=listOf(0L,9000L,20000L,30000L)
        val audio=listOf("A. B.","B. C.","D. E.","F. G.").mapIndexed{i,clip->
            SpeechSlice(1,i,i*10000L,i*10000L+10500,clip,true,"","en")
        }
        val alignment=SpeechAlignment(starts,"en")
        val early=mutableListOf<String>()
        for(slice in audio){
            alignment.append(slice)
            alignment.readyBefore(slice.startMs){i,s->assertEquals(early.size,i);early.add(s)}
        }
        assertEquals(alignSpeech(starts,audio,"en").dropLast(1),early)
        val feed=SmartFeed()
        for(i in 1..24)feed.offer(entry(i).raw,entry(i).source)
        feed.close(true)
        assertEquals(12,feed.items{true}.count())
        assertEquals(0,feed.items{false}.count())
    }
    @Test fun recoverAfterSingleMalformedReply(){
        val items=(1..145).map{entry(it)}
        var calls=0
        val results=mutableListOf<Int>()
        val saved=mutableListOf<Long>()
        val engine=SmartWriter({results.add(it)}){raw,group->
            calls++
            if(!group)"single" else if(calls==8)"[]" else
                JsonArray(Json.parseToJsonElement(raw).jsonArray.reversed().map{
                    val id=it.jsonObject.str("id")
                    buildJsonObject{put("id",id);put("note","verified "+id)}
                }).toString()
        }
        for(group in noteGroups(items.asSequence(),true))engine.write(group){item,text->
            if(item.raw.id in 29L..32L || item.raw.id==145L)assertEquals("single",text)
            else assertEquals("verified "+item.key,text)
            saved+=item.raw.id
        }
        assertEquals(items.map{it.raw.id},saved)
        assertEquals(41,calls)
        assertEquals(140,results.sum())
        assertEquals(1,results.count{it==0})
    }
    @Test fun usageIsOptional(){
        val delta="""data: {"type":"response.output_text.delta","delta":"Hello"}"""
        val event="""data: {"type":"response.completed","response":{"usage":{"input_tokens":230,"output_tokens":91}}}"""
        var used=0L
        assertEquals("Hello",readPlan(sequenceOf(delta,event)){i,o->used=i+o})
        assertEquals(321L,used)
        readPlan(sequenceOf(delta,"""data: {"type":"response.completed"}""")){_,_->fail()}
    }
    @Test fun metricsUpgrade(){
        val f=File.createTempFile("performance",".csv")
        try{
            val old=Metrics.header.substringBefore(",networkMs")
            val line=List(24){"1"}.joinToString(",")
            f.writeText("$old\n$line\n")
            Metrics.append(f,line+",90,4,1,100,30,1,0,0,4,true,ar,60000,3,1,2,429,1,2")
            val rows=f.readLines()
            assertTrue(rows.all{it.split(",").size==42})
            assertEquals(line+",".repeat(18),rows[1])
            assertEquals(listOf("3","1","2","429","1","2"),rows[2].split(",").takeLast(6))
            assertEquals(Metrics.header,rows.first())
        }finally{f.delete()}
    }

    // Optional private fixture. No lecture material or credentials belong in git.
    @Test fun offlinePdfReplay(){
        val f=System.getenv("SLIDE_NOTE_SAMPLE")?.let(::File)?:return
        val rows=Json.parseToJsonElement(f.readText()).jsonArray
        val items=rows.mapIndexed{i,e->
            val row=e.jsonObject
            val s=entry(i+1).raw.copy(text=row.str("ocr"),transcript=row.str("summary"))
            val content=readableDraft(row.str("body"))
            if(row.str("kind")=="draft")assertFalse(content.contains("##"))
            NoteInput(s,s)
        }
        var requests=0
        var committed=0
        val engine=SmartWriter { raw,multi->
            requests++
            if(multi)JsonArray(Json.parseToJsonElement(raw).jsonArray.reversed().map{
                val id=it.jsonObject.str("id")
                buildJsonObject{put("id",id);put("note","verified "+id)}
            }).toString() else "single"
        }
        for(group in noteGroups(items.asSequence(),true))engine.write(group){item,text->
            if(group.size>1)assertEquals("verified "+item.key,text)
            committed++
        }
        assertEquals(items.size,committed)
        println("Offline replay: ${items.size} inputs, $requests mock calls, $committed mapped outputs")
    }
}
