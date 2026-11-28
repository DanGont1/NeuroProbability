package com.neuroprobability

import kotlin.random.Random
import kotlin.math.*

enum class Game(val size:Int,val drawn:Int) { LOTTO(49,6), EURO(50,5) }
data class Decision(val number:Int,val path:List<Int>)
class Agent(val id:Int, val size:Int, private val rng:Random) {
    val weights = DoubleArray(size){1.0}
    val edges = Array(size){DoubleArray(size){1.0}}
    var hits=0; private set
    var rounds=0; private set
    var last:Decision?=null; private set
    val rate get() = if(rounds==0) 0.0 else hits.toDouble()/rounds
    fun select(excluded:Set<Int>, shared:DoubleArray):Decision {
        val available=(0 until size).filter{it+1 !in excluded}
        var node=available.random(rng)
        val path=mutableListOf(node+1)
        repeat(5) {
            val scores=available.map { n -> (0.25+weights[n]*0.75)*edges[node][n]*(0.85+0.15*shared[n]) }
            var ticket=rng.nextDouble()*scores.sum()
            var idx=scores.lastIndex
            for(i in scores.indices){ticket-=scores[i]; if(ticket<=0){idx=i;break}}
            node=available[idx];path.add(node+1)
        }
        return Decision(node+1,path).also{last=it}
    }
    fun learn(draw:Set<Int>) {
        val d=last ?: error("No decision")
        val hit=d.number in draw
        rounds++; if(hit) hits++
        val delta=if(hit) 0.10 else -0.025
        for(i in weights.indices) weights[i]=1+(weights[i]-1)*0.995
        weights[d.number-1]=(weights[d.number-1]+delta).coerceIn(0.5,2.0)
        for((a,b) in d.path.zipWithNext()) edges[a-1][b-1]=(edges[a-1][b-1]+delta).coerceIn(0.5,2.0)
    }
}
class Engine(val game:Game, seed:Int=Random.nextInt()) {
    private val rng=Random(seed)
    val agents=List(9){Agent(it+1,game.size,Random(rng.nextInt()))}
    var round=0; private set
    var lastDraw=emptySet<Int>(); private set
    var pending=false; private set
    fun propose():List<Decision> {
        check(!pending)
        val shared=DoubleArray(game.size){n->agents.map{it.weights[n]}.average()}
        val used=mutableSetOf<Int>()
        val decisions=agents.map{it.select(used,shared).also{d->used.add(d.number)}}
        pending=true;return decisions
    }
    fun evaluate(draw:Set<Int>) {
        check(pending);require(draw.size==game.drawn && draw.all{it in 1..game.size})
        agents.forEach{it.learn(draw)};lastDraw=draw.toSet();round++;pending=false
    }
    fun simulate(){propose();evaluate((1..game.size).shuffled(rng).take(game.drawn).toSet())}
}
