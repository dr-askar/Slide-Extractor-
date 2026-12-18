package pro.slide

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AssistantRequestTest {
    private val q=StudyQuery(Provider.ROUTER,"openrouter/free",StudyTask.NOTES,"Arabic","مبدأ \"x\"\nΔv = 5")
    @Test fun onlyReviewedText(){
        for(provider in Provider.entries){
            val obj=Json.parseToJsonElement(q.copy(provider=provider,model=provider.defaultModel).payload()).jsonObject
            assertEquals(2,obj.getValue("messages").jsonArray.size)
            assertEquals(q.excerpt,obj.getValue("messages").jsonArray[1].jsonObject.getValue("content").jsonPrimitive.content)
            assertFalse(obj.containsKey("plugins"))
            assertFalse(obj.containsKey("web_search_options"))
            assertTrue(safeLink(provider.endpoint))
        }
    }
    @Test fun explicitSearch(){
        val web=q.copy(task=StudyTask.WEB)
        assertTrue(web.payload().contains("plugins"))
        assertFalse(web.copy(provider=Provider.GOOGLE).valid())
        val open=web.copy(provider=Provider.OPENAI)
        assertEquals("gpt-5-search-api",open.target)
        assertTrue(open.payload().contains("web_search_options"))
    }
    @Test fun limits(){
        assertFalse(q.copy(excerpt=" ").valid())
        assertFalse(q.copy(model="a\nb").valid())
        assertFalse(q.copy(excerpt="a".repeat(12001)).valid())
        assertTrue(q.copy(excerpt="a".repeat(12000)).valid())
    }
    @Test fun trustedProtocolOnly(){
        val reply=parseReply("""{"choices":[{"message":{"content":"hi","annotations":[
            {"url_citation":{"url":"https://example.org/a"}},
            {"url_citation":{"url":"file:///etc/hosts"}},
            {"url_citation":{"url":"https://user@example.com/"}},
            {"url_citation":{"url":"https://example.org/a"}}]}}]}""")
        assertEquals(listOf("https://example.org/a"),reply.links)
        assertEquals("hi",reply.body)
        assertFalse(safeLink("javascript:alert(1)"))
    }
    @Test fun invalidAnswer(){
        for(raw in listOf("{}", """{"choices":[{"message":{"content":null}}]}""","""{"choices":[]}""")){
            assertTrue(runCatching{parseReply(raw)}.isFailure)
        }
    }
}
