package com.pepe.quickdraw30.content

import androidx.compose.runtime.Composable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.*

data class Display(
    val phase: Phase = Phase.READY,
    val mode: Mode = Mode.SINGLE,
    val score: Record = Record(0,0),
    val tenths: Int = 300,
    val hover: Int = -1,
    val tally: Int = 0,
    val page: Int = 0,
    val board: List<Entry> = emptyList(),
    val title: String = "",
    val best: Int = 0,
    val highlight: Boolean = false,
    val tag: String = "",
    val message: String = "",
    val network: String = "",
    val online: Boolean = false,
    val global: Boolean = false,
    val editing:NameEntry?=null,
    val keys:List<NameKey> = emptyList()
)
private val fire = Color(0xffff682d)
private val paper = Color(0xfff3f2e8)
private val sky = Color(0xff9db3bc)
private val base = Color(0xff0a131b)
private val pale = Color(0xff79e9d3)
private val grid = Color(0xff293a44)

// Render to one world-space instrument at fixed physical size for both eyes.
@Composable
fun Dashboard(s: Display) {
    Canvas(Modifier.size(960.dp,488.dp)) {
        val ctx = drawContext.canvas.nativeCanvas
        val u = size.width / 960f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun box(x: Int,y: Int,w: Int,h: Int,c: Color) =
            drawRect(c,Offset(x*u,y*u),Size(w*u,h*u))
        fun text(label:String, x:Int, y:Int, n:Int, c:Color=paper, bold:Boolean=false, center:Boolean=false,limit:Int=0) {
            paint.color=c.toArgb()
            paint.textSize=n*u
            paint.typeface=Typeface.create(if (bold) "sans-serif-condensed" else "sans-serif", if(bold) 1 else 0)
            paint.textAlign=if(center) Paint.Align.CENTER else Paint.Align.LEFT
            if(limit>0) {
                val width=paint.measureText(label)
                if(width>limit*u)paint.textSize*=limit*u/width
            }
            ctx.drawText(label,x*u,y*u,paint)
        }
        fun stripes(x:Int,y:Int,n:Int,c:Color) {
            repeat(n) {
                val a=(x+it*14)*u
                drawLine(c,Offset(a,(y+19)*u),Offset(a+9*u,y*u),6*u)
            }
        }
        fun target(x:Int,y:Int,r:Int,c:Color){
            val p=Offset(x*u,y*u)
            for (i in 1..3) drawCircle(c,r*u*i/3,p,style=Stroke(2*u))
            drawCircle(c,4*u,p)
            for (i in 0..3) {
                val a=i*PI/2
                val dir=Offset(cos(a).toFloat(),sin(a).toFloat())
                drawLine(c,p+dir*(u*(r-7)),p+dir*(u*(r+8)),3*u)
            }
        }
        val e=s.editing
        if(e!=null) {
            box(0,0,960,488,base)
            box(0,0,960,6,fire)
            text("设置用户名",25,56,31,paper,true)
            box(216,18,310,56,if(e.selected)Color(0xff224b50) else grid)
            text(e.value.ifEmpty { "输入名字" },230,56,30,if(e.value.isEmpty())sky else pale,true,limit=224)
            text(e.value.length.toString()+"/8",475,54,20,sky)
            val info=when {
                e.error.isNotEmpty() -> e.error
                e.spelling.isNotEmpty() -> e.spelling+"    "+when {
                    !Pinyin.ready -> "加载字库…"
                    s.keys[1].label.isEmpty() -> "请拼完整音节"
                    else -> "选字  "+(e.page+1)
                }
                e.chinese -> "中文拼音   /   逐字选择"
                else -> "英文与数字"
            }
            text(info,554,55,25,if(e.error.isEmpty())paper else fire,true,limit=375)
            s.keys.forEachIndexed { i,k ->
                val hot=s.hover==i && k.label.isNotEmpty()
                val action=i>=38 || (i in 0..9 && e.spelling.isNotEmpty())
                val bg=when {
                    hot->paper
                    i==44->fire
                    k.label.isEmpty()->Color(0xff101c25)
                    action->Color(0xff25424c)
                    else->grid
                }
                box(k.x,k.y,k.width,56,bg)
                text(k.label,k.x+k.width/2,k.y+38,if(k.label.length>1)23 else 30,
                    if(hot || i==44) base else if(action)pale else paper,true,true)
            }
            text("激光点选，扣扳机输入   ·   支持 1 至 8 个汉字、字母、数字、- 和 _",26,442,20,sky)
            text(if(s.online)"保存后，用户名将在排行榜公开显示" else "保存在本机，开启打榜后用户名会公开",26,473,20,pale)
            return@Canvas
        }
        val result = s.phase==Phase.RESULT
        when(s.phase) {
            Phase.LIVE -> {
                val accent=if(s.tenths<=50) Color(0xffff472b) else fire
                box(56,160,848,168,base)
                box(56,160,10,168,accent)
                box(56,318,848,10,grid)
                box(56,318,848*s.tenths/300,10,accent)
                text("排名分",94,211,27,sky)
                text(s.score.ranked.toString().padStart(2,'0'),94,292,77,if(s.highlight) pale else paper,true,limit=205)
                text(String.format(java.util.Locale.US,"%02d.%d",s.tenths/10,s.tenths%10),465,281,106,accent,true,true)
                text("环分  "+s.score.points,674,206,29,paper,true)
                text("命中率 "+s.score.accuracy+"%",674,252,26,sky)
                text("爆靶  −"+s.score.deduction,674,297,26,if(s.score.explosions>0)Color(0xffff5945) else sky,true)
            }
            Phase.COUNT -> {
                drawCircle(base,139*u,Offset(480*u,244*u))
                drawArc(fire,-90f,360f*((s.tenths-1)%10+1)/10,false,Offset(348*u,112*u),Size(264*u,264*u),style=Stroke(8*u))
                text(((s.tenths+9)/10).toString(),480,278,142,paper,true,true)
                text(s.mode.title+"  /  准备",480,330,23,sky,true,true)
            }
            else -> {
                box(0,0,960,488,base)
                box(0,0,960,6,fire)
                box(0,6,960,54,Color(0xff162630))
                stripes(26,24,3,fire)
                text("RANGE    /    030",86,43,24,paper,true)
                text(if(result) "训练结束     /     "+s.mode.title else "限时训练     /     固定人形靶",311,43,22,sky)
                val editHot=s.hover==2
                box(630,11,315,45,if(editHot) paper else Color(0xff24414b))
                text(s.tag,649,42,22,if(editHot)base else pale,true,limit=182)
                text("改名  ›",852,42,22,if(editHot)base else paper,true)
                box(556,80,2,328,grid)
                if (!result) {
                    target(85,127,38,fire)
                    text("快枪",151,153,66,paper,true)
                    text("30",310,155,85,fire,true)
                    text("秒",415,153,57,paper,true)
                    text("头靶  5 / 8 / 12 / 15",41,192,23,Color(0xffffcc62),true)
                    text("躯干  2 / 4 / 6 / 10",298,192,23,fire,true)
                    text("从外到内  ·  环外 1 分  ·  弹药无限",42,224,21,sky)
                    text("4 秒亮红灯，6 秒爆靶，每靶扣 10 分",42,256,22,Color(0xffff7764),true)
                    text("排名分  =  环分 × 命中率 − 爆靶扣分",42,287,22,pale,true)
                } else {
                    text("排名分",43,109,24,paper,true)
                    text(s.tally.toString(),38,211,119,fire,true,limit=230)
                    text("击倒 / 开火    "+s.score.hits+" / "+s.score.shots,292,112,23,paper,true,limit=238)
                    text("靶心   "+s.score.centers+" 次",292,157,23,sky)
                    text("本机最佳   "+s.best,292,203,23,pale,true)
                    val acc=String.format(java.util.Locale.US,"%.2f%%",s.score.basisPoints/100f)
                    text("环分 "+s.score.points+"  ×  命中率 "+acc,43,253,23,paper,true)
                    text("爆靶 "+s.score.explosions+" 次    扣 "+s.score.deduction+" 分",43,287,22,if(s.score.explosions>0)Color(0xffff7764) else sky,true)
                    if(s.highlight) text("新纪录",433,266,24,fire,true)
                }
                repeat(2) { i ->
                    val x=42+252*i
                    val hot=s.hover==i
                    val fill=if(hot) paper else if(i==0) fire else grid
                    val ink=if(hot || i==0) base else paper
                    box(x,305,231,91,fill)
                    text(if(i==0) "单枪" else "双枪",x+26,363,36,ink,true)
                    text(if(i==0) "×1" else "×2",x+151,362,35,ink,true)
                    if(hot)box(x,390,231,6,fire)
                }
                text(s.title,580,103,28,paper,true)
                text(if(s.global)"线上" else "本机",797,101,21,pale,true)
                text("TOP 5",861,101,21,fire,true)
                text("名次      用户名",583,135,18,sky)
                text("命中率",775,135,18,sky)
                text("排名分",864,135,18,sky)
                repeat(5) { i ->
                    val v=s.board.getOrNull(i)
                    val mine=v?.mine==true
                    val y=174+i*44
                    box(579,y-29,356,40,if(mine)Color(0xff1a4846) else if(i==0) Color(0xff30251f) else Color(0xff121f28))
                    text("0"+(i+1),589,y,22,if(i==0) fire else sky,true)
                    text(v?.name ?: "—",632,y,22,if(mine)pale else if(v!=null) paper else sky,mine,limit=133)
                    if(v!=null) {
                        text(((v.accuracy+50)/100).toString()+"%",803,y,21,sky,true,true)
                        text(v.points.toString(),891,y,25,if(i==0)fire else paper,true,true)
                    }
                }
                val note=when {
                    s.network=="离线" -> "网络不可用，显示本机记录"
                    s.network=="未上传" -> "本局未上传，成绩已存本机"
                    s.network=="更新中" || s.network=="提交中" -> "正在同步线上排行榜…"
                    s.network=="未同步" -> "本机已保存，名字暂未同步"
                    s.global -> if(s.board.any { it.mine }) "绿色标记为你的最高成绩" else "排名分相同，命中率高者优先"
                    result || s.online -> "线上暂无成绩，显示本机记录"
                    else -> "每种模式保留最佳五局"
                }
                text(note,582,400,20,sky)
                box(0,424,960,64,Color(0xff15242e))
                text(s.message.ifEmpty { "瞄准模式扣扳机  ·  单枪用开局手" },28,465,22,paper)
                text("A / X  换榜",469,465,21,sky,true)
                text(if(s.online) "握把键  关闭上传" else "握把键  公开名字打榜",669,465,21,pale,true)
            }
        }
    }
}
