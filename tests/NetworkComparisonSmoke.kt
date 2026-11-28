package com.neuroprobability
import java.time.LocalDate
import kotlin.random.Random
fun main(){
    check(NetworkComparison.distance(22,setOf(21,23)).offsets==listOf(1,-1))
    check(NetworkComparison.distance(23,setOf(23,25)).offsets==listOf(0))
    for(g in Game.values()){
        val rng=Random(99);val start=LocalDate.of(2023,1,1)
        val rows=List(241){i->Draw(start.plusDays(i.toLong()),(1..g.size).shuffled(rng).take(g.drawn).toSet(),(if(g==Game.EURO)1..12 else 0..9).shuffled(rng).take(if(g==Game.EURO)2 else 1).toSet())}
        val r=NetworkComparison.compare(g,rows,9)
        check(r.scores.map{it.size}==NetworkComparison.sizes);check(r.previousDate==rows[239].date.toString());check(r.latestDate==rows.last().date.toString())
        check(r.scores.all{it.rates.size==6&&it.traces.size==it.size&&it.traces.all{t->t.path.size==6&&t.number==t.path.last()}})
        check(r.scores.all{it.extraTraces.size==(if(g==Game.EURO)2 else 1)})
        val modified=rows.dropLast(1)+rows.last().copy(numbers=(1..g.size).filter{it !in rows.last().numbers}.take(g.drawn).toSet())
        val r2=NetworkComparison.compare(g,modified,9)
        check(r.supportedSize==r2.supportedSize&&r.scores.map{it.rates}==r2.scores.map{it.rates})
        check(r.scores.map{it.traces.map{t->t.path}}==r2.scores.map{it.traces.map{t->t.path}})
        println("NetworkComparison $g PASS")
    }
}
