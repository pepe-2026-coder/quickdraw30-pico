package com.pepe.quickdraw30.content

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import com.pepe.quickdraw30.R

class Feedback(ctx: Context) {
    private val pool=SoundPool.Builder().setMaxStreams(18).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val pop=pool.load(ctx,R.raw.shot,1)
    private val clang=pool.load(ctx,R.raw.steel,1)
    private val burst=pool.load(ctx,R.raw.burst,1)
    private val beep=pool.load(ctx,R.raw.timer,1)
    private val track=MediaPlayer.create(ctx,R.raw.bed)?.apply { setVolume(.34f,.34f) }
    private val echo=Handler(Looper.getMainLooper())
    fun shot(side: Int, hit: Plate?) {
        pool.play(pop,if(side==0).53f else .38f,if(side==1).53f else .38f,1,0,if(side==0).97f else 1.02f)
        if(hit!=null) {
            val pan=(hit.lane-1.5f)*.068f
            echo.postDelayed({
                pool.play(clang,.46f-pan,.46f+pan,2,0,1.12f-hit.tier*.055f)
            },42L+hit.tier*5)
        }
    }
    fun tick(rate: Float=1f) { pool.play(beep,.29f,.29f,2,0,rate) }
    fun explode() { pool.play(burst,.66f,.66f,2,0,.78f) }
    fun start() { track?.start(); tick(1.4f) }
    fun stop() { track?.apply { if(isPlaying) pause(); seekTo(0) } }
    fun release() { echo.removeCallbacksAndMessages(null); pool.release(); track?.release() }
}
