package com.neuroprobability

import java.io.*
import java.security.MessageDigest

/** Complete, versioned binary state embedded in the readable JSON export. */
object PortableState {
    const val MAX_BYTES=32*1024*1024
    data class Entry(val bytes:ByteArray,val sha256:String)
    fun names(g:Game)=setOf("agents-${g.name}.bin","sim-extra-${g.name}.bin","draws-${g.name}.csv","lab-history-${g.name}.bin","lab-live-${g.name}.bin")
    fun digest(b:ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it.toInt() and 255)}
    private fun bytes(write:(OutputStream)->Unit)=ByteArrayOutputStream().also(write).toByteArray()
    fun capture(game:Game,archive:Archive,simulation:Engine,simExtra:ExtraPool,simDraw:Set<Int>,history:Lab,live:Lab):Map<String,Entry>{
        require(listOf(archive.game,simulation.game,simExtra.game,history.game,live.game).all{it==game})
        val raw=mapOf("agents-${game.name}.bin" to bytes{simulation.save(it)},"sim-extra-${game.name}.bin" to bytes{out->DataOutputStream(out).apply{writeInt(3);writeInt(simDraw.size);simDraw.forEach{writeInt(it)};simExtra.save(this);simExtra.saveIds(this);flush()}},"draws-${game.name}.csv" to archive.csv().toByteArray(Charsets.UTF_8),"lab-history-${game.name}.bin" to bytes{history.save(it)},"lab-live-${game.name}.bin" to bytes{live.save(it)})
        return raw.mapValues{Entry(it.value,digest(it.value))}
    }
    fun validate(g:Game,entries:Map<String,Entry>):Map<String,ByteArray>{
        require(entries.keys==names(g)&&entries.values.sumOf{it.bytes.size.toLong()}<=MAX_BYTES){"Fișiere lipsă sau dimensiune invalidă"}
        val result=entries.mapValues{(_,e)->require(digest(e.bytes)==e.sha256){"Amprentă SHA-256 incorectă"};e.bytes}
        val archive=Archive(g);archive.merge(archive.parse(result.getValue("draws-${g.name}.csv").toString(Charsets.UTF_8)))
        fun extraCheck(x:ExtraPool){require(x.agents.all{a->a.hits in 0..a.rounds&&a.strategy.all{it.isFinite()&&it in -0.8..0.8}&&a.weights.all{it.isFinite()&&it in 0.5..2.0}&&a.edges.all{row->row.all{it.isFinite()&&it in 0.5..2.0}}})}
        fun <T> read(name:String,block:(ByteArrayInputStream)->T):T{val input=result.getValue(name).inputStream();val value=block(input);require(input.available()==0){"Date suplimentare neașteptate în $name"};return value}
        read("agents-${g.name}.bin"){require(Engine.restore(it).game==g)}
        read("sim-extra-${g.name}.bin"){input->val d=DataInputStream(input);val version=d.readInt();require(version in 1..3);val x=ExtraPool(g);val n=d.readInt();require(n==0||n==x.agents.size);val range=if(g==Game.EURO)1..12 else 0..9;val values=List(n){d.readInt()};require(values.distinct().size==n&&values.all{it in range});x.load(d);if(version>=2)x.loadIds(d,version>=3);extraCheck(x)}
        for(kind in listOf("history","live"))read("lab-$kind-${g.name}.bin"){val l=Lab.restore(g,it);extraCheck(l.extra);require((l.target!=null)==l.engine.pending);require(l.lastDate==null||archive.draws.any{d->d.date==l.lastDate});if(kind=="history")require(l.target==null)}
        return result
    }
}
