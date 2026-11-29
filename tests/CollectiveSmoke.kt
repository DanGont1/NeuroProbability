package com.neuroprobability
import java.io.ByteArrayOutputStream
import java.time.LocalDate
fun main(){for(g in Game.values()){
    val e=Engine(g,42);val history=mutableListOf<String>()
    repeat(80){val choices=e.propose();val win=choices.first().number;val actual=(listOf(win)+(1..g.size).filter{it!=win}.take(g.drawn-1)).toSet();e.evaluate(actual);history.add(AdaptivePopulation.organic(e,actual,history));check(Research.health(e).isEmpty())}
    check(e.collective.rounds==80);check(e.collective.member(e.agents.first()).rounds>0)
    val r=Engine.restore(ByteArrayOutputStream().also{e.save(it)}.toByteArray().inputStream());check(r.collective.rounds==80);check(r.agents.map{it.stableId}==e.agents.map{it.stableId});check(r.agents.map{r.collective.member(it).credit}==e.agents.map{e.collective.member(it).credit});check(r.collective.archiveCount()==e.collective.archiveCount());for(u in 1..g.size)for(v in 1..g.size)check(r.collective.edgeEvidence(u,v)==e.collective.edgeEvidence(u,v))
    val live=Engine(g);live.adopt(r);check(live.collective.rounds==80&&live.round==0);check(live.agents.all{live.collective.member(it).rounds==0});check(live.collective.council(live.agents).isNotEmpty());check(live.agents.any{live.collective.member(it).inheritedRounds>=25})
    val l=Lab(g);val d=LocalDate.of(2026,1,1);l.prepare(d,emptyList(),5,true);val restored=Lab.restore(g,ByteArrayOutputStream().also{l.save(it)}.toByteArray().inputStream());check(restored.pendingSets==l.pendingSets);check(restored.resolve(Draw(d,(1..g.drawn).toSet(),if(g==Game.EURO)setOf(1,2)else setOf(0))));check(restored.engine.collective.rounds==1)
    println("Collective $g PASS; archived ${r.collective.archiveCount()}; agents ${r.agents.size}")
}}
