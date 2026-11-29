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
        for(n in d.path.distinct().filter{it!=d.number}) {
            val local=0.025*gain*((if(n in draw)1.0 else 0.0)-draw.size.toDouble()/size)/sqrt(1.0+rounds/100.0)
            weights[n-1]=(weights[n-1]+local).coerceIn(0.5,2.0)
        }
        for((a,b) in d.path.zipWithNext().distinct()) {
            val local=0.04*gain*((if(b in draw)1.0 else 0.0)-draw.size.toDouble()/size)/sqrt(1.0+rounds/100.0)
            edges[a-1][b-1]=(edges[a-1][b-1]+0.35*delta+local).coerceIn(0.5,2.0)
        }
    }
}
class Engine(val game:Game, seed:Int=Random.nextInt()) {
    private val rng=Random(seed)
    val collective=CollectiveMemory(game)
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
    internal fun retire(agent:Agent){check(!pending);require(agents.size>1&&agents.remove(agent));collective.retire(agent);agents.forEachIndexed{i,a->a.id=i+1}}
    /** New generation inherits validated parameters, not historical success counters. */
    fun installValidated(trained:Engine){require(game==trained.game&&!pending&&!trained.pending&&Research.health(trained).isEmpty());val replacement=trained.agents.mapIndexed{i,parent->Agent(i+1,game.size,Random(rng.nextInt())).also{it.adopt(parent)}};agents.clear();agents.addAll(replacement)}
    fun adopt(trained:Engine){require(game==trained.game&&!pending&&!trained.pending&&round==0);resize(trained.agents.size);agents.zip(trained.agents).forEach{(a,b)->a.adopt(b)};collective.inherit(trained.collective,trained.agents,agents)}
    fun save(out:OutputStream){DataOutputStream(out).apply{writeInt(9);writeInt(game.ordinal);writeInt(round);writeInt(lastDraw.size);lastDraw.forEach{writeInt(it)};writeInt(agents.size);agents.forEach{it.save(this)};writeBoolean(pending);agents.forEach{writeUTF(it.stableId);it.saveRecent(this)};collective.save(this);flush()}}
    companion object {const val MAX_RECORD_AGENTS=256 // defensive deserialization limit, not a population target
        fun restore(source:InputStream):Engine {val input=DataInputStream(source);val version=input.readInt();require(version==2||version==5||version==6||version==7||version==8||version==9);val e=Engine(Game.values()[input.readInt()]);e.round=input.readInt().also{require(it>=0)};e.lastDraw=List(input.readInt().also{require(it==0||it==e.game.drawn)}){input.readInt().also{require(it in 1..e.game.size)}}.toSet();require(e.lastDraw.isEmpty()||e.lastDraw.size==e.game.drawn);val count=input.readInt();require(count in 1..MAX_RECORD_AGENTS);e.resize(count);e.agents.forEach{it.load(input,version)};if(version>=6)e.pending=input.readBoolean();if(version>=7){e.agents.forEach{it.stableId=java.util.UUID.fromString(input.readUTF()).toString();if(version>=8)it.loadRecent(input)};require(e.agents.map{it.stableId}.distinct().size==count)};if(version>=9)e.collective.load(input);require(Research.health(e).isEmpty()){ "Memorie invalidă" };return e}}
    var round=0; private set
    var lastDraw=emptySet<Int>(); private set
    var pending=false; private set
    fun propose(profile:Profile?=null):List<Decision> {
        check(!pending)
        val shared=DoubleArray(game.size){n->agents.sumOf{it.weights[n]}/agents.size}
        val matrix=profile?.matrix();val used=mutableSetOf<Int>()
        val decisions=agents.mapIndexed{i,a->if(used.size==game.size)used.clear();a.select(used,shared,matrix).also{d->used.add(d.number)}}
        pending=true;return decisions
    }
    fun evaluate(draw:Set<Int>) {
        check(pending);require(draw.size==game.drawn && draw.all{it in 1..game.size})
        agents.forEach{it.learn(draw)};collective.observe(agents,draw);lastDraw=draw.toSet();round++;pending=false
    }
    fun simulate(){propose();evaluate((1..game.size).shuffled(rng).take(game.drawn).toSet())}
}

