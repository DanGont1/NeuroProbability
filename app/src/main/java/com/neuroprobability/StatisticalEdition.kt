package com.neuroprobability

import java.time.LocalDate
import kotlin.math.*
import kotlin.random.Random

/** Descriptive statistics, not calibrated forecasts. All profiles read the same 100 draws. */
object StatisticalEdition {
    const val WINDOW = 100
    const val BASE = 6.0 / 49.0
    const val MAX_AGENTS = 50 // UI/resource limit, not a population rule
    val windows = listOf(10,25,50,100)
    data class Weights(val frequency:Double,val recent:Double,val absence:Double,val groups:Double,val shape:Double) {
        init { require(listOf(frequency,recent,absence,groups,shape).all{it.isFinite() && it in -3.0..3.0}) }
        fun values()=listOf(frequency,recent,absence,groups,shape)
        companion object { fun from(v:List<Double>)=Weights(v[0],v[1],v[2],v[3],v[4]) }
    }
    data class Agent(val id:Int,val label:String,val weights:Weights)
    fun defaultAgent(id:Int):Agent {
        require(id in 1..MAX_AGENTS)
        val profiles=listOf(
            "Frecvențe" to Weights(1.5,0.5,0.0,0.5,1.0),
            "Tendințe recente" to Weights(0.5,1.5,0.0,0.5,1.0),
            "Reci și absențe" to Weights(-0.8,-0.3,1.1,0.5,1.0),
            "Perechi și tripleți" to Weights(0.5,0.2,0.1,2.0,1.0),
            "Structură" to Weights(0.3,0.2,0.1,0.5,2.5),
            "Echilibrat" to Weights(0.7,0.5,0.4,1.0,1.5))
        if(id<=6){val p=profiles[id-1];return Agent(id,p.first,p.second)}
        val r=Random(17041+id);return Agent(id,"Profil individual",Weights(r.nextDouble(-1.0,1.5),r.nextDouble(-0.5,1.5),r.nextDouble(0.0,1.2),r.nextDouble(0.2,2.0),r.nextDouble(0.5,2.5)))
    }
    data class NumberStat(val number:Int,val counts:List<Int>,val gap:Int,val category:String){val observedPercent:Double get()=counts.last().toDouble()}
    data class Shape(val temperatures:List<Int>,val odd:Int,val low:Int,val sum:Int,val consecutive:Int,val repeated:Int){val sumBand get()=sum/20*20}
    data class Ticket(val numbers:List<Int>,val shape:Shape,val compatibility:Double,val shapeCounts:List<Int>)
    data class Result(val agent:Agent,val tickets:List<Ticket>)
    data class Occurrence(val numbers:List<Int>,val count:Int)
    class Table(input:List<Draw>){
        val draws=input.takeLast(WINDOW).map{Draw(it.date,it.numbers.toSet())}
        init{require(draws.size==WINDOW){"Sunt necesare exact 100 de extrageri disponibile"};require(draws.zipWithNext().all{(a,b)->a.date<b.date});require(draws.all{it.numbers.size==6&&it.numbers.all{n->n in 1..49}})}
        val start:LocalDate get()=draws.first().date
        val end:LocalDate get()=draws.last().date
        val stats=(1..49).associateWith{n->val counts=windows.map{w->draws.takeLast(w).count{n in it.numbers}};NumberStat(n,counts,draws.asReversed().indexOfFirst{n in it.numbers}.let{if(it<0)WINDOW else it},temperature(counts.last(),WINDOW,BASE))}
        val categories=listOf("FOARTE RECE","RECE","NEUTRU","CALD","FIERBINTE")
        private val pairCounts=mutableMapOf<List<Int>,Int>();private val tripleCounts=mutableMapOf<List<Int>,Int>()
        private val compositions=mutableMapOf<List<Int>,Int>();private val odds=mutableMapOf<Int,Int>();private val lows=mutableMapOf<Int,Int>();private val sums=mutableMapOf<Int,Int>();private val consecutive=mutableMapOf<Int,Int>();private val repetitions=mutableMapOf<Int,Int>()
        private fun <K> bump(m:MutableMap<K,Int>,k:K){m[k]=(m[k]?:0)+1}
        init{draws.forEachIndexed{i,d->val nums=d.numbers.sorted();pairs(nums).forEach{bump(pairCounts,it)};triples(nums).forEach{bump(tripleCounts,it)};val s=shape(nums,if(i==0)emptySet() else draws[i-1].numbers);bump(compositions,s.temperatures);bump(odds,s.odd);bump(lows,s.low);bump(sums,s.sumBand);bump(consecutive,s.consecutive);if(i>0)bump(repetitions,s.repeated)}}
        fun shape(nums:List<Int>,previous:Set<Int> = draws.last().numbers):Shape{val ns=nums.sorted();return Shape(categories.map{cat->ns.count{stats.getValue(it).category==cat}},ns.count{it%2==1},ns.count{it<=24},ns.sum(),ns.zipWithNext().count{(a,b)->b==a+1},ns.count{it in previous})}
        fun counts(s:Shape)=listOf(compositions[s.temperatures]?:0,odds[s.odd]?:0,lows[s.low]?:0,sums[s.sumBand]?:0,consecutive[s.consecutive]?:0,repetitions[s.repeated]?:0)
        fun topPairs()=top(pairCounts)
        fun topTriples()=top(tripleCounts)
        fun topCompositions()=compositions.entries.sortedByDescending{it.value}.map{it.key to it.value}
        fun extraCounts(input:List<Draw>)= (0..9).map{n->input.takeLast(WINDOW).count{it.extra==setOf(n)}}
        private fun top(m:Map<List<Int>,Int>)=m.entries.sortedWith(compareByDescending<Map.Entry<List<Int>,Int>>{it.value}.thenBy{it.key.joinToString(",")}).map{Occurrence(it.key,it.value)}
        private fun pairs(ns:List<Int>)=buildList{for(i in ns.indices)for(j in i+1 until ns.size)add(listOf(ns[i],ns[j]))}
        private fun triples(ns:List<Int>)=buildList{for(i in ns.indices)for(j in i+1 until ns.size)for(k in j+1 until ns.size)add(listOf(ns[i],ns[j],ns[k]))}
        private fun normalized(n:Int,w:Int):Double {val s=stats.getValue(n);return (s.counts[windows.indexOf(w)]-w*BASE)/sqrt(w*BASE*(1-BASE))}
        private fun numberScore(n:Int,w:Weights):Double = w.frequency*normalized(n,100)+w.recent*(normalized(n,10)+normalized(n,25)+normalized(n,50))/3+w.absence*(stats.getValue(n).gap.coerceAtMost(30)/10.0-0.8)
        private fun groupScore(ns:List<Int>):Double = pairs(ns).map{(pairCounts[it]?:0).toDouble()}.average()/3+triples(ns).map{(tripleCounts[it]?:0).toDouble()}.average()
        private fun shapeScore(s:Shape):Double {val c=counts(s);val maxes=listOf(compositions.values.maxOrNull()?:1,odds.values.maxOrNull()?:1,lows.values.maxOrNull()?:1,sums.values.maxOrNull()?:1,consecutive.values.maxOrNull()?:1,repetitions.values.maxOrNull()?:1);return c.indices.map{(c[it]+1.0)/(maxes[it]+1)}.average()}
        fun generate(agent:Agent):Result {
            // Fixed independent seed: adding or changing another agent does not change this one.
            val r=Random((end.toEpochDay()*7919+agent.id*104729).toInt());val w=agent.weights
            val scores=(1..49).associateWith{numberScore(it,w)}
            val sampleWeights=scores.mapValues{exp((it.value/2).coerceIn(-3.0,3.0))}
            fun sample():List<Int>{val remaining=(1..49).toMutableList();val out=mutableListOf<Int>();repeat(6){var needle=r.nextDouble()*remaining.sumOf{sampleWeights.getValue(it)};val n=remaining.firstOrNull{needle-=sampleWeights.getValue(it);needle<=0}?:remaining.last();out.add(n);remaining.remove(n)};return out.sorted()}
            // A small bounded sample, no combinatorial search or cross-agent comparison.
            val candidates=List(240){sample()}.distinct().map{ns->val s=shape(ns);val score=ns.map{scores.getValue(it)}.average()+w.groups*groupScore(ns)+w.shape*shapeScore(s);Triple(ns,s,score)}
            val first=candidates.maxByOrNull{it.third}!!
            val second=candidates.filter{it.first!=first.first}.maxByOrNull{it.third-0.6*it.first.count{n->n in first.first}}!!
            return Result(agent,listOf(first,second).map{(ns,s,_)->Ticket(ns,s,100*shapeScore(s),counts(s))})
        }
    }
    fun describeComposition(v:List<Int>)="FR ${v[0]} · R ${v[1]} · N ${v[2]} · C ${v[3]} · F ${v[4]}"
}
