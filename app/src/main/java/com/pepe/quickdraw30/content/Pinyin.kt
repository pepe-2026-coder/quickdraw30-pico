package com.pepe.quickdraw30.content

import android.icu.text.Transliterator
import android.util.Log
import kotlin.concurrent.thread

// Build a local single-character lookup with the OS's ICU data. No keyboard
// permissions or network service. GB2312 ordering puts common characters first.
object Pinyin {
    @Volatile var lookup=emptyMap<String,String>()
        private set
    @Volatile var ready=false
        private set
    private var started=false
    @Synchronized fun start() {
        if(started)return
        started=true
        thread(name="Nicknames",isDaemon=true,priority=Thread.MIN_PRIORITY) {
            val groups=mutableMapOf<String,StringBuilder>()
            fun add(s:String,c:Char) {
                val group=groups.getOrPut(s){ StringBuilder() }
                if(c !in group) group.append(c)
            }
            mapOf("kuai" to "快","qiang" to "枪强","shou" to "手首守","shen" to "神深沈",
                "fei" to "飞非斐","long" to "龙隆","feng" to "风锋峰","xiao" to "小笑晓肖",
                "le" to "乐","yue" to "月岳乐","zhong" to "中钟重","chong" to "冲重",
                "chang" to "长常","zhang" to "张章长","lv" to "吕旅绿","nv" to "女",
                "dan" to "丹单弹","shan" to "山闪单","wang" to "王望网","yi" to "一翼易毅"
            ).forEach { (s,chars) -> chars.forEach { add(s,it) } }
            try {
                val romanize=Transliterator.getInstance("Han-Latin; Latin-ASCII; Lower()")
                val gb=charset("GB2312")
                val letters=buildSet {
                    for(a in 0xb0..0xf7) {
                        val row=ByteArray(188){ if(it%2==0)a.toByte() else (0xa1+it/2).toByte() }
                        for (c in String(row,gb)) if(c in '一'..'鿿') add(c)
                    }
                    addAll('一'..'鿿')
                }
                val syllable=Regex("[a-z]{1,6}")
                letters.chunked(256).forEach { chunk ->
                    val parts=romanize.transliterate(chunk.joinToString("|")).split('|')
                    chunk.forEachIndexed { i,c ->
                        val s=parts.getOrNull(i)?.trim() ?: return@forEachIndexed
                        if(syllable.matches(s)) add(s,c)
                    }
                }
            } catch(e:Exception) { Log.w("Range30","Limited input dictionary",e) }
            lookup=groups.mapValues { it.value.toString() }
            ready=true
            Log.i("Range30","Pinyin syllables "+lookup.size)
        }
    }
}
