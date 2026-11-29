package com.neuroprobability
import java.time.LocalDate
import kotlin.random.Random
import java.io.ByteArrayOutputStream
fun main(){
 for(g in Game.values()){
    val e=Engine(g,41);e.resize(16);repeat(5){e.simulate()};val ids=e.agents.map{it.stableId};e.resize(19);check(e.agents.take(16).map{it.stableId}==ids);e.resize(11)
    val b=ByteArrayOutputStream().also{e.save(it)}.toByteArray();val r=Engine.restore(b.inputStream());check(r.agents.size==11&&r.agents.map{it.stableId}==ids.take(11));check(Research.health(r).isEmpty())
    val rng=Random(123);val rows=List(241){i->Draw(LocalDate.of(2023,1,1).plusDays(i.toLong()),(1..g.size).shuffled(rng).take(g.drawn).toSet(),(if(g==Game.EURO)1..12 else 0..9).shuffled(rng).take(if(g==Game.EURO)2 else 1).toSet())}
    val x=AdaptivePopulation.validate(g,rows,11,20);val y=AdaptivePopulation.validate(g,rows.dropLast(1)+rows.last().copy(numbers=(1..g.size).filter{it !in rows.last().numbers}.take(g.drawn).toSet()),11,20)
    check(x.result.candidateSize==y.result.candidateSize&&x.result.firstDelta==y.result.firstDelta&&x.result.secondDelta==y.result.secondDelta&&x.result.accepted==y.result.accepted)
    check(x.result.candidateSize in g.drawn..20);check(b.contentEquals(ByteArrayOutputStream().also{e.save(it)}.toByteArray()))
    check(!AdaptivePopulation.validate(g,rows,11,10).result.accepted);check(!AdaptivePopulation.validate(g,rows,11,20,cancel={true}).result.accepted)
    val adopted=Lab(g);val trained=Lab(g);trained.engine.resize(16);trained.step(rows.first(),emptyList());adopted.adopt(trained);check(adopted.engine.agents.size==16)
    println("$g: ${x.result.reason}")
 };println("AdaptivePopulation smoke PASS")
}
