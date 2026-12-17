package pro.slide

import org.junit.Assert.*
import org.junit.Test

class PhaseZeroTest {
 @org.junit.Before fun optIn(){org.junit.Assume.assumeTrue(System.getenv("SLIDE_RED")=="1")}
 private fun groups(width:Int,moving:Boolean):Int{
    val layout=Layout()
    val gate=Gate()
    var count=0
    repeat(1200){frame->
       val x0=W-width-3
       val y0=(H-width*9/16)/2
       val offset=if(moving && frame/6%2==1)width/3 else 0
       val pixels=IntArray(N){i->
          val x=i%W;val y=i/W
          when{
             x in x0 until x0+width && y in y0 until H-y0->
                if(x-x0 in 8+offset..width/3+offset && y-y0 in 5..35)178 else 55
             x in 6..195 && y in 25..155 && y%14<3->30
             else->250
          }
       }
       if(gate.offer(pixels,frame*500L,layout.read(pixels))!=null)count++
    }
    return count
 }
 @Test fun sideWebcam(){
    val widths=listOf(80,96,112)
    assertEquals(1,groups(96,false))
    assertEquals(listOf(1,1,1),widths.map{groups(it,true)})
 }
 @Test fun identicalPixelsWithNoisyOcr(){
    val pixels=IntArray(N){if(it%W in 42..180 && it/W in 30..50)10 else 240}
    assertTrue("A spurious dash must not create a new slide",
       repeated(pixels,pixels.clone(),"Glaukom Therapie","Glaukom - Therapie"))
 }
}
