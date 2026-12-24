package com.pepe.quickdraw30

import com.pepe.quickdraw30.content.*
import org.junit.Test
import org.junit.Assert.*

class MatchTests {
    private fun aim(target: Plate)=Ray(V(0f,0f,0f),target.pos)
    @Test fun fairDeckAndSightLines() {
        repeat(500) { seed ->
            val cards=Deck(seed.toLong())
            for(lane in 0..3) repeat(4) {
                val batch=List(6){ cards.next(lane) }
                assertEquals(6,batch.map { Pair(it.tier,it.pos.y>-.25f) }.distinct().size)
                batch.zipWithNext().forEach { (a,b) ->
                    val ray=aim(a)
                    assertFalse(b.contains(ray.point(ray.atZ(b.pos.z))))
                }
            }
        }
    }
    @Test fun timingAndNoImplicitHits() {
        val m=Match()
        m.arm(1000,Mode.SINGLE,0,1)
        val a=m.plates.first()
        assertFalse(a.contains(a.pos+V(.16f,.36f,0f)))
        assertTrue(a.contains(a.pos+V(0f,.36f,0f)))
        m.tick(3999)
        assertNull(m.fire(3999,0,aim(a)))
        m.tick(4000)
        assertNull(m.fire(4000,1,aim(a)))
        assertEquals(a,m.fire(4000,0,aim(a))?.plate)
        assertNotEquals(a,m.plates.first())
        assertNull(m.fire(4094,0,aim(a)))
        assertNull(m.fire(4095,0,aim(a))!!.plate)
        assertNotNull(m.fire(33999,0,aim(m.plates[0])))
        assertNull(m.fire(34000,0,aim(m.plates[1])))
        m.tick(34000)
        assertEquals(Phase.RESULT,m.phase)
        assertEquals(Record(2,3),m.record)
        assertEquals(67,m.record.accuracy)
        assertEquals(0,Record(0,0).accuracy)
    }
    @Test fun bothHandsAndAtomicReplacements() {
        repeat(100) { seed ->
            val m=Match()
            m.arm(0L,Mode.DUAL,1,seed.toLong())
            m.tick(3000)
            for(j in 0 until 600) {
                val i=(seed+j)%4
                val old=m.plates[i]
                assertEquals(old,m.fire(3000L+j/2*100L,j%2,aim(old))!!.plate)
                assertNotSame(old,m.plates[i])
                assertEquals(4,m.plates.map { it.lane }.toSet().size)
                assertEquals(j+1,m.hits)
            }
            assertNull(m.fire(33000L,0,aim(m.plates[0])))
        }
    }
    @Test fun sameFrameSameTargetCountsOnce() {
        val m=Match()
        m.arm(0,Mode.DUAL,1,733L)
        m.tick(3000)
        val ray=aim(m.plates[2])
        m.fire(3000,1,ray)
        m.fire(3000,0,ray)
        assertEquals(Record(1,2),m.record)
    }
}
