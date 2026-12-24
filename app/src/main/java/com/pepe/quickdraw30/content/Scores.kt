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

data class Standing(val entries: List<String> = emptyList(), val note: String = "")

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
    val tag="射手 "+key.take(8).uppercase()
    var online=store.getBoolean("online",false) && !BuildConfig.SHOWCASE
        private set
    private val global=AtomicReferenceArray(Array(2) { Standing() })
    private val pending=BooleanArray(2)
    private fun local(m: Mode)=store.getString(m.name,"").orEmpty().split(";").filter { it.contains('|') }
    fun best(m: Mode)=local(m).firstOrNull()?.substringAfter('|')?.toIntOrNull() ?: 0
    fun rows(m:Mode)=local(m)
    fun standings(m:Mode)=global.get(m.ordinal)
    fun toggle(m:Mode) {
        if(BuildConfig.SHOWCASE)return
        online=!online
        store.edit().putBoolean("online",online).apply()
        if(online) read(m)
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
    private fun fetch(m: Mode):List<String> {
        val json=JSONArray(rpc("top", JSONObject().put("kind",m.ordinal)))
        val rows=List(minOf(5,json.length())) { i ->
            val row=json.getJSONObject(i)
            row.getString("tag").take(8)+"|"+row.getInt("hits")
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
    fun save(m:Mode,r:Record) {
        val entries=(local(m)+("命中 "+r.accuracy+"%|"+r.hits)).sortedByDescending { it.substringAfter('|').toInt() }.take(5)
        store.edit().putString(m.name,entries.joinToString(";")).apply()
        if(!online) { read(m,true); return }
        global.set(m.ordinal,Standing(note="提交中"))
        val current=round
        work.execute {
            val posted=try {
                check(ticketRound==current && ticket!=null)
                val payload=JSONObject().put("who",key).put("kind",m.ordinal).put("ticket",ticket)
                    .put("points",r.hits).put("fired",r.shots)
                rpc("finish",payload).trim()=="true"
            } catch (_: Exception) { false }
            val next=try {
                Standing(fetch(m),if(posted) "" else "未上传")
            } catch (_:Exception) { Standing(note=if(posted)"离线" else "未上传") }
            global.set(m.ordinal,next)
        }
    }
    fun close()=work.shutdown()
}
