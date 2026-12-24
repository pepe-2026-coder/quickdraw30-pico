package com.pepe.quickdraw30.content

import kotlin.math.abs
import kotlin.random.Random

// Order is also the wire format of the nine-bin histogram in backend/rings.sql.
enum class Zone(val points: Int) {
    PLATE(1), BODY_OUTER(2), BODY_MIDDLE(4), BODY_INNER(6), BODY_CENTER(10),
    HEAD_OUTER(5), HEAD_MIDDLE(8), HEAD_INNER(12), HEAD_CENTER(15);
    val center get() = this==HEAD_CENTER || this==BODY_CENTER
}

data class V(val x: Float, val y: Float, val z: Float) {
    operator fun plus(b: V) = V(x+b.x, y+b.y, z+b.z)
    operator fun minus(b: V) = V(x-b.x, y-b.y, z-b.z)
    operator fun times(k: Float) = V(x*k, y*k, z*k)
}

// Coordinates are metres, relative to the centre of the shooter's view.
// The collision outline follows the steel plate, not its rectangular bounds.
data class Plate(val lane: Int, val pos: V, val tier: Int) {
    fun contains(v: V): Boolean {
        val x = abs(v.x-pos.x)
        val y = v.y-pos.y
        val width = when {
            y < -.50f || y > .53f -> 0f
            y < -.42f -> .24f + (y+.50f)
            y < .16f -> .32f
            y < .27f -> .32f - (y-.16f)*(.13f/.11f)
            y < .47f -> .125f
            else -> .125f - (y-.47f)
        }
        return x < width
    }

    // The front face in tools/models.py uses 800 pixels per metre. The
    // printed lines are part of the higher ring, including the bullseye.
    fun zoneAt(v: V): Zone? {
        if (!contains(v)) return null
        val x=(v.x-pos.x)*800f
        val y=424f-(v.y-pos.y)*800f
        val head=y<208f
        val dy=y-if(head) 115f else 479f
        val step=if(head) 19f else 52f
        val r2=x*x+dy*dy
        for (i in 1..4) {
            val r=step*i+.001f
            if(r2<=r*r) return Zone.entries[(if(head) 9 else 5)-i]
        }
        return Zone.PLATE
    }
}

class Deck(seed: Long) {
    private val rng = Random(seed)
    private val bags = Array(4) { mutableListOf<Pair<Int, Int>>() }
    private val last = arrayOfNulls<Pair<Int,Int>>(4)

    // Every six spawns in each lane have the same 3 distances × 2 heights.
    // The sign changes every hit so that the old laser position is off the new plate.
    private val sign = IntArray(4) { if (rng.nextBoolean()) 1 else -1 }
    fun next(lane: Int): Plate {
        val bag = bags[lane]
        if (bag.isEmpty()) {
            for (tier in 0..2) for (level in 0..1) bag += tier to level
            do { bag.shuffle(rng) } while (bag.last() == last[lane])
        }
        val pair = bag.removeAt(bag.lastIndex)
        last[lane] = pair
        sign[lane] *= -1
        val depth = 4.4f + 1.3f * pair.first
        val x = depth*((lane-1.5f)*.345f + sign[lane]*(.063f + .018f*rng.nextFloat()))
        val y = -.54f + pair.second*.54f + (rng.nextFloat()-.5f)*.18f
        return Plate(lane, V(x,y,-depth), pair.first)
    }
}

data class Ray(val start: V, val dir: V) {
    fun atZ(z: Float) = if (dir.z < -.001f && z < start.z) (z-start.z)/dir.z else Float.POSITIVE_INFINITY
    fun point(t: Float) = start + dir*t
}
data class Contact(val distance: Float, val plate: Plate?, val zone: Zone?=null)
enum class Phase { READY, COUNT, LIVE, RESULT }
enum class Mode(val title: String) { SINGLE("单枪"), DUAL("双枪") }
data class Record(val hits: Int, val shots: Int, val points:Int=0, val centers:Int=0, val explosions:Int=0) {
    // Multiply before dividing. Both client and SQL round the final product
    // once, without substituting the UI's rounded percentage.
    private fun weighted(n:Int)=if(shots==0) 0 else (n*hits+shots/2)/shots
    val accuracy get()=weighted(100)
    val basisPoints get()=weighted(10_000)
    val deduction get()=explosions*Match.COST
    val ranked get()=(weighted(points)-deduction).coerceAtLeast(0)
}

