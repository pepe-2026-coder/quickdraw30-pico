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
    @Volatile private var single=emptyList<String>()
    @Volatile private var dual=emptyList<String>()
    @Volatile var status=""
        private set
    private fun local(m: Mode)=store.getString(m.name,"").orEmpty().split(";").filter { it.contains('|') }
    fun best(m: Mode)=local(m).firstOrNull()?.substringAfter('|')?.toIntOrNull() ?: 0
    fun rows(m:Mode)=if(online) { if(m==Mode.SINGLE) single else dual } else local(m)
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
    private fun fetch(m: Mode) {
        val json=JSONArray(rpc("top", JSONObject().put("kind",m.ordinal)))
        val rows=List(minOf(5,json.length())) { i ->
            val row=json.getJSONObject(i)
            row.getString("tag").take(8)+"|"+row.getInt("hits")
        }
        if(m==Mode.SINGLE)single=rows else dual=rows
        Log.i("Range30","Leaderboard loaded: "+m)
    }
    fun read(m:Mode) {
        if(!online)return
        status="更新中"
        work.execute {
            status=try { fetch(m); "" } catch (_: Exception) { "网络不可用" }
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
        if(!online)return
        status="正在提交"
        val current=round
        work.execute {
            val posted=try {
                check(ticketRound==current && ticket!=null)
                val payload=JSONObject().put("who",key).put("kind",m.ordinal).put("ticket",ticket)
                    .put("points",r.hits).put("fired",r.shots)
                rpc("finish",payload).trim()=="true"
            } catch (_: Exception) { false }
            val updated=try { fetch(m); true } catch (_: Exception) { false }
            status=when {
                !posted -> "仅存本机"
                !updated -> "刷新失败"
                else -> ""
            }
        }
    }
    fun close()=work.shutdown()
}
