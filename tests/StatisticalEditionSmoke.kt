package com.neuroprobability
import java.time.LocalDate
import kotlin.random.Random
fun main(){
    val random=Random(81);val rows=List(125){i->Draw(LocalDate.of(2024,1,1).plusDays(i.toLong()),(1..49).shuffled(random).take(6).toSet(),setOf(i%10))}
    val t=StatisticalEdition.Table(rows);check(t.draws.size==100&&t.start==rows[25].date);check(t.stats.values.sumOf{it.counts.last()}==600);check(t.topPairs().sumOf{it.count}==1500);check(t.topTriples().sumOf{it.count}==2000);check(t.topCompositions().sumOf{it.second}==100)
    val agents=(1..6).map{StatisticalEdition.defaultAgent(it)};val results=agents.map{t.generate(it)};check(results.size==6&&results.sumOf{it.tickets.size}==12)
    results.forEach{a->check(a.tickets.map{it.numbers}.distinct().size==2);a.tickets.forEach{b->check(b.numbers.size==6&&b.numbers.distinct().size==6&&b.numbers.all{it in 1..49});check(b.shape.temperatures.sum()==6);check(b.compatibility in 0.0..100.0)}}
    val changedExtras=rows.map{it.copy(extra=setOf((it.extra.single()+1)%10))};check(agents.map{StatisticalEdition.Table(changedExtras).generate(it)}==results)
    val changedOld=rows.mapIndexed{i,d->if(i<25)d.copy(numbers=(1..6).toSet()) else d};check(agents.map{StatisticalEdition.Table(changedOld).generate(it)}==results)
    check(t.generate(agents[0])==results[0]);t.generate(StatisticalEdition.defaultAgent(7));check(t.generate(agents[0])==results[0]);check(t.generate(agents[1])==results[1]);check(StatisticalEdition.Table(rows.dropLast(1)).end!=t.end)
    check(runCatching{StatisticalEdition.Table(rows.take(99))}.isFailure);check(runCatching{StatisticalEdition.Table(rows.reversed())}.isFailure)
    println("PASS · 100 draws · 600 main appearances · 1500 pairs · 2000 triples · 12 valid sets · extra/old data invariance · independent agents")
}
