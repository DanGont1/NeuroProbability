package com.neuroprobability

import kotlin.math.*

/** Internal map score, not a probability. Does not mutate an agent or evaluate a draw. */
object MapSets {
    data class SetChoice(val main:List<Int>,val extra:List<Int>,val score:Double)
    private data class Candidate(val values:List<Int>,val score:Double)
    private fun scores(agents:List<Agent>,features:Array<DoubleArray>):DoubleArray {
        require(agents.isNotEmpty());val size=agents.first().size
        return DoubleArray(size){i->
            val n=i+1
            agents.map{a->
                val d=checkNotNull(a.last);val f=features[i]
                val strategy=f.indices.sumOf{k->a.strategy[k]*f[k]}.coerceIn(-2.0,2.0)
                val incoming=d.path.dropLast(1).map{a.edges[it-1][i]}.average()
                val vote=if(d.number==n) 1.0 else 0.0
                val visit=d.path.count{it==n}/d.path.size.toDouble()
                val reliability=if(a.rounds==0)1.0 else (0.75+a.rate).coerceIn(0.75,1.75)
                reliability*(ln(a.weights[i])+0.35*ln(incoming)+0.40*strategy+0.85*vote+0.35*visit)
            }.average()
        }
    }
    // Bounded beam over the entire mapped domain, rather than only final votes.
    private fun candidates(scores:DoubleArray,count:Int,filter:Boolean):List<Candidate>{
        val width=512
        var beam=listOf(Candidate(emptyList(),0.0))
        repeat(count){step->
            beam=beam.flatMap{c->((c.values.lastOrNull()?:0)+1..scores.size-(count-step-1)).map{n->Candidate(c.values+n,c.score+scores[n-1])}}
                .filter{step!=count-1||!filter||ExperimentTools.patterns(it.values).isEmpty()}
                .sortedByDescending{it.score}.take(width)
        }
        return beam
    }
    fun build(game:Game,engine:Engine,extra:ExtraPool,prior:List<Draw>,limit:Int,filter:Boolean):List<SetChoice>{
        require(limit in 1..100&&engine.game==game&&extra.game==game&&engine.pending)
        val profile=Profile(game,prior)
        val council=engine.collective.council(engine.agents)
        val mainScores=scores(council,profile.matrix())
        val windows=listOf(10,25,50,100,500,prior.size).distinct().filter{it>0}
        val categories=windows.map{w->(1..game.size).map{n->temperature(profile.count(n,w),minOf(w,prior.size),game.drawn.toDouble()/game.size)}}
        // Soft distribution diagnostic: compare category proportions to available domain, not a hard hot/cold quota.
        fun balance(values:List<Int>):Double {
            if(!filter||categories.isEmpty())return 0.0
            val thermal=categories.map{cats->cats.distinct().sumOf{c->abs(values.count{cats[it-1]==c}/values.size.toDouble()-cats.count{it==c}/cats.size.toDouble())}}.average()
            val parity=abs(values.count{it%2==0}/values.size.toDouble()-(game.size/2).toDouble()/game.size)
            val intervals=(0..4).sumOf{k->abs(values.count{(it-1)*5/game.size==k}/values.size.toDouble()-(1..game.size).count{(it-1)*5/game.size==k}/game.size.toDouble())}
            return 0.04*thermal+0.02*parity+0.02*intervals
        }
        val extraRows=prior.filter{extra.eligible(it)}.map{d->if(game==Game.LOTTO)d.extra.map{it+1}.toSet()else d.extra}
        val extraScores=scores(extra.agents,NumberProfile(extra.size,extra.agents.size,extraRows).matrix())
        val main=candidates(mainScores,game.drawn,filter).toMutableList()
        val aux=candidates(extraScores,extra.agents.size,false)
        // Defensive completion if a narrow beam ever retains too few distinct sets.
        if(main.size<limit){val seen=main.map{it.values}.toMutableSet();for(v in RecordedSets.build((1..game.size).toList(),game.drawn,100,filter)){if(seen.add(v))main.add(Candidate(v,v.sumOf{mainScores[it-1]}));if(main.size>=limit)break}}
        require(main.size>=limit&&aux.isNotEmpty()){"Combinatii eligibile insuficiente"}
        val balanceCosts=main.associate{it.values to balance(it.values)}
        val mainUse=IntArray(game.size+1);val extraUse=IntArray(extra.size+1);val result=mutableListOf<SetChoice>()
        repeat(limit){
            // Greedy diversification: small explicit reuse penalty; retain original score for reporting.
            val m=main.maxByOrNull{c->c.score/game.drawn-0.045*c.values.sumOf{mainUse[it]}/game.drawn-balanceCosts.getValue(c.values)}!!
            val e=aux.maxByOrNull{c->c.score/extra.agents.size-0.065*c.values.sumOf{extraUse[it]}/extra.agents.size}!!
            main.remove(m);m.values.forEach{mainUse[it]++};e.values.forEach{extraUse[it]++}
            result.add(SetChoice(m.values,e.values.map{extra.display(it)},(m.score/game.drawn+e.score/extra.agents.size)/2))
        }
        return result
    }
}
