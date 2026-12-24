package com.pepe.quickdraw30.content

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.pepe.quickdraw30.BuildConfig
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.controller.*
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.platform.*
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import kotlinx.coroutines.isActive
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.*

private fun V.vec()=Vector3(x,y,z)
private fun Vector3.v()=V(x,y,z)
private fun Quat.turn(v:V)=rotateVector(v.vec()).v()
private fun pitch(rad:Float)=Quat(Vector3(1f,0f,0f),rad)
private val Entity.tr get()=checkNotNull(components[TransformComponent::class.java])
private fun Entity.place(p:V,q:Quat?=null,s:Float?=null) {
    tr.apply {
        setPosition(p.vec())
        if(q!=null) setQuaternion(q)
        if(s!=null) setScaleVector(Vector3(s,s,s))
    }
}
private fun Entity.show(visible:Boolean) { if(selfEnabled!=visible) enabled=visible }
private val zero=V(0f,0f,0f)
private val front=V(0f,0f,-1f)
private val panelPos=V(0f,.015f,-2.55f)
private const val PANEL=1.96f
private const val REPORT_SCALE=1.23f
private val Zone.assetName get()=if(points==1) "reward" else "reward"+points

@Composable
fun HomeStage() {
    val arms=LocalStageUpperLimbRenderModelManager.current
    LaunchedEffect(arms) {
        val result=arms.setUpperLimbRenderMode(UpperLimbRenderMode.Hidden)
        Log.i("Range30","Upper limbs hidden: "+result)
    }
    val context=LocalContext.current.applicationContext
    val haptic=LocalHandControllerHaptic.current
    val units=LocalPhysicalLengthConverter.current
    val screenScale=PANEL/units.dpToLength(960.dp,LengthUnit.Meters)
    val range=remember { Range(Feedback(context), Scores(context), haptic, screenScale) }
    DisposableEffect(range) {
        onDispose { range.close() }
    }
    SpatialView(modifier=Modifier.size(1.dp), attachments={
        AttachmentPanel("screen") { Dashboard(range.display) }
    }) { content, attachments ->
        content.addEntity(range.stage)
        range.load(checkNotNull(attachments.entity("screen")))
        while (kotlin.coroutines.coroutineContext.isActive) {
            withFrameNanos { range.frame(SystemClock.elapsedRealtime()) }
        }
    }
}

private data class Pose(val p:V,val q:Quat)
private class Weapon(parent:Entity,side:Int,model:(String)->Entity) {
    val pivot=Entity().also { parent.addChild(it) }
    val slide=model("slide")
    val flash=model("flare")
    val smoke=model("smoke")
    val laser=model(if(side==0)"blue" else "red")
    val dot=model(if(side==0)"bluedot" else "reddot")
    var fired=-5000L
    var ray=Ray(zero,front)
    var rot=Quat.identity()
    var origin=zero
    var echoAt=0L
    var echoCenter=false
    init {
        listOf(model("frame"),slide,flash,smoke,laser,dot).forEach { pivot.addChild(it) }
    }
    fun aim(now:Long,pose:Pose) {
        val t=(now-fired)*.001f
        val kick=if(t<.17f) sin(min(1f,t/.024f)*1.571f)*exp(-max(0f,t-.024f)*25f) else 0f
        rot=pose.q*pitch(.122f*kick)
        origin=pose.p+rot.turn(V(0f,0f,.023f*kick))
        pivot.place(origin,rot)
        val travel=max(0f,1f-abs(t-.034f)/.034f)
        slide.place(V(0f,0f,.028f*travel))
        flash.show(t<.047f)
        if(t<.047f) flash.place(V(0f,.063f,-.151f),Quat(Vector3(0f,0f,1f),t*49),1.28f-t*18)
        smoke.show(t<.34f)
        if(t<.34f)smoke.place(V(-.08f*t,.066f+t*.45f,-.16f-t*.4f),null,.4f+1.8f*t)
        ray=Ray(origin+rot.turn(V(0f,.017f,-.124f)),rot.turn(front))
    }
    fun beam(distance:Float,precise:Boolean) {
        laser.tr.setPosition(Vector3(0f,.017f,-.124f)).setScaleVector(Vector3(1f,1f,distance))
        val radius=if(precise) (distance*.083f).coerceIn(.35f,.59f) else (distance*.19f).coerceIn(.34f,1.35f)
        dot.place(V(0f,.017f,-.124f-distance+.012f),null,radius)
    }
}

