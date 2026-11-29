package com.neuroprobability

import kotlin.random.Random
import kotlin.math.*
import java.io.*

enum class Game(val size:Int,val drawn:Int) { LOTTO(49,6), EURO(50,5) }
data class Decision(val number:Int,val path:List<Int>):Serializable
class Agent(id:Int, val size:Int, private val rng:Random) {
    var id:Int=id; internal set
    var stableId: String = java.util.UUID.randomUUID().toString(); internal set
    val weights = DoubleArray(size){1.0}
    val edges = Array(size){DoubleArray(size){1.0}}
    val strategy=DoubleArray(8){rng.nextDouble(-0.15,0.15)}
    private var features:Array<DoubleArray>?=null
    var hits=0; private set
    var rounds=0; private set
    var last:Decision?=null; private set
    val rate get() = if(rounds==0) 0.0 else hits.toDouble()/rounds
    private val recent = mutableListOf<Boolean>()
    fun window(n:Int):Pair<Int,Int>{require(n>0);val values=recent.takeLast(n);return values.count{it} to values.size}
    fun learningGain():Double{val (shortHits,shortN)=window(25);val (mediumHits,mediumN)=window(100);if(shortN<25||mediumN<50)return 1.0;return (1.0+2.0*(mediumHits.toDouble()/mediumN-shortHits.toDouble()/shortN)).coerceIn(0.75,1.25)}
    internal fun saveRecent(out:DataOutputStream){out.writeInt(recent.size);recent.forEach{out.writeBoolean(it)}}
    internal fun loadRecent(input:DataInputStream){val n=input.readInt();require(n in 0..minOf(100,rounds));recent.clear();repeat(n){recent.add(input.readBoolean())};require(recent.count{it}<=hits&&recent.count{!it}<=rounds-hits)}
    fun select(excluded:Set<Int>, shared:DoubleArray, profile:Array<DoubleArray>?=null):Decision {
        features=profile
        val available=(0 until size).filter{it+1 !in excluded}
        var node=available.random(rng)
        val path=mutableListOf(node+1)
        repeat(5) {
            val scores=available.map { n -> (0.25+weights[n]*0.75)*edges[node][n]*(0.85+0.15*shared[n])*exp((profile?.get(n)?.let{f->f.indices.sumOf{strategy[it]*f[it]}} ?: 0.0).coerceIn(-2.0,2.0)) }
            var ticket=rng.nextDouble()*scores.sum()
            var idx=scores.lastIndex
            for(i in scores.indices){ticket-=scores[i]; if(ticket<=0){idx=i;break}}
            node=available[idx];path.add(node+1)
        }
        return Decision(node+1,path).also{last=it}
    }
    fun decisionTrace():String {
        val d=last ?: return "—"
        val f=features?.get(d.number-1)
        val contributions=f?.indices?.map{strategy[it]*f[it]}.orEmpty()
        fun values(v:Iterable<Double>)=v.joinToString(","){(round(it*1000.0)/1000.0).toString()}
        return "număr intern=${d.number}; traseu=${d.path.joinToString("→")}; pondere=${values(listOf(weights[d.number-1]))}; strategie=${values(strategy.asIterable())}; caracteristici=${values(f?.asIterable() ?: emptyList())}; contribuții=${values(contributions)}"
    }
    fun adopt(parent:Agent){require(size==parent.size);parent.weights.copyInto(weights);for(i in edges.indices)parent.edges[i].copyInto(edges[i]);parent.strategy.copyInto(strategy)}
    internal fun save(out:DataOutputStream) {
        strategy.forEach{out.writeDouble(it)}
        out.writeInt(hits);out.writeInt(rounds)
        weights.forEach{out.writeDouble(it)}; edges.forEach{row->row.forEach{out.writeDouble(it)}}
        val path=last?.path.orEmpty();out.writeInt(path.size);path.forEach{out.writeInt(it)}
        out.writeBoolean(features!=null);features?.forEach{row->row.forEach{out.writeDouble(it)}}
    }
    internal fun load(input:DataInputStream,version:Int) {
        if(version>=5)for(i in strategy.indices)strategy[i]=input.readDouble()
        hits=input.readInt();rounds=input.readInt();require(rounds>=0&&hits in 0..rounds)
        for(i in weights.indices) weights[i]=input.readDouble()
        for(row in edges) for(i in row.indices) row[i]=input.readDouble()
        val pathSize=input.readInt();require(pathSize in 0..6);val path=List(pathSize){input.readInt().also{require(it in 1..size)}};last=path.lastOrNull()?.let{Decision(it,path)};if(version>=6 && input.readBoolean())features=Array(size){DoubleArray(8){input.readDouble()}}
    }
    fun learn(draw:Set<Int>) {
        val d=last ?: error("No decision")
        val hit=d.number in draw
        val gain=learningGain();rounds++; if(hit) hits++;recent.add(hit);if(recent.size>100)recent.removeAt(0)
        features?.get(d.number-1)?.let{f->for(i in strategy.indices)strategy[i]=(strategy[i]*0.999+0.025*gain*((if(hit)1.0 else 0.0)-draw.size.toDouble()/size)*f[i]).coerceIn(-0.8,0.8)}
        features=null
        val delta=(if(hit) 0.10 else -0.025)*gain/sqrt(1.0+rounds/100.0)
        for(i in weights.indices) weights[i]=1+(weights[i]-1)*0.995
        weights[d.number-1]=(weights[d.number-1]+delta).coerceIn(0.5,2.0)
        for((a,b) in d.path.zipWithNext().distinct()) edges[a-1][b-1]=(edges[a-1][b-1]+delta).coerceIn(0.5,2.0)
    }
}
class Engine(val game:Game, seed:Int=Random.nextInt()) {
    private val rng=Random(seed)
    val agents=MutableList(9){Agent(it+1,game.size,Random(rng.nextInt()))}
    /** Legacy manual controls. The adaptive controller uses resize instead. */
    fun expand(){if(agents.size<81)resize(minOf(81,agents.size*3))}
    fun contract(){if(agents.size>9)resize(maxOf(9,agents.size/3))}
    fun resize(count:Int){
        check(!pending);require(count in 1..MAX_RECORD_AGENTS)
        if(count<agents.size){agents.subList(count,agents.size).clear()}
        else if(count>agents.size){val parents=agents.toList();while(agents.size<count){val parent=parents[(agents.size-parents.size)%parents.size];addChild(parent)}}
        agents.forEachIndexed{i,a->a.id=i+1}
    }
    internal fun addChild(parent:Agent){
        check(!pending);require(agents.size<MAX_RECORD_AGENTS)
        val child=Agent(agents.size+1,game.size,Random(rng.nextInt()))
        for(n in child.weights.indices){child.weights[n]=(1+(parent.weights[n]-1)*0.5).coerceIn(0.5,2.0);for(m in child.weights.indices)child.edges[n][m]=1+(parent.edges[n][m]-1)*0.5}
        for(k in child.strategy.indices)child.strategy[k]=parent.strategy[k]*0.5+child.strategy[k]*0.5
        agents.add(child)
    }
    internal fun retire(agent:Agent){check(!pending);require(agents.size>1&&agents.remove(agent));agents.forEachIndexed{i,a->a.id=i+1}}
    /** New generation inherits validated parameters, not historical success counters. */
    fun installValidated(trained:Engine){require(game==trained.game&&!pending&&!trained.pending&&Research.health(trained).isEmpty());val replacement=trained.agents.mapIndexed{i,parent->Agent(i+1,game.size,Random(rng.nextInt())).also{it.adopt(parent)}};agents.clear();agents.addAll(replacement)}
    fun adopt(trained:Engine){require(game==trained.game&&!pending&&!trained.pending&&round==0);resize(trained.agents.size);agents.zip(trained.agents).forEach{(a,b)->a.adopt(b)}}
    fun save(out:OutputStream){DataOutputStream(out).apply{writeInt(8);writeInt(game.ordinal);writeInt(round);writeInt(lastDraw.size);lastDraw.forEach{writeInt(it)};writeInt(agents.size);agents.forEach{it.save(this)};writeBoolean(pending);agents.forEach{writeUTF(it.stableId);it.saveRecent(this)};flush()}}
    companion object {const val MAX_RECORD_AGENTS=256 // defensive deserialization limit, not a population target
        fun restore(source:InputStream):Engine {val input=DataInputStream(source);val version=input.readInt();require(version==2||version==5||version==6||version==7||version==8);val e=Engine(Game.values()[input.readInt()]);e.round=input.readInt().also{require(it>=0)};e.lastDraw=List(input.readInt().also{require(it==0||it==e.game.drawn)}){input.readInt().also{require(it in 1..e.game.size)}}.toSet();require(e.lastDraw.isEmpty()||e.lastDraw.size==e.game.drawn);val count=input.readInt();require(count in 1..MAX_RECORD_AGENTS);e.resize(count);e.agents.forEach{it.load(input,version)};if(version>=6)e.pending=input.readBoolean();if(version>=7){e.agents.forEach{it.stableId=java.util.UUID.fromString(input.readUTF()).toString();if(version>=8)it.loadRecent(input)};require(e.agents.map{it.stableId}.distinct().size==count)};require(Research.health(e).isEmpty()){ "Memorie invalidă" };return e}}
    var round=0; private set
    var lastDraw=emptySet<Int>(); private set
    var pending=false; private set
    fun propose(profile:Profile?=null):List<Decision> {
        check(!pending)
        val shared=DoubleArray(game.size){n->agents.sumOf{it.weights[n]}/agents.size}
        val matrix=profile?.matrix();val used=mutableSetOf<Int>()
        val decisions=agents.mapIndexed{i,a->if(agents.size>game.size&&i%27==0)used.clear();a.select(used,shared,matrix).also{d->used.add(d.number)}}
        pending=true;return decisions
    }
    fun evaluate(draw:Set<Int>) {
        check(pending);require(draw.size==game.drawn && draw.all{it in 1..game.size})
        agents.forEach{it.learn(draw)};if(round%25==24){val best=agents.maxByOrNull{it.rate}!!;for(a in agents)if(a!==best && a.rate<best.rate)for(i in a.strategy.indices)a.strategy[i]=(a.strategy[i]*0.98+best.strategy[i]*0.02)};lastDraw=draw.toSet();round++;pending=false
    }
    fun simulate(){propose();evaluate((1..game.size).shuffled(rng).take(game.drawn).toSet())}
}
