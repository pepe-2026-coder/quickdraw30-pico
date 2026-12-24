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
        assertNotNull(m.fire(4190,0,aim(m.plates[0])))
        assertEquals(Record(2,3,12),m.record)
        assertEquals(8,m.record.ranked)
        m.tick(33999)
        assertNotNull(m.fire(33999,0,aim(m.plates[0])))
        assertNull(m.fire(34000,0,aim(m.plates[1])))
        m.tick(34000)
        assertEquals(Phase.RESULT,m.phase)
        assertEquals(75,m.record.accuracy)
        assertEquals(0,Record(0,0).accuracy)
    }
    @Test fun warningReplacementAndFinalHorn() {
        val m=Match()
        m.arm(0,Mode.SINGLE,1,92)
        val initial=m.plates.toList()
        assertEquals(0L,m.warningMs(0,2999))
        m.tick(6999)
        assertEquals(0L,m.warningMs(0,6999))
        m.tick(7000)
        assertEquals(2000L,m.warningMs(0,7000))
        m.tick(8999)
        assertEquals(1L,m.warningMs(1,8999))
        m.fire(8999,1,aim(initial[1]))
        assertEquals(0L,m.warningMs(1,8999))
        val expired=mutableListOf<Plate>()
        m.tick(9000) { p ->
            assertNotSame(p,m.plates[p.lane])
            assertEquals(4,m.plates.map { it.lane }.distinct().size)
            expired.add(p)
        }
        assertEquals(initial.filter { it.lane!=1 },expired)
        assertEquals(Record(1,1,6,0,3),m.record)
        assertEquals(0,m.record.ranked)
        assertEquals(100,m.record.accuracy)
        assertEquals(30,m.record.deduction)
        m.tick(14998)
        assertEquals(3,m.explosions)
        m.tick(14999)
        assertEquals(4,m.explosions)
        m.arm(20000,Mode.DUAL,0,10)
        assertEquals(0,m.explosions)
        m.tick(52000)
        assertEquals(16,m.explosions)
        assertEquals(0L,m.warningMs(0,52000))
        m.tick(53000)
        m.tick(92000)
        assertEquals(16,m.explosions)
        assertEquals(Phase.RESULT,m.phase)
        assertEquals(93,Record(18,22,126,4,1).ranked)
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
        assertEquals(Record(1,2,6),m.record)
        assertEquals(3,m.record.ranked)
    }
    @Test fun printedRingsAndEdges() {
        val target=Plate(3,V(3.92f,-.52f,-7f),2)
        fun at(dx:Float,y:Float)=target.zoneAt(target.pos+V(dx/800f,(424-y)/800f,0f))?.points
        for((cy,step,values) in listOf(Triple(115f,19f,listOf(15,12,8,5,1)),Triple(479f,52f,listOf(10,6,4,2,1)))) {
            assertEquals(values.first(),at(0f,cy))
            repeat(4) { i ->
                val r=step*(i+1)
                assertEquals(values[i],at(r,cy))
                assertEquals(values[i],at(-r,cy))
                assertEquals(values[i],at(0f,cy-r))
                assertEquals(values[i],at(.6f*r,cy-.8f*r))
                assertEquals(values[i+1],at(r+.25f,cy))
            }
        }
        assertNull(at(120f,115f))
        assertNull(at(258f,479f))
        assertEquals(1,at(0f,230f))
    }
    @Test fun rankUsesUnroundedAccuracyAndRoundsHalfUp() {
        assertEquals(400,Record(80,100,500).ranked)
        assertEquals(0,Record(0,0).ranked)
        assertEquals(0,Record(0,8).ranked)
        assertEquals(8,Record(1,2,15).ranked)
        assertEquals(52,Record(9,11,63).ranked)
        assertEquals(8182,Record(9,11,63).basisPoints)
        assertEquals(333,Record(100,300,1000).ranked)
        assertEquals(9480,Record(632,632,9480).ranked)
    }
    @Test fun scoringAndReset() {
        val m=Match()
        m.arm(0L,Mode.DUAL,1,23L)
        m.tick(3000)
        val bins=listOf(232 to 479,180 to 479,135 to 479,70 to 479,0 to 479,
            70 to 115,45 to 115,25 to 115,0 to 115)
        bins.forEachIndexed { i,(dx,cy) ->
            val ray=Ray(V(0f,0f,0f),m.plates[1].pos+V(dx/800f,(424-cy)/800f,0f))
            assertEquals(Zone.entries[i],m.fire(3000L+i*100,i%2,ray)?.zone)
        }
        repeat(2){m.fire(4000L+it*100,1,Ray(V(0f,0f,0f),V(0f,1f,0f)))}
        assertArrayEquals(IntArray(9){1},m.histogram)
        assertEquals(Record(9,11,63,2),m.record)
        assertEquals(52,m.record.ranked)
        m.arm(35000L,Mode.SINGLE,0,3L)
        assertArrayEquals(IntArray(9),m.histogram)
        assertEquals(Record(0,0),m.record)
    }
    @Test fun onlyCuratedCallSigns() {
        val labels=(0 until CallSigns.COUNT).map(CallSigns::label)
        assertEquals(6400,labels.distinct().size)
        assertTrue(labels.all(CallSigns::allowed))
        assertEquals("疾风猎鹰00",labels.first())
        assertEquals("破晓微光99",labels.last())
        for (i in listOf(-1,6400,Int.MAX_VALUE)) {
            assertTrue(runCatching { CallSigns.label(i) }.isFailure)
        }
        for (name in listOf("","射手1234","任意名字01","疾风猎鹰0A","疾风猎鹰０１","疾风猎鹰00\n","疾风猎鹰001")) {
            assertFalse(CallSigns.allowed(name))
        }
    }

    @Test fun rerollAvoidsOriginalAndCyclesWithoutRepeats() {
        for (id in 0 until CallSigns.COUNT step 100) {
            val draw=CallSignDraw(id,kotlin.random.Random(id))
            repeat(2) {
                val unique=mutableSetOf<Int>()
                repeat(63) {
                    val prev=draw.candidate/100
                    assertNotEquals(id/100,prev)
                    assertTrue(unique.add(prev))
                    draw.reroll()
                    assertNotEquals(prev,draw.candidate/100)
                }
            }
        }
        for (b in NameAction.entries) {
            assertEquals(listOf(b),NameAction.entries.filter { it.contains(b.x+b.width/2f,348f) })
        }
        assertTrue(NameAction.entries.none { it.contains(480f,201f) })
    }

    @Test fun legacyScoresKeepStatsAndUseTheSameAliasAsTheServer() {
        val id=CallSigns.initial("FFFF0000")
        assertEquals(1535,id)
        assertEquals(id,CallSigns.initial("ffffAAAA"))
        val name=CallSigns.label(id)
        assertEquals("北极雪鸮35",name)
        val rows=CallSigns.migrateRows("旧昵称|333|8750;Someone|93|8182",id)
        assertEquals("$name|333|8750;$name|93|8182",rows)
        assertEquals("",CallSigns.migrateRows("",id))
    }
}
