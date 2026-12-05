package com.neuroprobability

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator

// Short functional UI cues only; never signal a winning combination or payout.
internal class UiAudio(context:Context){
    private val app=context.applicationContext
    private val prefs=app.getSharedPreferences("np-ui-audio",Context.MODE_PRIVATE)
    private var tone:ToneGenerator?=null
    fun enabled()=prefs.getBoolean("enabled",true)
    fun setEnabled(on:Boolean){prefs.edit().putBoolean("enabled",on).apply();if(!on)close()}
    fun play(key:String){
        if(!enabled())return
        runCatching{
            val am=app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if(am.ringerMode!=AudioManager.RINGER_MODE_NORMAL||am.getStreamVolume(AudioManager.STREAM_SYSTEM)==0)return
            val t=tone?:ToneGenerator(AudioManager.STREAM_SYSTEM,24).also{tone=it}
            val code=when(key){
                "lotto"->ToneGenerator.TONE_DTMF_1
                "euro"->ToneGenerator.TONE_DTMF_5
                "keno"->ToneGenerator.TONE_DTMF_9
                "generation","active"->ToneGenerator.TONE_DTMF_2
                "analysis","stats"->ToneGenerator.TONE_DTMF_3
                "observer"->ToneGenerator.TONE_DTMF_4
                "sync","import","export"->ToneGenerator.TONE_DTMF_6
                "finance","result"->ToneGenerator.TONE_DTMF_7
                "settings","data","safety"->ToneGenerator.TONE_DTMF_8
                "destructive"->ToneGenerator.TONE_DTMF_0
                "check"->ToneGenerator.TONE_DTMF_A
                else->ToneGenerator.TONE_DTMF_S
            }
            t.stopTone();t.startTone(code,if(key in setOf("lotto","euro","keno"))105 else 50)
        }
    }
    fun close(){runCatching{tone?.release()};tone=null}
}
