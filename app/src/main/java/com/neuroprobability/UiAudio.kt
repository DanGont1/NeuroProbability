package com.neuroprobability

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.*

// Functional navigation cues only. No sounds based on lottery outcomes.
internal class UiAudio(context:Context){
    private val app=context.applicationContext
    private val prefs=app.getSharedPreferences("np-ui-audio",Context.MODE_PRIVATE)
    private val handler=Handler(Looper.getMainLooper())
    private var track:AudioTrack?=null
    private val am get()=app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    fun enabled()=prefs.getBoolean("enabled",true)
    fun setEnabled(on:Boolean){prefs.edit().putBoolean("enabled",on).apply();if(!on)close()}
    fun status():String {
        val v=am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max=am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return "Volum multimedia: $v/$max · "+when {
            !enabled()->"sunete dezactivate în aplicație"
            am.ringerMode!=AudioManager.RINGER_MODE_NORMAL->"telefon silențios/vibrații: sunete oprite"
            v==0->"volum multimedia zero"
            else->"sunete permise; verifică și ieșirea audio (Bluetooth/căști)"
        }
    }
    fun play(key:String):String {
        if(!enabled()||am.ringerMode!=AudioManager.RINGER_MODE_NORMAL||am.getStreamVolume(AudioManager.STREAM_MUSIC)==0)return status()
        close()
        return try {
            val pcm=UiCuePcm.samples(key)
            val a=AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).setAudioFormat(AudioFormat.Builder().setSampleRate(UiCuePcm.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size*2).build()
            track=a
            // MODE_STATIC starts in STATE_NO_STATIC_DATA until the first successful write.
            check(a.state==AudioTrack.STATE_NO_STATIC_DATA || a.state==AudioTrack.STATE_INITIALIZED){"AudioTrack neinițializat (stare ${a.state})"}
            val written=a.write(pcm,0,pcm.size)
            check(written==pcm.size){"Transfer audio incomplet ($written/${pcm.size})"}
            check(a.state==AudioTrack.STATE_INITIALIZED){"AudioTrack neinițializat după transfer (stare ${a.state})"}
            check(a.setVolume(0.65f)==AudioTrack.SUCCESS){"Volum AudioTrack indisponibil"}
            a.play()
            check(a.playState==AudioTrack.PLAYSTATE_PLAYING){"AudioTrack nu a pornit"}
            handler.postDelayed({if(track===a)close()},pcm.size*1000L/UiCuePcm.RATE+150L)
            "Semnal audio trimis către ieșirea multimedia. "+status()
        }catch(e:Exception){close();"Eroare audio: ${e.message?:e.javaClass.simpleName}"}
    }
    fun close(){handler.removeCallbacksAndMessages(null);val a=track;track=null;if(a!=null){runCatching{a.stop()};runCatching{a.release()}}}
}

// Soft, enveloped PCM tones; deterministic, offline, no audio files or downloads.
internal object UiCuePcm {
    const val RATE=24000
    fun samples(key:String):ShortArray {
        val notes:List<Pair<Double,Int>> = when(key){
            "lotto"->listOf(440.0 to 70,660.0 to 95)
            "euro"->listOf(523.25 to 60,783.99 to 100)
            "keno"->listOf(392.0 to 55,587.33 to 55,523.25 to 70)
            "generation"->listOf(392.0 to 45,493.88 to 65)
            "active"->listOf(493.88 to 65)
            "analysis"->listOf(659.25 to 55,523.25 to 50)
            "stats"->listOf(523.25 to 50,659.25 to 65)
            "observer"->listOf(330.0 to 55,440.0 to 65)
            "sync"->listOf(440.0 to 50,587.33 to 70)
            "import"->listOf(587.33 to 45,440.0 to 55)
            "export"->listOf(440.0 to 45,587.33 to 55)
            "finance"->listOf(466.16 to 65)
            "result"->listOf(415.30 to 65)
            "settings"->listOf(349.23 to 50)
            "data"->listOf(392.0 to 50)
            "safety"->listOf(349.23 to 65,293.66 to 60)
            "destructive"->listOf(293.66 to 75)
            "check"->listOf(523.25 to 60)
            else->listOf(440.0 to 45)
        }
        val out=ShortArray(notes.sumOf{it.second*RATE/1000}+ (notes.size-1)*RATE/125)
        var offset=0
        for((freq,ms) in notes){val n=ms*RATE/1000;for(i in 0 until n){val t=i.toDouble()/RATE;val env=min(1.0,i/144.0)*min(1.0,(n-1-i)/240.0);val phase=2*PI*freq*t;out[offset+i]=((sin(phase)+0.13*sin(2*phase))*env*10500).toInt().coerceIn(-32767,32767).toShort()};offset+=n+RATE/125}
        return out
    }
}
