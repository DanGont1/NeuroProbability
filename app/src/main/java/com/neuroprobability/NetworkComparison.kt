package com.neuroprobability

import kotlin.math.abs
import java.util.Locale

/** Separate chronological replay. Does not read or modify any active agent or session. */
object NetworkComparison {
    val sizes = listOf(9,27,81)
    data class Distance(val selected:Int,val nearest:List<Int>,val offsets:List<Int>)
    fun distance(selected:Int, actual:Set<Int>):Distance {
        require(actual.isNotEmpty())
        val minimum=actual.minOf{abs(selected-it)}
        val nearest=actual.filter{abs(selected-it)==minimum}.sorted()
        return Distance(selected,nearest,nearest.map{selected-it})
    }
    data class MapTrace(val agent:String,val number:Int,val distance:Distance,val path:List<Int>,val factorTrace:String,val weightDelta:Double,val edgeDeltas:List<String>)
    data class Score(val size:Int,val rates:List<Double>,val first:Double,val second:Double,val finalHits:Int,val traces:List<MapTrace>,val extraTraces:List<MapTrace>)
    data class Report(val hash:String,val firstDate:String,val previousDate:String,val latestDate:String,val scores:List<Score>,val incumbent:Int,val supportedSize:Int,val reason:String)
    private fun fmt(v:Double)=String.format(Locale.US,"%.4f",v)
    private fun traces(agents:List<Agent>,actual:Set<Int>,extra:ExtraPool?=null,learn:()->Unit):List<MapTrace> {
        if(actual.isEmpty())return emptyList()
        val old=agents.map { a -> val d=checkNotNull(a.last);Triple(a.weights[d.number-1],d.path.zipWithNext().distinct().associateWith{(u,v)->a.edges[u-1][v-1]},a.decisionTrace()) }
        learn()
        return agents.mapIndexed{i,a->val d=checkNotNull(a.last);val encoded=d.number;val n=extra?.display(encoded)?:encoded;val oldMap=old[i]
            MapTrace((if(extra==null)"A" else "E")+a.id,n,distance(n,actual),d.path.map{extra?.display(it)?:it},oldMap.third,a.weights[encoded-1]-oldMap.first,oldMap.second.map{(edge,weight)->val(u,v)=edge;"${extra?.display(u)?:u}→${extra?.display(v)?:v}: ${fmt(a.edges[u-1][v-1]-weight)}"})
        }
    }
    fun compare(game:Game,rows:List<Draw>,incumbent:Int,seed:Int=7421,cancel:()->Boolean={false}):Report {
        require(incumbent in 1..Engine.MAX_RECORD_AGENTS);val testedSizes=(sizes+incumbent).distinct();require(rows.size>=241){"Minimum 241 extrageri pentru comparație"};require(rows.zipWithNext().all{(a,b)->a.date<b.date})
        val sample=rows.takeLast(401);val train=sample.dropLast(1);val latest=sample.last();val warm=train.size-120
        val engines=testedSizes.map{size->Engine(game,seed).also{it.resize(size)}}
        val extras=testedSizes.map{ExtraPool(game,seed xor 0x1234)}
        val histories=engines.map{mutableListOf<Double>()}
        for(i in train.indices){check(!cancel()){"Comparație întreruptă"};val prior=train.subList(0,i);val profile=Profile(game,prior);val row=train[i]
            engines.forEachIndexed{k,e->val decisions=e.propose(profile);if(i>=warm)histories[k].add(decisions.count{it.number in row.numbers}.toDouble()/e.agents.size);e.evaluate(row.numbers);val x=extras[k];if(x.eligible(row)){x.propose(prior);x.evaluate(row.extra)}}
        }
        // Rank using the two pre-latest blocks only. The newest draw never selects a winner.
        val first=histories.map{it.take(60).average()};val second=histories.map{it.takeLast(60).average()};val base=testedSizes.indexOf(incumbent)
        val eligible=testedSizes.indices.filter{it!=base&&first[it]>first[base]+0.02&&second[it]>second[base]+0.02}
        val winner=eligible.maxByOrNull{(first[it]+second[it])/2}?:base
        val profile=Profile(game,train)
        val scores=engines.mapIndexed{k,e->check(!cancel()){"Comparație întreruptă"};e.propose(profile);val x=extras[k];val m=traces(e.agents,latest.numbers){e.evaluate(latest.numbers)};val ex=if(x.eligible(latest)){x.propose(train);traces(x.agents,latest.extra,x){x.evaluate(latest.extra)}}else emptyList()
            Score(testedSizes[k],histories[k].chunked(20).map{it.average()},first[k],second[k],m.count{it.distance.offsets==listOf(0)},m,ex)
        }
        return Report(Research.digest(rows),sample.first().date.toString(),train.last().date.toString(),latest.date.toString(),scores,incumbent,testedSizes[winner],if(winner==base)"Nicio alternativă nu depășește referința cu peste 2 pp în ambele ferestre." else "Alternativă susținută în ambele ferestre istorice; necesită validarea controlerului activ.")
    }
    fun summary(r:Report)=buildString {
        appendLine("Antrenament până la ${r.previousDate} · verificare separată: ${r.latestDate}")
        appendLine("Eșantion: ${r.firstDate} – ${r.latestDate} · 120 runde comparabile, apoi ultima extragere")
        appendLine("Referință: ${r.incumbent} · configurație susținută în test: ${r.supportedSize} · ${r.reason}")
        r.scores.forEach{s->appendLine("${s.size} agenți · 60/60: ${fmt(100*s.first)}% / ${fmt(100*s.second)}% · ultima: ${s.finalHits}/${s.size} · extra: ${s.extraTraces.count{it.distance.offsets==listOf(0)}}/${s.extraTraces.size}")}
    }
    fun details(r:Report,size:Int)=buildString {
        val s=r.scores.first{it.size==size};appendLine("${r.latestDate} · replay izolat $size agenți · nu este istoricul Live")
        for(t in s.traces+s.extraTraces){appendLine("${t.agent}: ${t.number} · apropiat: ${t.distance.nearest.joinToString()} · Δ ${t.distance.offsets.joinToString{if(it>0)"+$it" else "$it"}}\nTraseu: ${t.path.joinToString(" → ")}\n${t.factorTrace}\nΔ pondere ${fmt(t.weightDelta)} · Δ muchii ${t.edgeDeltas.joinToString("; ")}")}
    }
}
