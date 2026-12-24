package com.pepe.quickdraw30.content

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import com.pepe.quickdraw30.R

class Feedback(ctx: Context) {
    private val pool=SoundPool.Builder().setMaxStreams(18).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val pop=pool.load(ctx,R.raw.shot,1)
    private val clang=pool.load(ctx,R.raw.steel,1)
    private val beep=pool.load(ctx,R.raw.timer,1)
    private val track=MediaPlayer.create(ctx,R.raw.bed)?.apply { setVolume(.34f,.34f) }
    fun shot(side: Int, hit: Boolean) {
        pool.play(pop,if(side==0).61f else .43f,if(side==1).61f else .43f,1,0,if(side==0).97f else 1.02f)
        if(hit) pool.play(clang,.31f,.31f,1,0,1.1f)
    }
    fun tick(rate: Float=1f) { pool.play(beep,.29f,.29f,2,0,rate) }
    fun start() { track?.start(); tick(1.4f) }
    fun stop() { track?.apply { if(isPlaying) pause(); seekTo(0) } }
    fun release() { pool.release(); track?.release() }
}
