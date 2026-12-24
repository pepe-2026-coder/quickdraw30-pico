package com.pepe.quickdraw30.content

import android.content.Context
import android.util.Log
import com.pepe.quickdraw30.BuildConfig
import com.pepe.quickdraw30.R
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection
import java.util.concurrent.atomic.AtomicReferenceArray

data class Entry(val name:String, val points:Int, val accuracy:Int, val mine:Boolean=false)
data class Standing(val entries: List<Entry> = emptyList(), val note: String = "")

class Scores(ctx: Context) {
    private val store=ctx.getSharedPreferences("range",Context.MODE_PRIVATE)
    private val key=store.getString("id",null) ?: UUID.randomUUID().toString().also {
        store.edit().putString("id",it).apply()
    }
    private val endpoint=ctx.getString(R.string.api_base)
    private val pub=ctx.getString(R.string.publishable)
    private val work=Executors.newSingleThreadExecutor()
    private var ticket:String?=null
    private var ticketRound=0L
    private var round=0L
    private val tag=key.take(8).uppercase()
    var username=store.getString("username",null)?.takeIf(::validName) ?: ("射手"+tag.take(4))
        private set
    // A previous opt-in to anonymous scores doesn't publish the new nickname.
    var online=store.getBoolean("rings.online",false) && !BuildConfig.SHOWCASE
        private set
    private val global=AtomicReferenceArray(Array(2) { Standing() })
    private val pending=BooleanArray(2)
    private fun localKey(m:Mode)="rank."+m.name
    fun rows(m:Mode)=store.getString(localKey(m),"").orEmpty().split(";").mapNotNull {
        val parts=it.split('|')
        if(parts.size!=3)return@mapNotNull null
        Entry(parts[0],parts[1].toIntOrNull() ?: return@mapNotNull null,
            parts[2].toIntOrNull() ?: return@mapNotNull null)
    }
    fun best(m:Mode)=rows(m).firstOrNull()?.points ?: 0
    fun standings(m:Mode)=global.get(m.ordinal)
    fun toggle(m:Mode) {
        if(BuildConfig.SHOWCASE)return
        online=!online
        store.edit().putBoolean("rings.online",online).apply()
        if(online) syncName(m)
    }
    fun rename(value:String,m:Mode) {
        require(validName(value))
        username=value
        if(BuildConfig.SHOWCASE)return
        store.edit().putString("username",value).apply()
        if(online)syncName(m)
    }
    private fun syncName(m:Mode) {
        val name=username
        global.set(m.ordinal,Standing(note="更新中"))
        work.execute {
            val board=try {
                check(rpc("ring_name",JSONObject().put("who",key).put("nickname",name)).trim()=="true")
                Standing(fetch(m))
            } catch (_:Exception) { Standing(note="未同步") }
            global.set(m.ordinal,board)
        }
    }
    private fun rpc(name:String,body:JSONObject):String {
        val http=URL(endpoint+"range_"+name).openConnection() as HttpsURLConnection
        return try {
            http.connectTimeout=3000
            http.readTimeout=4000
            http.instanceFollowRedirects=false
            http.requestMethod="POST"
            http.setRequestProperty("Content-Type","application/json")
            http.setRequestProperty("apikey",pub)
            http.doOutput=true
            http.outputStream.use { it.write(body.toString().toByteArray()) }
            check(http.responseCode in 200..299)
            http.inputStream.bufferedReader().use { it.readText() }
        } finally { http.disconnect() }
    }
    private fun fetch(m: Mode):List<Entry> {
        val json=JSONArray(rpc("rank_top", JSONObject().put("kind",m.ordinal)))
        val rows=List(minOf(5,json.length())) { i ->
            val row=json.getJSONObject(i)
            Entry(row.getString("nickname").take(8),row.getInt("points"),row.getInt("accuracy"),row.getString("tag")==tag)
        }
        Log.i("Range30","Leaderboard loaded: "+m)
        return rows
    }
    // The public read endpoint receives only a mode, even after a local-only round.
    fun read(m:Mode, result:Boolean=false) {
        if(!online && !result)return
        val i=m.ordinal
        synchronized(pending) {
            if(pending[i]) return
            pending[i]=true
        }
        global.set(i,Standing(note="更新中"))
        work.execute {
            val next=try { Standing(fetch(m)) } catch (_: Exception) { Standing(note="离线") }
            global.set(i,next)
            synchronized(pending) { pending[i]=false }
        }
    }
    fun begin(m:Mode) {
        val current=++round
        if(!online)return
        work.execute {
            ticketRound=current
            ticket=try {
                val result=rpc("open",JSONObject().put("who",key).put("kind",m.ordinal))
                UUID.fromString(result.trim().trim('"')).toString()
            } catch (_: Exception) { null }
        }
    }
    fun save(m:Mode,r:Record,tally:IntArray) {
        val name=username
        val entries=(rows(m)+Entry(name,r.ranked,r.basisPoints))
            .sortedWith(compareByDescending<Entry>{ it.points }.thenByDescending { it.accuracy }).take(5)
        store.edit().putString(localKey(m),entries.joinToString(";") { it.name+"|"+it.points+"|"+it.accuracy }).apply()
        if(!online) { read(m,true); return }
        global.set(m.ordinal,Standing(note="提交中"))
        val current=round
        work.execute {
            val posted=try {
                check(ticketRound==current && ticket!=null)
                val payload=JSONObject().put("who",key).put("kind",m.ordinal).put("ticket",ticket)
                    .put("nickname",name).put("tally",JSONArray((tally+r.explosions).toList())).put("fired",r.shots)
                rpc("ring_finish",payload).trim()=="true"
            } catch (_: Exception) { false }
            val next=try {
                Standing(fetch(m),if(posted) "" else "未上传")
            } catch (_:Exception) { Standing(note=if(posted)"离线" else "未上传") }
            global.set(m.ordinal,next)
        }
    }
    fun close()=work.shutdown()
}
