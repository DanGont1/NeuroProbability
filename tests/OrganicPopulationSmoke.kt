package com.neuroprobability
import java.time.LocalDate
import java.io.ByteArrayOutputStream
fun main(){for(g in Game.values()){
    val l=Lab(g);val rows=mutableListOf<Draw>();val extra=if(g==Game.EURO)setOf(1,2)else setOf(0)
    val e=Engine(g,123);val history=mutableListOf<String>();val founder=e.agents.first().stableId
    repeat(75){val d=e.propose();val win=d.first().number;val actual=(listOf(win)+(1..g.size).filter{it!=win&&it !in d.drop(1).map{v->v.number}}.take(g.drawn-1)).toSet();e.evaluate(actual);history.add(AdaptivePopulation.organic(e,actual,history));check(Research.health(e).isEmpty())}
    check(history.any{it.contains("părinte=$founder")});check(history.any{!it.contains("retras=—")});check(e.agents.size>=1)
    repeat(35){i->val row=Draw(LocalDate.of(2024,1,1).plusDays(i.toLong()),(1..g.drawn).map{(it+i-1)%g.size+1}.toSet(),extra);l.step(row,rows);rows.add(row)}
    check(l.history.size==35&&l.history.all{it.contains("Populație ")});check(Integrity.verify(g,l.history,rows).errors.isEmpty());val restored=Lab.restore(g,ByteArrayOutputStream().also{l.save(it)}.toByteArray().inputStream());check(restored.history==l.history);check(restored.engine.agents.map{it.stableId}==l.engine.agents.map{it.stableId})
    println("$g: controlled population ${history.first()} / ${history.last()}, actual historical ${l.engine.agents.size}")
};println("Organic population PASS")}
