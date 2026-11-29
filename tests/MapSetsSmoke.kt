package com.neuroprobability
import java.time.LocalDate
import java.io.ByteArrayOutputStream
fun main(){for(g in Game.values())for(n in listOf(9,27,81)){
    val date=LocalDate.of(2026,1,1);val l=Lab(g);while(l.engine.agents.size<n)l.engine.expand()
    val rows=(1..30).map{i->Draw(date.minusDays((31-i).toLong()),(1..g.drawn).map{(it+i)%g.size+1}.toSet(),if(g==Game.EURO)setOf(1,2)else setOf(0))}
    l.prepare(date,rows,100,true)
    check(l.pendingSets.size==100&&l.pendingSets.distinct().size==100)
    check(l.pendingExtraSets.size==100&&l.pendingMapScores.size==100)
    check(l.pendingExtraSets.distinct().size>1)
    check(l.pendingSets.all{it.size==g.drawn&&it.distinct().size==g.drawn&&ExperimentTools.patterns(it).isEmpty()})
    val bytes=ByteArrayOutputStream().also{l.save(it)}.toByteArray();val r=Lab.restore(g,bytes.inputStream())
    check(r.pendingSets==l.pendingSets&&r.pendingExtraSets==l.pendingExtraSets&&r.pendingMapScores==l.pendingMapScores)
    // Convert the shared-prefix v8 record to the old v7 wire representation.
    val suffix=8+100*l.extra.agents.size*4+100*8
    val legacy=bytes.copyOf(bytes.size-suffix);java.nio.ByteBuffer.wrap(legacy).putInt(7)
    val v7=Lab.restore(g,legacy.inputStream());check(v7.pendingSets==l.pendingSets&&v7.pendingExtraSets.isEmpty())
    check(v7.extraForSet(0)==v7.extra.agents.map{v7.extra.display(it.last!!.number)})
    val upgraded=Lab.restore(g,ByteArrayOutputStream().also{v7.save(it)}.toByteArray().inputStream());check(upgraded.pendingSets==v7.pendingSets&&upgraded.extraForSet(0)==v7.extraForSet(0))
    check(r.resolve(Draw(date,(1..g.drawn).toSet(),if(g==Game.EURO)setOf(1,2)else setOf(0))))
    check(r.setHistory.single().lines().count{it.contains("principale | Extra")}==100)
    check(r.pendingSets.isEmpty()&&r.pendingExtraSets.isEmpty()&&r.pendingMapScores.isEmpty())
}
for(g in Game.values())for(limit in listOf(1,2,5,10)){
    val l=Lab(g);l.prepare(LocalDate.of(2026,1,1),emptyList(),limit,true);check(l.pendingSets.size==limit&&l.pendingExtraSets.size==limit)
}
println("MapSets smoke PASS: 1/2/5/10/100, 9/27/81, extras, v7 migration and evaluation") }
