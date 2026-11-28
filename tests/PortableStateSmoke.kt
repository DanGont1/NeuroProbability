package com.neuroprobability
import java.time.LocalDate
fun main(){for(g in Game.values()){
    val a=Archive(g);val row=Draw(LocalDate.of(2026,1,1),(1..g.drawn).toSet(),if(g==Game.EURO)setOf(1,2)else setOf(0));a.merge(listOf(row))
    val sim=Engine(g);sim.simulate();val extra=ExtraPool(g);extra.propose(emptyList());extra.evaluate(row.extra);val history=Lab(g);history.step(row,emptyList());val live=Lab(g);live.prepare(row.date.plusDays(2),a.draws)
    val capture=PortableState.capture(g,a,sim,extra,row.extra,history,live);val restored=PortableState.validate(g,capture);check(restored.size==5);val input=java.io.DataInputStream(restored.getValue("sim-extra-${g.name}.bin").inputStream());check(input.readInt()==3);repeat(input.readInt()){input.readInt()};val restoredExtra=ExtraPool(g);restoredExtra.load(input);restoredExtra.loadIds(input);check(restoredExtra.agents.map{it.stableId}==extra.agents.map{it.stableId});check(Lab.restore(g,restored.getValue("lab-live-${g.name}.bin").inputStream()).pendingSets==live.pendingSets)
    val bad=capture.toMutableMap();val key=bad.keys.first();val e=bad.getValue(key);bad[key]=PortableState.Entry(e.bytes.copyOf().also{it[0]=(it[0].toInt() xor 1).toByte()},e.sha256);check(runCatching{PortableState.validate(g,bad)}.isFailure)
    check(runCatching{PortableState.validate(g,capture-key)}.isFailure)
};println("PortableState smoke PASS")}