class Match {
    companion object {
        const val DURATION = 30_000L
        const val COOLDOWN = 95L
        const val TTL = 6000L
        const val WARNING = 2000L
        const val COST = 10
    }
    var phase = Phase.READY
        private set
    var mode = Mode.SINGLE
        private set
    var hand = 1
        private set
    private var deck = Deck(0)
    val plates = Array(4) { deck.next(it) }
    private val deadline=LongArray(4)
    var explosions=0
        private set
    private val lastShot = longArrayOf(-1000L,-1000L)
    var start = 0L
        private set
    var hits = 0
        private set
    var shots = 0
        private set
    private val counts=IntArray(Zone.entries.size)
    val histogram get()=counts.copyOf()
    var points=0
        private set
    val record get() = Record(hits,shots,points,counts[Zone.HEAD_CENTER.ordinal]+counts[Zone.BODY_CENTER.ordinal],explosions)

    fun ready() { phase = Phase.READY }
    fun arm(now: Long, newMode: Mode, mainHand: Int, seed: Long) {
        mode = newMode
        hand = mainHand
        phase = Phase.COUNT
        start = now + 3000
        deck = Deck(seed)
        for (i in plates.indices) plates[i] = deck.next(i)
        deadline.fill(start+TTL)
        explosions=0
        hits = 0
        shots = 0
        points=0
        counts.fill(0)
        lastShot.fill(start-COOLDOWN)
    }
    fun warningMs(lane:Int,now:Long):Long {
        if(phase!=Phase.LIVE || deadline[lane]>=start+DURATION) return 0L
        val left=deadline[lane]-now
        return if(left in 1L..WARNING) left else 0L
    }
    private fun replace(lane:Int,now:Long) {
        plates[lane]=deck.next(lane)
        deadline[lane]=now+TTL
    }
    fun tick(now: Long, expired:(Plate)->Unit={}) {
        if (phase == Phase.COUNT && now >= start) phase = Phase.LIVE
        if (phase != Phase.LIVE) return
        // The round is half-open. An expiry exactly on the final horn is free.
        val through=minOf(now,start+DURATION-1)
        for(i in plates.indices) while(deadline[i]<=through) {
            val old=plates[i]
            replace(i,deadline[i])
            explosions++
            expired(old)
        }
        if (now >= start+DURATION) phase = Phase.RESULT
    }
    fun trace(ray: Ray): Contact {
        fun edge(p: Float, d: Float, lo: Float, hi: Float) =
            if (d > .0001f) (hi-p)/d else if (d < -.0001f) (lo-p)/d else 100f
        var dist = minOf(edge(ray.start.x,ray.dir.x,-7f,7f),
            edge(ray.start.y,ray.dir.y,-1.65f,3.35f),edge(ray.start.z,ray.dir.z,-10f,3f))
        var best: Plate? = null
        for (plate in plates) {
            val t = ray.atZ(plate.pos.z)
            if (t < dist && plate.contains(ray.point(t))) {
                best = plate
                dist = t
            }
        }
        return Contact(dist.coerceAtLeast(.01f),best)
    }
    // Accept rising edges only. Trace again for hand #2, even in the same frame.
    fun fire(now: Long, side: Int, ray: Ray): Contact? {
        if (phase != Phase.LIVE || now !in start until start+DURATION) return null
        if (mode == Mode.SINGLE && side != hand || now-lastShot[side] < COOLDOWN) return null
        lastShot[side] = now
        shots++
        val contact = trace(ray)
        contact.plate?.let {
            val zone=checkNotNull(it.zoneAt(ray.point(contact.distance)))
            counts[zone.ordinal]++
            points+=zone.points
            replace(it.lane,now)
            hits++
            return contact.copy(zone=zone)
        }
        return contact
    }
}
