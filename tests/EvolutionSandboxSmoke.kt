package com.neuroprobability
import java.time.LocalDate
import kotlin.random.Random
fun main(){for(g in Game.values()){
    val rng=Random(81);val rows=List(240){i->Draw(LocalDate.of(2022,4,1).plusDays(i.toLong()),(1..g.size).shuffled(rng).take(g.drawn).toSet())}
    val engine=Engine(g,123);repeat(4){engine.simulate()};val before=java.io.ByteArrayOutputStream().also{engine.save(it)}.toByteArray()
    val r=EvolutionSandbox.validate(g,rows,9,27);val r2=EvolutionSandbox.validate(g,rows,9,27)
    check(r.firstDelta==r2.firstDelta&&r.secondDelta==r2.secondDelta&&r.accepted==r2.accepted)
    check(before.contentEquals(java.io.ByteArrayOutputStream().also{engine.save(it)}.toByteArray()))
    check(EvolutionSandbox.validate(g,rows.take(5),9,27).model==null)
    check(EvolutionSandbox.validate(g,rows,9,9,cancel={true}).model==null)
    val candidate=Engine(g,42);candidate.expand();engine.installValidated(candidate);check(engine.agents.size==27&&engine.round==4&&engine.agents.all{it.rounds==0});check(Research.health(engine).isEmpty());engine.simulate()
    check(Engine.restore(java.io.ByteArrayOutputStream().also{engine.save(it)}.toByteArray().inputStream()).agents.size==27)
    println("${g.name}: ${r.reason}")
};println("EvolutionSandbox smoke PASS")}
