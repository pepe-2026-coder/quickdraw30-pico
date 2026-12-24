package com.pepe.quickdraw30.content

import kotlin.math.abs
import kotlin.random.Random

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
            y < .27f -> .32f - (y-.16f)*1.18f
            y < .47f -> .125f
            else -> .125f - (y-.47f)
        }
        return x < width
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
data class Contact(val distance: Float, val plate: Plate?)
enum class Phase { READY, COUNT, LIVE, RESULT }
enum class Mode(val title: String) { SINGLE("单枪"), DUAL("双枪") }
data class Record(val hits: Int, val shots: Int) {
    val accuracy get() = if (shots == 0) 0 else (100f*hits/shots + .5f).toInt()
}

class Match {
    companion object { const val DURATION = 30_000L; const val COOLDOWN = 95L }
    var phase = Phase.READY
        private set
    var mode = Mode.SINGLE
        private set
    var hand = 1
        private set
    private var deck = Deck(0)
    val plates = Array(4) { deck.next(it) }
    private val lastShot = longArrayOf(-1000L,-1000L)
    var start = 0L
        private set
    var hits = 0
        private set
    var shots = 0
        private set
    val record get() = Record(hits,shots)

    fun ready() { phase = Phase.READY }
    fun arm(now: Long, newMode: Mode, mainHand: Int, seed: Long) {
        mode = newMode
        hand = mainHand
        phase = Phase.COUNT
        start = now + 3000
        deck = Deck(seed)
        for (i in plates.indices) plates[i] = deck.next(i)
        hits = 0
        shots = 0
        lastShot.fill(start-COOLDOWN)
    }
    fun tick(now: Long) {
        if (phase == Phase.COUNT && now >= start) phase = Phase.LIVE
        if (phase == Phase.LIVE && now >= start+DURATION) phase = Phase.RESULT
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
            plates[it.lane] = deck.next(it.lane)
            hits++
        }
        return contact
    }
}
