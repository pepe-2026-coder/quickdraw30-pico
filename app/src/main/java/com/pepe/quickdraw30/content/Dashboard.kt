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
    val board: List<String> = emptyList(),
    val title: String = "",
    val best: Int = 0,
    val highlight: Boolean = false,
    val tag: String = "",
    val message: String = "",
    val network: String = "",
    val online: Boolean = false,
    val global: Boolean = false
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
        fun text(label:String, x:Int, y:Int, n:Int, c:Color=paper, bold:Boolean=false, center:Boolean=false) {
            paint.color=c.toArgb()
            paint.textSize=n*u
            paint.typeface=Typeface.create(if (bold) "sans-serif-condensed" else "sans-serif", if(bold) 1 else 0)
            paint.textAlign=if(center) Paint.Align.CENTER else Paint.Align.LEFT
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
        val result = s.phase==Phase.RESULT
        when(s.phase) {
            Phase.LIVE -> {
                val accent=if(s.tenths<=50) Color(0xffff472b) else fire
                box(56,160,848,168,base)
                box(56,160,10,168,accent)
                box(56,318,848,10,grid)
                box(56,318,848*s.tenths/300,10,accent)
                text("击倒",104,211,28,sky)
                text(s.score.hits.toString().padStart(2,'0'),104,292,82,if(s.highlight) pale else paper,true)
                text(String.format(java.util.Locale.US,"%02d.%d",s.tenths/10,s.tenths%10),465,281,106,accent,true,true)
                text(s.mode.title+"   /   ∞",715,219,33,paper,true)
                text("命中 "+s.score.accuracy+"%",715,278,30,sky)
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
                text(s.tag,737,43,21,pale,true)
                box(573,87,2,316,grid)
                if (!result) {
                    target(95,158,47,fire)
                    text("快枪",168,190,83,paper,true)
                    text("30",350,192,106,fire,true)
                    text("秒",473,190,62,paper,true)
                    text("四靶常驻    /    每靶 1 分    /    无限弹药",44,260,25,sky)
                } else {
                    text(s.tally.toString().padStart(2,'0'),48,208,132,fire,true)
                    text("击倒",233,206,30,paper,true)
                    text("命中率    "+s.score.accuracy+"%",339,147,26,paper,true)
                    text("开火        "+s.score.shots+" 次",339,196,25,sky)
                    text(if(s.highlight) "新纪录    /    本机最佳  "+s.best else "本机最佳    /    "+s.best+" 靶",47,264,26,pale,true)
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
                text(s.title,602,115,31,paper,true)
                text(if(s.global)"线上" else "本机",795,113,21,pale,true)
                text("TOP 5",857,113,21,fire,true)
                repeat(5) { i ->
                    val v=s.board.getOrNull(i)
                    val name=v?.substringBefore('|')
                    val mine=name!=null && s.global && s.tag.endsWith(name)
                    val y=163+i*49
                    box(602,y-32,317,44,if(mine)Color(0xff1a4846) else if(i==0) Color(0xff30251f) else Color(0xff121f28))
                    text("0"+(i+1),613,y,24,if(i==0) fire else sky,true)
                    text(name ?: "—",671,y,22,if(mine)pale else if(v!=null) paper else sky,mine)
                    if(v!=null) text(v.substringAfter('|')+" 靶",836,y,23,if(i==0)fire else paper,true)
                }
                val note=when {
                    s.network=="离线" -> "网络不可用，显示本机记录"
                    s.network=="未上传" -> "本局未上传，成绩已存本机"
                    s.network=="更新中" || s.network=="提交中" -> "正在同步线上排行榜…"
                    s.global -> if(s.board.any { s.tag.endsWith(it.substringBefore('|')) }) "绿色标记为你的最高成绩" else "按个人最佳击倒数排名"
                    result || s.online -> "线上暂无成绩，显示本机记录"
                    else -> "每种模式保留最佳五局"
                }
                text(note,606,399,20,sky)
                box(0,424,960,64,Color(0xff15242e))
                text(s.message.ifEmpty { "瞄准模式扣扳机  ·  单枪用开局手" },28,465,22,paper)
                text("A / X  换榜",469,465,21,sky,true)
                text(if(s.online) "握把键  关闭上传" else "握把键  开启匿名打榜",692,465,21,pale,true)
            }
        }
    }
}