/** Evidence from already revealed draws only. Counts once per directed edge per round.
 * NC is a bounded diagnostic credit, not currency, and not a probability estimate. */
class CollectiveMemory(private val game:Game) {
    data class Member(var credit:Double=1000.0,var rounds:Int=0,var hits:Int=0,var pathHits:Int=0,var sent:Int=0,var received:Int=0,var parent:String="",var retired:Boolean=false,val offsets:IntArray=IntArray(101),var inheritedHits:Int=0,var inheritedRounds:Int=0)
    private val members=linkedMapOf<String,Member>()
    private val visits=Array(game.size){IntArray(game.size)}
    private val successes=Array(game.size){IntArray(game.size)}
    val messages=mutableListOf<String>()
    var rounds=0;private set
    private val base=game.drawn.toDouble()/game.size
    fun member(a:Agent):Member=members[a.stableId]?:Member()
    private fun entry(a:Agent):Member=members.getOrPut(a.stableId){Member()}
    fun archiveCount()=members.values.count{it.retired}
    fun birth(parent:Agent,child:Agent){val p=entry(parent);p.credit=(p.credit-75).coerceAtLeast(0.0);entry(child).parent=parent.stableId;trim()}
    fun retire(a:Agent){entry(a).retired=true;trim()}
    private fun trim(){while(members.size>4096){val id=members.entries.firstOrNull{it.value.retired}?.key?:break;members.remove(id)}}
    private fun rate(u:Int,v:Int):Double=(successes[u][v]+12*base)/(visits[u][v]+12.0)
    fun edgeEvidence(u:Int,v:Int):Pair<Int,Int> = visits[u-1][v-1] to successes[u-1][v-1]
    fun observe(agents:List<Agent>,draw:Set<Int>){
        val paths=agents.map{it to checkNotNull(it.last)}
        val byNode=Array(game.size){mutableListOf<Pair<Agent,Int>>()}
        val terminal=HashSet<Int>()
        messages.clear()
        for((a,d) in paths){
            val m=entry(a);m.rounds++;val hit=d.number in draw;if(hit)m.hits++
            m.pathHits+=d.path.distinct().count{it in draw}
            val gap=draw.minOf{abs(d.number-it)};draw.filter{abs(d.number-it)==gap}.forEach{m.offsets[50+d.number-it]++}
            m.credit=(m.credit+100*((if(hit)1.0 else 0.0)-base)).coerceIn(0.0,100000.0)
            for((u,v) in d.path.zipWithNext().distinct()){byNode[u-1].add(a to v);val key=(u-1)*game.size+v-1;terminal.add(key)}
        }
        // Compare peers at the same origin. Prior evidence only; today's exact result cannot authorize a transfer by itself.
        for((a,d) in paths){
            var transferred=false
            for((u,v) in d.path.zipWithNext().distinct()){
                val own=rate(u-1,v-1)
                val donor=byNode[u-1].asSequence().filter{(b,w)->b!==a&&w!=v&&visits[u-1][w-1]>=20&&rate(u-1,w-1)>maxOf(base,own)+0.04}.maxByOrNull{(_,w)->rate(u-1,w-1)}?:continue
                val (b,w)=donor
                val target=b.edges[u-1][w-1];a.edges[u-1][w-1]=(0.99*a.edges[u-1][w-1]+0.01*target).coerceIn(0.5,2.0)
                entry(a).received++;entry(b).sent++
                fun offsets(n:Int):String {val gap=draw.minOf{abs(n-it)};return draw.filter{abs(n-it)==gap}.sorted().joinToString("/"){x->val diff=n-x;if(diff>0)"+$diff" else "$diff"}}
                if(messages.size<64)messages.add("${a.stableId.take(8)} ← ${b.stableId.take(8)} · nod $u: $v / $w · Δ ${offsets(d.number)} / ${offsets(checkNotNull(b.last).number)} · dovezi anterioare ${visits[u-1][w-1]}")
                transferred=true;break
            }
            // No direct credit for a numerical near miss or for sending a message.
            if(!transferred) Unit
        }
        // A shared edge may occur many times: count one observation per draw, fractional hit avoided by using destination itself.
        for(key in terminal){val u=key/game.size;val v=key%game.size;visits[u][v]++;if(v+1 in draw)successes[u][v]++}
        rounds++;trim()
    }
    fun council(agents:List<Agent>):List<Agent>{
        val ready=agents.filter{it.window(100).second>=25||member(it).inheritedRounds>=25}
        if(ready.isEmpty())return agents
        fun evidence(a:Agent):Double {
            val(h,n)=a.window(100);val m=member(a)
            if(n>=25)return (h-n*base)/sqrt(n*base*(1-base))
            // Historical evidence influences the first Live council, without incrementing Live counters.
            val k=minOf(25.0,m.inheritedRounds.toDouble());val prior=if(m.inheritedRounds==0)base else m.inheritedHits.toDouble()/m.inheritedRounds
            return (h+k*prior-(n+k)*base)/sqrt((n+k)*base*(1-base))
        }
        val ranked=ready.sortedByDescending{evidence(it)}
        val chosen=mutableListOf<Agent>();val target=ceil(sqrt(ready.size.toDouble())).toInt().coerceAtLeast(2)
        for(a in ranked){if(chosen.size>=target)break;if(chosen.none{b->a.strategy.indices.map{abs(a.strategy[it]-b.strategy[it])}.average()<0.03})chosen.add(a)}
        return chosen.ifEmpty{ranked.take(1)}
    }
    fun inherit(source:CollectiveMemory,old:List<Agent>,new:List<Agent>){
        for(i in visits.indices){source.visits[i].copyInto(visits[i]);source.successes[i].copyInto(successes[i])};rounds=source.rounds;members.clear();messages.clear()
        old.zip(new).forEach{(a,b)->val m=entry(b);m.parent=a.stableId;val(h,n)=a.window(100);m.inheritedHits=h;m.inheritedRounds=n}
    }
    fun save(out:DataOutputStream){out.writeInt(rounds);for(i in visits.indices)for(j in visits.indices){out.writeInt(visits[i][j]);out.writeInt(successes[i][j])};out.writeInt(members.size);for((id,m) in members){out.writeUTF(id);out.writeDouble(m.credit);out.writeInt(m.rounds);out.writeInt(m.hits);out.writeInt(m.pathHits);out.writeInt(m.sent);out.writeInt(m.received);out.writeUTF(m.parent);out.writeBoolean(m.retired);m.offsets.forEach{out.writeInt(it)};out.writeInt(m.inheritedHits);out.writeInt(m.inheritedRounds)};out.writeInt(messages.size);messages.forEach{out.writeUTF(it)}}
    fun load(input:DataInputStream){rounds=input.readInt();require(rounds>=0);for(i in visits.indices)for(j in visits.indices){val n=input.readInt();val h=input.readInt();require(n in 0..rounds&&h in 0..n);visits[i][j]=n;successes[i][j]=h};members.clear();val n=input.readInt();require(n in 0..4096);repeat(n){val id=java.util.UUID.fromString(input.readUTF()).toString();val m=Member(input.readDouble(),input.readInt(),input.readInt(),input.readInt(),input.readInt(),input.readInt(),input.readUTF(),input.readBoolean(),IntArray(101){input.readInt()},input.readInt(),input.readInt());require(m.inheritedRounds in 0..100&&m.inheritedHits in 0..m.inheritedRounds);require(m.credit.isFinite()&&m.credit in 0.0..100000.0&&m.rounds>=0&&m.hits in 0..m.rounds&&m.pathHits>=0&&m.sent>=0&&m.received>=0&&m.offsets.all{it>=0});require(m.parent.isEmpty()||runCatching{java.util.UUID.fromString(m.parent)}.isSuccess);require(members.put(id,m)==null)};messages.clear();val k=input.readInt();require(k in 0..64);repeat(k){messages.add(input.readUTF())}}
}