private class Debris(item:(String)->Entity) {
    private val old=item("fallen")
    private val sparks=item("sparks")
    private val brass=item("case")
    private val white=item("white")
    private val rewards=Zone.entries.map { item(it.assetName).apply { enabled=false } }
    private var plus=rewards.first()
    private val marker=item("marker")
    var at=-5000L
    var plate:Plate?=null
    var impact=zero
    var origin=zero
    var speed=zero
    init { listOf(old,sparks,brass,white,plus,marker).forEach { it.enabled=false } }
    fun start(now:Long,side:Int,w:Weapon,c:Contact) {
        at=now
        plate=c.plate
        plus.show(false)
        c.zone?.let { plus=rewards[it.ordinal] }
        impact=w.ray.point(c.distance)
        origin=w.origin+w.rot.turn(V(.01f,.065f,-.04f))
        speed=w.rot.turn(V(if(side==0)-1.5f else 1.5f,1.67f,.24f))
    }
    fun animate(now:Long) {
        if (at<0) return
        val t=(now-at)*.001f
        val a=plate
        // Only the detached plate reacts. The playable replacement is already live.
        white.show(a!=null && t<.063f)
        old.show(a!=null && t>=.063f && t<.31f)
        plus.show(a!=null && t<.55f)
        marker.show(a!=null && t<.165f)
        if(a!=null) {
            if(t<.31f) {
                val u=t/.31f
                val kick=1-exp(-32f*t)
                val angle=-.36f*kick-1.32f*u*u
                val twist=(impact.x-a.pos.x)*sin(PI.toFloat()*u)*.56f
                val q=pitch(angle)*Quat(Vector3(0f,1f,0f),twist)
                val pivot=a.pos+V(0f,-.50f,-.08f*kick)
                (if(t<.063f) white else old).place(pivot+q.turn(V(0f,.50f,0f)),q)
            }
            if(t<.165f)marker.place(impact+V(0f,0f,.075f),null,1.34f-t*5.2f)
            if(t<.55f) {
                val pop=.68f+.5f*sin(min(t/.10f,1f)*1.57f)
                val shrink=((.55f-t)/.16f).coerceIn(0f,1f)
                val rise=.22f+.56f*(1-exp(-5*t))+.42f*t
                plus.place(a.pos+V(.05f, rise, .24f),null,pop*shrink*(-a.pos.z/5.5f))
            }
        }
        sparks.show(t<.17f)
        if(t<.17f)sparks.place(impact+V(0f,-2.8f*t*t,.046f),null,(if(a!=null)1.4f else .33f)*(.32f+t*8))
        brass.show(t<.65f)
        if(t<.65f)brass.place(origin+speed*t+V(0f,-4.905f*t*t,0f),pitch(t*39))
        else at=-1
    }
}

// One per lane. These are visual fragments only and never enter the ray test.
private class Blast(item:(String)->Entity) {
    private val core=item("burst")
    private val smoke=item("smoke")
    private val sparks=item("sparks")
    private val penalty=item("penalty")
    private val fragments=Array(8) { item("shard") }
    private var start=-1L
    private var p=zero
    init { (listOf(core,smoke,sparks,penalty)+fragments).forEach { it.enabled=false } }
    fun trigger(now:Long,position:V) { start=now; p=position }
    fun animate(now:Long) {
        if(start<0) return
        val t=(now-start)*.001f
        core.show(t<.24f)
        if(t<.24f) core.place(p,null,.5f+1.05f*sin(PI.toFloat()*t/.24f))
        sparks.show(t<.29f)
        if(t<.29f) sparks.place(p+V(0f,-3f*t*t,.12f),null,.95f+t*11f)
        smoke.show(t<.56f)
        if(t<.56f) smoke.place(p+V(-.12f,.64f*t,-.18f),null,(2.2f+9*t)*min(1f,(.56f-t)*5))
        fragments.forEachIndexed { i, part ->
            val a=i*PI.toFloat()/4f+.26f
            val dt=t*(1.7f+(i%3)*.28f)
            val offset=V((.07f+dt)*cos(a),(.17f+dt)*sin(a)+t-4.905f*t*t,dt*((i%3)-1)*.43f)
            val visible=t<.53f && p.y+offset.y> -1.64f
            part.show(visible)
            if(visible) part.place(p+offset,Quat(Vector3(0f,0f,1f),a+12*t)*pitch(t*(10+i)),min(1f,(.53f-t)*6))
        }
        penalty.show(t<.86f)
        if(t<.86f) {
            val pop=.75f+.7f*sin(min(t/.08f,1f)*1.57f)
            penalty.place(p+V(0f,.32f+t*.63f,.32f),null,pop*min(1f,(.86f-t)*5)*(-p.z/5.5f))
        } else start=-1L
    }
}

