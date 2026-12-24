package com.pepe.quickdraw30.content

private val legalName=Regex("[A-Za-z0-9一-鿿_-]{1,8}")
fun validName(value:String)=legalName.matches(value)

data class NameKey(val x:Int,val y:Int,val width:Int,val label:String) {
    fun contains(px:Float,py:Float)=label.isNotEmpty() && px>=x && px<x+width && py>=y && py<y+56
}

// Layout and ray tests share the same key rectangles in dashboard pixels.
data class NameEntry(
    val value:String,
    val selected:Boolean=true,
    val chinese:Boolean=true,
    val upper:Boolean=true,
    val spelling:String="",
    val page:Int=0,
    val error:String=""
) {
    private fun append(c:String): NameEntry {
        val next=(if(selected) "" else value)+c
        return if(validName(next)) copy(value=next,selected=false,spelling="",page=0,error="")
            else copy(error="最多 8 个字")
    }
    fun keys(dict:Map<String,String>):List<NameKey> {
        val choices=dict[spelling].orEmpty()
        val letters=if(chinese || !upper) "qwertyuiopasdfghjkl_zxcvbnm-" else "QWERTYUIOPASDFGHJKL_ZXCVBNM-"
        return buildList {
            fun key(i:Int,label:String) { add(NameKey(23+i%10*92,88+i/10*63,85,label)) }
            for(i in 0..9) key(i,when {
                spelling.isEmpty() -> "1234567890"[i].toString()
                i==0 -> if(page>0) "上页" else ""
                i==9 -> if((page+1)*8<choices.length) "下页" else ""
                else -> choices.getOrNull(page*8+i-1)?.toString().orEmpty()
            })
            letters.forEachIndexed { i,c -> key(i+10,c.toString()) }
            key(38,if(chinese)"ABC" else if(upper)"abc" else "ABC")
            key(39,"退格")
            listOf(if(chinese)"切到英文" else "切到中文","随机","清空","取消","保存").forEachIndexed { i,label ->
                add(NameKey(23+i*184,348,177,label))
            }
        }
    }
    fun press(key:NameKey):NameEntry {
        val k=key.label
        return when(k) {
            "" -> this
            "上页" -> copy(page=maxOf(0,page-1),error="")
            "下页" -> copy(page=page+1,error="")
            "清空" -> NameEntry("",selected=false,chinese=chinese,upper=upper)
            "随机" -> {
                val a=listOf("疾风","极光","苍穹","赤焰","霜刃","闪电","长空","逐日").random()
                val b=listOf("猎鹰","夜枭","白狼","飞狐","银翼","雨燕","山猫","游侠").random()
                copy(value=a+b+(10..99).random(),selected=true,spelling="",page=0,error="")
            }
            "退格" -> if(spelling.isNotEmpty()) copy(spelling=spelling.dropLast(1),page=0,error="")
                else copy(value=if(selected) "" else value.dropLast(1),selected=false,error="")
            "ABC","abc" -> copy(chinese=false,upper=k=="ABC",spelling="",page=0,error="")
            "切到英文","切到中文" -> copy(chinese=!chinese,spelling="",page=0,error="")
            "保存","取消" -> this
            else -> when {
                chinese && k.length==1 && k.first() in 'a'..'z' ->
                    copy(spelling=(spelling+k).take(6),page=0,error="")
                k=="-" && spelling.isNotEmpty() -> copy(error="请先选字")
                k=="_" && spelling.isNotEmpty() -> copy(error="请先选字")
                else -> append(k)
            }
        }
    }
    fun validate()=when {
        spelling.isNotEmpty() -> "请先选字或退格"
        !validName(value) -> "请输入用户名"
        else -> ""
    }
}
