package com.neuroprobability
import java.time.LocalDate
import kotlin.random.Random
fun main(){
    check(NeuralEvolution.offsets(listOf(4,12,21,30,37,46),setOf(5,12,19,31,39,48)).sorted()==listOf(-2,-2,-1,-1,0,2))
    for(g in Game.values()){
        val r=Random(81);val rows=List(80){i->Draw(LocalDate.of(2023,1,1).plusDays(i.toLong()),(1..g.size).shuffled(r).take(g.drawn).toSet(),(if(g==Game.LOTTO)0..9 else 1..12).shuffled(r).take(if(g==Game.LOTTO)1 else 2).toSet())}
        val a=NeuralEvolution.run(g,rows,rows[50].date,30,5);check(a.rounds.size==30);check(a.agents.count{it.parents.isEmpty()}==10);check(a.rounds.all{it.sets.size==5&&it.sets.distinctBy{t->t.main to t.extra}.size==5});check(a.rounds.all{it.sets.all{t->t.main.size==g.drawn&&t.main.distinct().size==g.drawn}})
        val alternate=rows.dropLast(1)+rows.last().copy(numbers=(1..g.size).filter{it !in rows.last().numbers}.take(g.drawn).toSet());val b=NeuralEvolution.run(g,alternate,rows[50].date,30,5);check(a.rounds.map{it.sets}==b.rounds.map{it.sets});check(a.rounds.dropLast(1)==b.rounds.dropLast(1));check(a.rounds.sumOf{it.messages}>0);check(a.agents.any{it.parents.size==2});check(a.rounds.all{it.metrics.pathDiversity in 0.0..1.0&&it.metrics.setDiversity in 0.0..1.0&&it.metrics.populationRate in 0.0..1.0});check(a.rounds.all{it.metrics.allHits in 0..5*g.drawn&&it.metrics.accepted+it.metrics.rejected<=it.metrics.trials&&it.adopted<=it.metrics.correctionCompleted});check(a.rounds.take(5).all{it.metrics.accepted+it.metrics.rejected==0});check(a.rounds.sumOf{it.metrics.trials}>0);check(a.rounds.sumOf{it.metrics.accepted+it.metrics.rejected}>0);check(a.rounds.sumOf{it.metrics.accepted+it.metrics.rejected}<=a.rounds.sumOf{it.messages});println("Transfers ${a.rounds.sumOf{it.metrics.accepted}} accepted / ${a.rounds.sumOf{it.metrics.rejected}} rejected, ${a.rounds.sumOf{it.metrics.correctionCompleted}} correction trials completed");println("$g: 30 rounds, ${a.agents.size} total agents, ${a.rounds.last().population} active, hits ${a.rounds.sumOf{it.hits}} vs random ${a.rounds.sumOf{it.randomHits}}")
    }
}