private class Range(
    private val audio:Feedback,private val scores:Scores,
    private val haptics:SpatialHandControllerHaptic,private val scale:Float
) {
    val stage=Entity()
    private val root=Entity().also { stage.addChild(it) }
    var display by mutableStateOf(Display())
    private val hmd=HMDTrackingProvider()
    private val provider=ControllerTrackingProvider()
    private val game=Match()
    private val actions=ConcurrentLinkedQueue<ControllerActionData>()
    private val listener=ControllerTrackingProvider.ControllerActionListener { actions.offer(it) }
    private val catalog=mutableMapOf<String,Entity>()
    private fun model(name:String)=checkNotNull(catalog.getValue(name).clone(Entity.CloneOptions(true,true)))
    private fun item(name:String)=model(name).also { root.addChild(it) }
    private lateinit var screen:Entity
    private lateinit var guns:Array<Weapon>
    private lateinit var bodies:Array<Entity>
    private lateinit var stands:Array<Entity>
    private lateinit var debris:Array<Debris>
    private lateinit var alarms:Array<Entity>
    private lateinit var blasts:Array<Blast>
    private val shown=arrayOfNulls<Plate>(4)
    private val down=BooleanArray(2)
    private var switched=false
    private var gripped=false
    private var seq=0
    private var lastBeep=-1
    private var lastHit=-5000L
    private var previous=Phase.READY
    private var initTime=0L
    private var previousTime=0L
    private var centered=false
    private var newBest=false
    private var page=0
    private var demoClick=-1
    private var noticeUntil=0L
    private var board=emptyList<Entry>()
    private var best=0
    private var demoReady=false
    private var demoStep=0
    private var editor:NameEntry?=null
    private var keys=emptyList<NameKey>()
    private var keyDict=emptyMap<String,String>()
    private val leftRight=arrayOf(HandController.Left,HandController.Right)
    private val dryPulse=HandControllerHapticType.custom(165,118,27)
    private val hitPulse=HandControllerHapticType.custom(225,135,35)
    private val centerPulse=HandControllerHapticType.custom(255,110,41)
    private val steelPulse=HandControllerHapticType.custom(150,215,18)
    private val centerEcho=HandControllerHapticType.custom(240,250,34)

    private fun pulse(hand:Int,type:HandControllerHapticType) {
        if(!BuildConfig.SHOWCASE) haptics.feedback(type,leftRight[hand])
    }
    private fun recoil(hand:Int,zone:Zone?,now:Long) {
        val w=guns[hand]
        w.echoAt=if(zone==null)0L else now+50L
        w.echoCenter=zone?.center==true
        pulse(hand,when {
            zone==null -> dryPulse
            zone.center -> centerPulse
            else -> hitPulse
        })
    }

    suspend fun load(panel:Entity) {
        Pinyin.start()
        screen=panel
        root.addChild(screen)
        root.place(stage.convertPositionFrom(Vector3(0f,1.6f,0f),null).v())
        screen.place(panelPos,null,scale)
        hmd.start()
        provider.addControllerActionListener(listener)
        provider.start()
        val names=listOf("plate","fallen","white","marker","stand","frame","slide","red","blue","reddot","bluedot",
            "case","sparks","flare","smoke","alarm","burst","shard","penalty")+Zone.entries.map{it.assetName}
        root.addChild(Entity.loadSuspend("asset://hall.glb"))
        for(name in names) catalog[name]=Entity.loadSuspend("asset://"+name+".glb")
        guns=Array(2){Weapon(root,it,::model)}
        bodies=Array(4){item("plate")}
        stands=Array(4){item("stand")}
        alarms=Array(4){item("alarm").apply { enabled=false }}
        blasts=Array(4){Blast(::item)}
        debris=Array(16){Debris(::item)}
        refresh()
        initTime=SystemClock.elapsedRealtime()
        actions.clear()
        Log.i("Range30","Assets ready, screen scale "+scale)
    }
    private fun refresh() {
        board=scores.rows(Mode.entries[page])
        scores.read(Mode.entries[page],game.phase==Phase.RESULT)
        best=scores.best(game.mode)
    }
    private fun syncTargets(now:Long) {
        game.plates.forEachIndexed { i,a ->
            val left=game.warningMs(i,now)
            alarms[i].show(left>0)
            if(left>0) {
                val t=(Match.WARNING-left)*.001f
                val pulse=cos((2*PI*(1.2*t+.32*t*t)).toFloat())
                alarms[i].place(a.pos,null,1.065f+.065f*pulse)
            }
            if(shown[i]!==a) {
                bodies[i].place(a.pos)
                val h=a.pos.y+1.65f-.53f
                stands[i].place(a.pos+V(0f,-.53f,-.04f))
                stands[i].tr.setScaleVector(Vector3(1f,h,1f))
                shown[i]=a
            }
        }
    }
    private fun start(now:Long,m:Mode,hand:Int) {
        edit(null)
        page=m.ordinal
        game.arm(now,m,hand,if(BuildConfig.SHOWCASE) 3653L else System.nanoTime())
        scores.begin(m)
        lastBeep=-1
        noticeUntil=0L
    }
    private fun select(v:V):Int {
        val width=panelWidth()
        val x=480+v.x*960/width
        val y=244-(v.y-panelPos.y)*960/width
        if(editor!=null)return keys.indexOfFirst { it.contains(x,y) }
        if(x in 622f..952f && y in 5f..67f)return 2
        if (y !in 295f..406f) return -1
        return when(x) { in 32f..283f->0; in 284f..535f->1; else->-1 }
    }
    private fun menu()=game.phase==Phase.READY || game.phase==Phase.RESULT
    private fun panelWidth()=if(game.phase==Phase.RESULT || editor!=null) PANEL*REPORT_SCALE else PANEL
    private fun readyForClick(now:Long)=game.phase!=Phase.RESULT || now-game.start-Match.DURATION>900L
    private fun edit(next:NameEntry?) {
        editor=next
        keyDict=Pinyin.lookup
        keys=next?.keys(keyDict).orEmpty()
    }
    private fun type(key:NameKey) {
        val e=editor ?: return
        when(key.label) {
            "取消" -> edit(null)
            "保存" -> {
                val error=e.validate()
                if(error.isNotEmpty())edit(e.copy(error=error))
                else {
                    scores.rename(e.value,Mode.entries[page])
                    edit(null)
                    audio.tick(1.18f)
                }
            }
            else -> edit(e.press(key))
        }
    }

    fun frame(now:Long) {
        if(!centered) {
            val head=hmd.latestData?.hmdPose?.position
            if(head!=null && head.y in .45f..2.6f) {
                root.place(stage.convertPositionFrom(head,null).v())
                centered=now-initTime>=450
                if(centered) Log.i("Range30","View height "+head.y+" local "+root.convertPositionFrom(head,null))
            }
        }
        // A suspended session cannot bank extra time or submit a partial result.
        if(previousTime>0 && now-previousTime>1500 && !menu()) { game.ready();audio.stop() }
        previousTime=now
        val before=game.explosions
        game.tick(now) { plate -> blasts[plate.lane].trigger(now,plate.pos) }
        if(before!=game.explosions) audio.explode()
        if(editor!=null && keyDict!==Pinyin.lookup)edit(editor)
        if(BuildConfig.SHOWCASE && !demoReady && now-initTime>15600) {
            start(now,Mode.DUAL,1);demoReady=true
        }
        if(previous!=game.phase) {
            previous=game.phase
            Log.i("Range30","Phase "+game.phase+"  hits "+game.hits+" shots "+game.shots+" raw "+game.points+" expired "+game.explosions+" ranked "+game.record.ranked)
            when(previous) {
                Phase.RESULT -> {
                    audio.stop();audio.tick(.65f)
                    val r=game.record
                    newBest=r.ranked>scores.best(game.mode)
                    if(!BuildConfig.SHOWCASE) scores.save(game.mode,r,game.histogram)
                    best=if(BuildConfig.SHOWCASE) r.ranked else scores.best(game.mode)
                    board=if(BuildConfig.SHOWCASE) listOf(Entry("演示",r.ranked,r.basisPoints)) else scores.rows(game.mode)
                }
                Phase.LIVE -> audio.start()
                else -> Unit
            }
        }
        val elapsed=now-game.start
        val left=if(game.phase==Phase.COUNT) -elapsed else Match.DURATION-elapsed
        val tenths=((left+99)/100).toInt().coerceIn(0,300)
        val seconds=(tenths+9)/10
        if((game.phase==Phase.COUNT || game.phase==Phase.LIVE && seconds<=5) && seconds!=lastBeep) {
            audio.tick(if(game.phase==Phase.LIVE)1.21f else .94f)
            lastBeep=seconds
        }
        val pulled=BooleanArray(2)
        while(true) {
            val a=actions.poll() ?: break
            val pressed=a.left.xButtonPressed || a.right.aButtonPressed
            if(pressed && !switched && menu() && editor==null) { page=1-page; refresh();audio.tick(.82f) }
            switched=pressed
            val grip=a.left.gripPressed || a.right.gripPressed
            if(grip && !gripped && menu() && editor==null && readyForClick(now)) {
                scores.toggle(Mode.entries[page])
                board=scores.rows(Mode.entries[page])
                audio.tick(.87f)
            }
            gripped=grip
            for(i in 0..1) {
                val trigger=if(i==0)a.left.triggerValue else a.right.triggerValue
                if(trigger>.58f && !down[i]) { pulled[i]=true;down[i]=true }
                if(trigger<.25f) down[i]=false
            }
        }
        val data=provider.latestData
        var hover=-1
        val clicks=IntArray(2){-1}
        val turn=(elapsed.coerceAtLeast(0)/540L).toInt()
        for(i in 0..1) {
            val w=guns[i]
            if(w.echoAt!=0L && now>=w.echoAt) {
                if(now-w.echoAt<26L && !pulled[i]) pulse(i,if(w.echoCenter) centerEcho else steelPulse)
                w.echoAt=0L
            }
            val p=if(i==0)data?.left else data?.right
            val pose=if(BuildConfig.SHOWCASE) {
                val pos=V(if(i==0)-.204f else .204f,-.188f,-.508f)
                val target=if(menu() && !demoReady && i==1) {
                    // The optional emulator walkthrough selects the same physical keys as a player.
                    val sequence=listOf("改名","k","u","a","i","快","q","i","a","n","g","枪","3","0","保存")
                    val label=sequence.getOrNull(demoStep)
                    val key=keys.firstOrNull { it.label==label }
                    val x=if(key==null)790f else key.x+key.width/2f
                    val y=if(key==null)33f else key.y+28f
                    val due=4400+demoStep*470+if(demoStep==sequence.lastIndex)1850 else 0
                    if(label!=null && (key!=null || demoStep==0) && now-initTime>=due) {
                        pulled[i]=true
                        demoStep++
                    }
                    panelPos+V((x-480)*panelWidth()/960,(244-y)*panelWidth()/960-.017f,0f)
                } else if(menu()) V(if(i==0) -.72f else -.25f,-.23f,-2.55f)
                    else game.plates[if(turn<14 && i==0) 1 else i*2+((turn/2+i)%2)].pos+when(turn%8) {
                        0 -> V(0f,.369f,0f)
                        1 -> V(.27f,-.05f,0f)
                        2 -> V(.09f,-.083f,0f)
                        3 -> V(.46f,.56f,0f)
                        4 -> V(.165f,-.08f,0f)
                        else -> V(0f,-.085f,0f)
                    }
                val v=target-pos
                val yaw=atan2(-v.x,-v.z)
                if(game.phase==Phase.LIVE && turn!=demoClick && turn%2==i) {
                    pulled[i]=true;demoClick=turn
                }
                Pose(pos,Quat(Vector3(0f,1f,0f),yaw)*pitch(atan2(v.y,sqrt(v.x*v.x+v.z*v.z))))
            } else p?.let { Pose(root.convertPositionFrom(it.position,null).v(),root.convertRotationFrom(it.rotation,null)) }
            val active=pose!=null && (menu() || game.mode==Mode.DUAL || i==game.hand)
            w.pivot.show(active)
            if(!active) continue
            w.aim(now,pose)
            var dist=game.trace(w.ray).distance
            if(menu()) {
                val t=w.ray.atZ(panelPos.z)
                if(t<dist) {
                    val aim=w.ray.point(t)
                    if(abs(aim.x)<panelWidth()/2 && abs(aim.y-panelPos.y)<panelWidth()*244/960) {
                        dist=t
                        clicks[i]=select(aim)
                        if(clicks[i]>=0)hover=clicks[i]
                    }
                }
            } else if(pulled[i]) {
                game.fire(now,i,w.ray)?.let { c ->
                    debris[seq++%debris.size].start(now,i,w,c)
                    w.fired=now
                    w.aim(now,pose)
                    dist=game.trace(w.ray).distance
                    if(c.plate!=null) lastHit=now
                    audio.shot(i,c.plate)
                    recoil(i,c.zone,now)
                }
            }
            w.beam(dist,!menu())
        }
        if(menu() && readyForClick(now)) for(i in 0..1) {
            if(pulled[i] && clicks[i]>=0) {
                if(editor!=null) {
                    pulse(i,HandControllerHapticType.Step)
                    type(keys[clicks[i]])
                    hover=-1
                } else if(clicks[i]==2) {
                    pulse(i,HandControllerHapticType.Press)
                    edit(NameEntry(scores.username))
                    hover=-1
                } else if(clicks[i]==1 && !BuildConfig.SHOWCASE && (data?.left==null || data.right==null)) {
                    noticeUntil=now+2400
                } else start(now,Mode.entries[clicks[i]],i)
                break
            }
        }
        syncTargets(now)
        blasts.forEach { it.animate(now) }
        debris.forEach { it.animate(now) }
        val t=((elapsed-Match.DURATION)/800f).coerceIn(0f,1f)
        val ease=1-(1-t).pow(3)
        val result=game.phase==Phase.RESULT
        if(editor!=null) screen.place(panelPos,null,scale*REPORT_SCALE)
        else if(result) screen.place(panelPos+V(0f,-.18f*(1-ease),0f),null,scale*REPORT_SCALE*(.78f+.22f*ease))
        else if(game.phase==Phase.LIVE) screen.place(V(0f,.79f,-3.12f),null,scale*.9f)
        else screen.place(panelPos,null,scale)
        val ranking=scores.standings(Mode.entries[page])
        val publicView=result || scores.online
        val showGlobal=publicView && ranking.entries.isNotEmpty()
        val entries=if(showGlobal) ranking.entries else board
        val caption=when {
            publicView && ranking.note.isNotEmpty() -> ranking.note
            showGlobal -> "线上"
            else -> "本机"
        }
        val record=game.record
        display=Display(game.phase,game.mode,record,tenths,hover,(record.ranked*ease).roundToInt(),page,entries,
            Mode.entries[page].title+"排行榜",best,if(result)newBest else now-lastHit<120,scores.username,
            when {
                now<noticeUntil -> "双枪需要同时连接左右手柄"
                data?.left==null && data?.right==null && !BuildConfig.SHOWCASE -> "请连接手柄，瞄准模式扣扳机"
                else -> ""
            }, caption,scores.online,showGlobal,editor,keys)
    }
    fun close() {
        provider.removeControllerActionListener(listener)
        provider.stop()
        hmd.stop()
        scores.close()
        audio.release()
        stage.destroy()
        catalog.values.forEach { it.destroy() }
    }
}
