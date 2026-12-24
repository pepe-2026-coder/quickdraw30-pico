package com.pepe.quickdraw30.content

import kotlin.random.Random

object CallSigns {
    // Persisted IDs are shared with backend/rings.sql. Never reorder the list.
    private val names = listOf(
        "疾风猎鹰", "极光白狼", "星海飞鱼", "雪原银狐", "长空雨燕", "松林黑熊", "远山云豹", "深海蓝鲸",
        "赤焰火狐", "晨曦云雀", "雷霆雄狮", "月影山猫", "青松白鹤", "流星飞马", "碧空海燕", "北极雪鸮",
        "暗夜猎隼", "晴空飞鹰", "林间小鹿", "银翼猎豹", "逐日金雕", "暮色夜鹰", "星河飞龙", "云端天马",
        "山谷岩羊", "风暴海豚", "雪山白虎", "海岛白鸥", "霜林白兔", "苍穹游隼", "晨雾灰狼", "冰川企鹅",
        "晚霞朱鹮", "天际飞鹤", "风林赤狐", "落日金乌", "云岭山鹰", "浪花海狮", "绿野松鼠", "竹林熊猫",
        "星辰白马", "长风猎犬", "极地白熊", "蓝天雨燕", "丛林黑豹", "金色狮鹫", "碧海白帆", "星空灯塔",
        "北辰流光", "长夜星火", "赤色彗星", "雪域晨星", "荒原疾风", "云海飞舟", "晴天霹雳", "远航星舰",
        "云霄飞翼", "山间清泉", "银色闪电", "晨光飞羽", "苍山飞雪", "月下流星", "银河信使", "破晓微光"
    )
    const val COUNT = 6400
    fun label(id: Int): String {
        require(id in 0 until COUNT)
        return names[id/100] + (id%100).toString().padStart(2,'0')
    }
    // The installation UUID is random. Its public prefix is also known to
    // the server, so both can migrate old names identically while offline.
    fun initial(tag: String) = tag.take(4).toInt(16) % COUNT

    fun allowed(value: String) = value.length == 6 &&
        value[4] in '0'..'9' && value[5] in '0'..'9' && value.take(4) in names

    fun migrateRows(rows: String, id: Int) = rows.split(';').mapNotNull { row ->
        val fields = row.split('|')
        if (fields.size != 3) null else label(id) + "|" + fields[1] + "|" + fields[2]
    }.joinToString(";")
}

// Each pass over the deck shows every other base name once, in random order.
class CallSignDraw(private val current: Int, private val rng: Random = Random.Default) {
    private val deck = mutableListOf<Int>()
    var candidate = current
        private set
    init { reroll() }

    fun reroll() {
        if (deck.isEmpty()) {
            deck.addAll((0 until CallSigns.COUNT/100).filter { it != current/100 })
            deck.shuffle(rng)
            if (deck.last() == candidate/100) {
                deck.add(0, deck.removeAt(deck.lastIndex))
            }
        }
        candidate = deck.removeAt(deck.lastIndex)*100 + rng.nextInt(100)
    }
}

enum class NameAction(val x: Int, val width: Int, val label: String) {
    CANCEL(52, 236, "取消"), REROLL(310, 340, "换一个"), SAVE(672, 236, "保存");

    fun contains(px: Float, py: Float) = px >= x && px < x+width && py >= 302 && py < 394
}
