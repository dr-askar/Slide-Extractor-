package pro.slide

import org.junit.Assert.*
import org.junit.Test

class PlanPickerTest {
    private val a=listOf("astra-1" to "Astra Mini","normal" to "Regular","gpt-mini" to "Small")
    @Test fun neverPickAstraByPosition(){
        assertEquals("gpt-mini",planSelection(a,null))
        assertEquals("",planSelection(a.take(2),null))
        assertEquals("",planSelection(emptyList(),null))
    }
    @Test fun savedIdWinsOrRequiresReselection(){
        assertEquals("normal",planSelection(a.reversed(),"normal"))
        assertEquals("",planSelection(a,"gone"))
    }
}
