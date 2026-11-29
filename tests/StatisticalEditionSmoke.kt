package com.neuroprobability
import java.time.LocalDate
import kotlin.random.Random
fun main(){
    val random=Random(81);val rows=List(125){i->Draw(LocalDate.of(2024,1,1).plusDays(i.toLong()),(1..49).shuffled(random).take(6).toSet(),setOf(i%10))}
    val t=StatisticalEdition.Table(rows);check(t.draws.size==100&&t.start==rows[25].date);check(t.stats.values.sumOf{it.counts.last()}==600);check(t.topPairs().sumOf{it.count}==1500);check(t.topTriples().sumOf{it.count}==2000);check(t.topCompositions().sumOf{it.second}==90)
    val agents=(1..6).map{StatisticalEdition.defaultAgent(it)};val results=agents.map{t.generate(it)};check(results.size==6&&results.sumOf{it.tickets.size}==12)
    results.forEach{a->check(a.tickets.map{it.numbers}.distinct().size==2);a.tickets.forEach{b->check(b.numbers.size==6&&b.numbers.distinct().size==6&&b.numbers.all{it in 1..49});check(b.shape.temperatures.sum()==6);check(b.compatibility in 0.0..100.0)}}
    val changedExtras=rows.map{it.copy(extra=setOf((it.extra.single()+1)%10))};check(agents.map{StatisticalEdition.Table(changedExtras).generate(it)}==results)
    val changedOld=rows.mapIndexed{i,d->if(i<25)d.copy(numbers=(1..6).toSet()) else d};check(agents.map{StatisticalEdition.Table(changedOld).generate(it)}==results)
    check(t.generate(agents[0])==results[0]);t.generate(StatisticalEdition.defaultAgent(7));check(t.generate(agents[0])==results[0]);check(t.generate(agents[1])==results[1]);check(StatisticalEdition.Table(rows.dropLast(1)).end!=t.end)
    check(runCatching{StatisticalEdition.Table(rows.take(99))}.isFailure);check(runCatching{StatisticalEdition.Table(rows.reversed())}.isFailure)
    val small=StatisticalEdition.Table(rows,50);check(small.draws.size==50&&small.stats.values.sumOf{it.counts.last()}==300);check(small.topPairs().sumOf{it.count}==750&&small.topTriples().sumOf{it.count}==1000);check(small.topCompositions().sumOf{it.second}==40)
    check(small.stats.values.all{it.observedPercent==2.0*it.counts.last()});check(t.stats.values.all{it.observedPercent==it.counts.last().toDouble()});check(small.generate(agents[0])==StatisticalEdition.Table(rows.mapIndexed{i,d->if(i<75)d.copy(numbers=(1..6).toSet()) else d},50).generate(agents[0]));check(t.featureEvidence(0,true).trials+t.featureEvidence(0,false).trials==90*49);check((1..49).all{val e=t.gapEvidence(it);e.own.hits<=e.own.trials&&e.pooled.hits<=e.pooled.trials&&e.adjustedRate in 0.0..1.0});check(agents.all{t.generate(it).effective.values().all{v->v in -3.0..3.0}})
    println("PASS · 50/100 windows · correct denominators · retrospective thermal classification · conditional return rates · profile adaptation")
    println("PASS · 100 draws · 600 main appearances · 1500 pairs · 2000 triples · 12 valid sets · extra/old data invariance · independent agents")
}
