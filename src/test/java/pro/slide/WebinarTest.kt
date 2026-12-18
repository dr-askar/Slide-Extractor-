package pro.slide
import org.junit.Assert.*
import org.junit.Test

class WebinarTest {
    private fun sample(moving:Boolean=false,extra:Boolean=false):IntArray =
        IntArray(N){i->
            val x=i%W
            val y=i/W
            when{
                x in 21..239 -> if(x in 31..204 && y in 42..49)30 else 248
                x in 262..319 && y in 0..35 ->
                    if(moving && x in 274..286 && y in 7..22)90 else 201
                extra && x in 263..307 && y in 84..123->190
                else->0
            }
        }
    @Test fun noVerticalTruncationOrStaticImageRemoval(){
        val bounds=WebinarBounds()
        val a=sample()
        val b=sample(true)
        assertEquals(full,bounds.read(a,1.955f))
        assertEquals(full,bounds.read(a,1.955f))
        val crop=bounds.read(b,1.955f)!!
        assertEquals(0f,crop[1],0f)
        assertEquals(1f,crop[5],0f)
        assertTrue(crop[2] in .75f.. .78f)
        assertEquals(crop,bounds.read(b,1.955f))
        assertEquals(full,bounds.read(sample(true,true),1.955f))
        assertEquals(full,bounds.read(b,1.955f))
        assertNull(bounds.read(a,.62f))
        assertNull(bounds.read(IntArray(N),1.95f))
    }
    @Test fun mirrorAndContentChanges(){
        fun mirror(a:IntArray)=IntArray(N){i->a[i/W*W+W-1-i%W]}
        val bounds=WebinarBounds()
        val a=mirror(sample())
        val b=mirror(sample(true))
        bounds.read(a,1.95f)
        val crop=bounds.read(b,1.95f)!!
        assertTrue(crop[0] in .22f.. .25f)
        val r=Region((crop[0]*W).toInt()+3,(crop[2]*W).toInt()-3)
        assertFalse(compare(a,b,r).changed)
        for(y in 115..143)for(x in 115..190)b[y*W+x]=0
        assertTrue(compare(a,b,r).changed)
    }
    @Test fun textBandsDoNotCutOffOtherRows(){
        val a=sample()
        for(x in 262..319)for(y in 0..35)a[y*W+x]=0
        for(x in 55..171)a[92*W+x]=50
        val crop=panel(a,1.95f)
        assertEquals(0f,crop[1],0f)
        assertEquals(1f,crop[5],0f)
    }
}
