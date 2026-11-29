package com.neuroprobability

import java.time.LocalDate
import kotlin.math.*
import kotlin.random.Random

/** Shared, strictly descriptive, rolling Lotto statistics. */
object StatisticalEdition {
    const val WINDOW = 100
    const val BASE = 6.0 / 49.0
    const val MAX_AGENTS = 50
    val windows = listOf(10,25,50,100)
    val categories=listOf("FOARTE RECE","RECE","NEUTRU","CALD","FIERBINTE")
    data class Weights(val frequency:Double,val recent:Double,val absence:Double,val groups:Double,val shape:Double) {
        init { require(listOf(frequency,recent,absence,groups,shape).all{it.isFinite() && it in -3.0..3.0}) }
        fun values()=listOf(frequency,recent,absence,groups,shape)
        companion object { fun from(v:List<Double>)=Weights(v[0],v[1],v[2],v[3],v[4]) }
    }
    data class Agent(val id:Int,val label:String,val weights:Weights)
    fun defaultAgent(id:Int):Agent {
        require(id in 1..MAX_AGENTS)
        val profiles=listOf(
            "Frecvențe" to Weights(1.0,0.5,0.5,0.5,1.5),
            "Tendințe recente" to Weights(0.5,1.0,0.5,0.5,1.5),
            "Reci și absențe" to Weights(-0.5,-0.2,1.0,0.5,1.5),
            "Perechi și tripleți" to Weights(0.5,0.2,0.5,1.5,1.5),
            "Structură" to Weights(0.3,0.2,0.5,0.5,2.5),
            "Echilibrat" to Weights(0.7,0.5,0.7,1.0,1.8))
        if(id<=6){val p=profiles[id-1];return Agent(id,p.first,p.second)}
        val r=Random(17041+id);return Agent(id,"Profil individual",Weights(r.nextDouble(-0.7,1.2),r.nextDouble(-0.4,1.2),r.nextDouble(0.3,1.2),r.nextDouble(0.2,1.5),r.nextDouble(1.0,2.5)))
    }
    data class NumberStat(val number:Int,val counts:List<Int>,val gap:Int,val category:String,val window:Int,val gapKnown:Boolean){val observedPercent:Double get()=100.0*counts.last()/window}
    data class Evidence(val hits:Int,val trials:Int){val rate:Double? get()=if(trials==0)null else hits.toDouble()/trials}
    data class GapEvidence(val own:Evidence,val pooled:Evidence,val adjustedRate:Double,val bin:String)
    data class Shape(val temperatures:List<Int>,val odd:Int,val low:Int,val sum:Int,val consecutive:Int,val repeated:Int){val sumBand get()=sum/20*20}
    data class Ticket(val numbers:List<Int>,val shape:Shape,val compatibility:Double,val shapeCounts:List<Int>,val score:Double,val contributions:List<Double>)
    data class Result(val agent:Agent,val tickets:List<Ticket>,val effective:Weights,val candidates:Int)
    data class Occurrence(val numbers:List<Int>,val count:Int)
    fun select(input:List<Draw>,window:Int):List<Draw>{require(window in listOf(50,100));require(input.size>=window){"Sunt necesare $window extrageri disponibile"};return input.takeLast(window)}
    class Table(input:List<Draw>,val window:Int=WINDOW){
        val draws=select(input,window).map{Draw(it.date,it.numbers.toSet())}
        init{require(draws.zipWithNext().all{(a,b)->a.date<b.date});require(draws.all{it.numbers.size==6&&it.numbers.all{n->n in 1..49}})}
        val activeWindows=windows.filter{it<=window}
        val start:LocalDate get()=draws.first().date
        val end:LocalDate get()=draws.last().date
        val stats=(1..49).associateWith{n->val counts=activeWindows.map{w->draws.takeLast(w).count{n in it.numbers}};val gap=draws.asReversed().indexOfFirst{n in it.numbers};NumberStat(n,counts,if(gap<0)window else gap,temperature(counts.last(),window,BASE),window,gap>=0)}
        val thermalSamples=window-10
        private val pairCounts=mutableMapOf<List<Int>,Int>();private val tripleCounts=mutableMapOf<List<Int>,Int>()
        private val compositions=mutableMapOf<List<Int>,Int>();private val odds=mutableMapOf<Int,Int>();private val lows=mutableMapOf<Int,Int>();private val sums=mutableMapOf<Int,Int>();private val consecutive=mutableMapOf<Int,Int>();private val repetitions=mutableMapOf<Int,Int>()
        private val gapTrials=Array(50){IntArray(5)};private val gapHits=Array(50){IntArray(5)}
        private val featureTrials=Array(3){IntArray(2)};private val featureHits=Array(3){IntArray(2)}
        private fun bin(g:Int)=when{g==0->0;g<=3->1;g<=7->2;g<=15->3;else->4}
        private val binNames=listOf("0","1–3","4–7","8–15","16+")
        private fun <K> bump(m:MutableMap<K,Int>,k:K){m[k]=(m[k]?:0)+1}
        init{
            val previousHits=IntArray(50){-1};val running=IntArray(50)
            draws.forEachIndexed{i,d->
                val nums=d.numbers.sorted();pairs(nums).forEach{bump(pairCounts,it)};triples(nums).forEach{bump(tripleCounts,it)}
                val s=shape(nums,if(i==0)emptySet() else draws[i-1].numbers)
                // Classify each historical draw using only preceding draws, never its own outcome.
                if(i>=10){val before=categories.map{cat->nums.count{temperature(running[it],i,BASE)==cat}};bump(compositions,before)}
                bump(odds,s.odd);bump(lows,s.low);bump(sums,s.sumBand);bump(consecutive,s.consecutive);if(i>0)bump(repetitions,s.repeated)
                for(n in 1..49){val hit=n in d.numbers;val last=previousHits[n];val gap=if(last<0)-1 else i-last-1
                    if(gap>=0){val b=bin(gap);gapTrials[n][b]++;if(hit)gapHits[n][b]++}
                    if(i>=10){val recent=draws.subList(i-10,i).count{n in it.numbers}/10.0;val long=running[n]/i.toDouble();val signs=listOf(if(long>=BASE)1 else 0,if(recent>=long)1 else 0,if(gap>=8)1 else 0)
                        for(f in 0..2){if(f==2&&gap<0)continue;val k=signs[f];featureTrials[f][k]++;if(hit)featureHits[f][k]++}}
                    if(hit){previousHits[n]=i;running[n]++}
                }
            }
        }
        fun gapEvidence(n:Int):GapEvidence{val s=stats.getValue(n);val b=bin(s.gap);val own=Evidence(gapHits[n][b],gapTrials[n][b]);val pooled=Evidence((1..49).sumOf{gapHits[it][b]},(1..49).sumOf{gapTrials[it][b]});val shared=(pooled.hits+49*BASE)/(pooled.trials+49);val rate=(own.hits+20*shared)/(own.trials+20);return GapEvidence(own,pooled,rate,binNames[b])}
        fun featureEvidence(f:Int,positive:Boolean):Evidence{val k=if(positive)1 else 0;return Evidence(featureHits[f][k],featureTrials[f][k])}
        private fun scale(f:Int,w:Double):Double{if(w==0.0)return 0.0;val a=featureEvidence(f,w>0);val b=featureEvidence(f,w<0);val ar=(a.hits+49*BASE)/(a.trials+49);val br=(b.hits+49*BASE)/(b.trials+49);return (w*(1+(ar-br)/BASE).coerceIn(0.7,1.3)).coerceIn(-3.0,3.0)}
        fun effective(agent:Agent):Weights{val w=agent.weights;return Weights(scale(0,w.frequency),scale(1,w.recent),scale(2,w.absence),w.groups,w.shape)}
        fun shape(nums:List<Int>,previous:Set<Int> = draws.last().numbers):Shape{val ns=nums.sorted();return Shape(categories.map{cat->ns.count{stats.getValue(it).category==cat}},ns.count{it%2==1},ns.count{it<=24},ns.sum(),ns.zipWithNext().count{(a,b)->b==a+1},ns.count{it in previous})}
        fun counts(s:Shape)=listOf(compositions[s.temperatures]?:0,odds[s.odd]?:0,lows[s.low]?:0,sums[s.sumBand]?:0,consecutive[s.consecutive]?:0,repetitions[s.repeated]?:0)
        fun topPairs()=top(pairCounts)
        fun topTriples()=top(tripleCounts)
        fun topCompositions()=compositions.entries.sortedWith(compareByDescending<Map.Entry<List<Int>,Int>>{it.value}.thenBy{it.key.joinToString(",")}).map{it.key to it.value}
        fun distributions()=listOf("Impare" to odds,"Numere 1–24" to lows,"Sumă (interval de 20)" to sums,"Consecutive" to consecutive,"Repetate" to repetitions).map{(name,m)->name to m.toSortedMap()}
        fun extraCounts(input:List<Draw>)= (0..9).map{n->input.takeLast(window).count{it.extra==setOf(n)}}
        private fun top(m:Map<List<Int>,Int>)=m.entries.sortedWith(compareByDescending<Map.Entry<List<Int>,Int>>{it.value}.thenBy{it.key.joinToString(",")}).map{Occurrence(it.key,it.value)}
        private fun pairs(ns:List<Int>)=buildList{for(i in ns.indices)for(j in i+1 until ns.size)add(listOf(ns[i],ns[j]))}
        private fun triples(ns:List<Int>)=buildList{for(i in ns.indices)for(j in i+1 until ns.size)for(k in j+1 until ns.size)add(listOf(ns[i],ns[j],ns[k]))}
        private fun normalized(n:Int,w:Int):Double {val s=stats.getValue(n);return ((s.counts[activeWindows.indexOf(w)]-w*BASE)/sqrt(w*BASE*(1-BASE))).coerceIn(-3.0,3.0)}
        private fun numberScore(n:Int,w:Weights):Double {val s=stats.getValue(n);val gap=gapEvidence(n);val absence=if(s.gapKnown)((gap.adjustedRate-BASE)/BASE).coerceIn(-1.0,1.0) else 0.0;return w.frequency*normalized(n,window)/3+w.recent*(normalized(n,10)+normalized(n,25))/6+w.absence*absence}
        private fun groupScore(ns:List<Int>):Double = (pairs(ns).map{(pairCounts[it]?:0).toDouble()}.average()/3+triples(ns).map{(tripleCounts[it]?:0).toDouble()}.average())*100/window
        private fun shapeScore(s:Shape):Double {val c=counts(s);val maxes=listOf(compositions.values.maxOrNull()?:1,odds.values.maxOrNull()?:1,lows.values.maxOrNull()?:1,sums.values.maxOrNull()?:1,consecutive.values.maxOrNull()?:1,repetitions.values.maxOrNull()?:1);val ratios=c.indices.map{(c[it]+1.0)/(maxes[it]+1)};return 0.4*ratios[0]+0.12*ratios.drop(1).sum()}
        fun generate(agent:Agent):Result {
            val r=Random((end.toEpochDay()*7919+agent.id*104729+window*37).toInt());val w=effective(agent)
            val scores=(1..49).associateWith{numberScore(it,w)}
            val sampleWeights=scores.mapValues{exp(it.value.coerceIn(-2.0,2.0))}
            fun sample():List<Int>{val remaining=(1..49).toMutableList();val out=mutableListOf<Int>();repeat(6){var needle=r.nextDouble()*remaining.sumOf{sampleWeights.getValue(it)};val n=remaining.firstOrNull{needle-=sampleWeights.getValue(it);needle<=0}?:remaining.last();out.add(n);remaining.remove(n)};return out.sorted()}
            fun shaped():List<Int>{val possible=topCompositions().take(6).filter{(v,_)->v.indices.all{i->stats.values.count{it.category==categories[i]}>=v[i]}};if(possible.isEmpty())return sample();val v=possible[r.nextInt(possible.size)].first;return v.indices.flatMap{i->stats.values.filter{it.category==categories[i]}.map{it.number}.shuffled(r).take(v[i])}.sorted()}
            val candidates=(List(120){sample()}+List(60){(1..49).shuffled(r).take(6).sorted()}+List(60){shaped()}).distinct().map{ns->val s=shape(ns);val score=ns.map{scores.getValue(it)}.average()+w.groups*groupScore(ns)+w.shape*shapeScore(s);Triple(ns,s,score)}
            val first=candidates.maxByOrNull{it.third}!!
            val second=candidates.filter{it.first!=first.first}.maxByOrNull{it.third-0.25*it.first.count{n->n in first.first}}!!
            return Result(agent,listOf(first,second).map{(ns,s,score)->Ticket(ns,s,100*shapeScore(s),counts(s),score,ns.map{scores.getValue(it)})},w,candidates.size)
        }
    }
    fun describeComposition(v:List<Int>)="FR ${v[0]} · R ${v[1]} · N ${v[2]} · C ${v[3]} · F ${v[4]}"
}
