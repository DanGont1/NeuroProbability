package com.neuroprobability

import kotlin.math.*

/** Chronological experiment: mutable population in warm-up, locked topology in validation.
 * All choices are based on data already revealed; newest draw is scored only after selection.
 * The result is a research comparison, not a probability estimate. */
object AdaptivePopulation {
    data class Report(val result:EvolutionSandbox.Result,val description:String)
    data class Change(val before:Int,val after:Int,val retired:List<String>,val born:List<String>,val reason:String)
    private data class Evidence(var rounds:Int=0,var hits:Int=0,var near:Int=0,var pathHits:Int=0) {
        fun rate()=if(rounds==0)0.0 else hits.toDouble()/rounds
    }
    /** Resource guard: budget depends on free JVM heap and measured per-agent structure estimate.
     * Serialization guard protects imported data; it is not a desired population size. */
    fun deviceBudget(game:Game,incumbent:Int):Int {
        val r=Runtime.getRuntime();val free=(r.maxMemory()-(r.totalMemory()-r.freeMemory())).coerceAtLeast(0L)
        val perAgent= maxOf(128L*1024,game.size.toLong()*game.size*8*6)
        return (free/5/perAgent-incumbent).coerceIn(0L,Engine.MAX_RECORD_AGENTS.toLong()).toInt()
    }
    private fun similarity(a:Agent,b:Agent):Double {
        val strategy=a.strategy.indices.sumOf{abs(a.strategy[it]-b.strategy[it])}/a.strategy.size
        val nodes=a.weights.indices.sumOf{abs(a.weights[it]-b.weights[it])}/a.size
        var edges=0.0;var k=0
        for(i in 0 until a.size step 5)for(j in 0 until a.size step 5){edges+=abs(a.edges[i][j]-b.edges[i][j]);k++}
        return strategy+nodes+edges/maxOf(1,k)
    }
    /** Low-performing redundant agents may retire; new agents inherit distinct strong peers.
     * Exact hit rates drive selection; near misses and traversal hits are separately reported. */
    private fun rebalance(e:Engine,ev:Map<String,Evidence>,budget:Int):Change {
        val before=e.agents.size;val retired=mutableListOf<String>();val born=mutableListOf<String>()
        val ready=e.agents.filter{(ev[it.stableId]?.rounds?:0)>=25}
        if(ready.size<2)return Change(before,before,retired,born,"Date insuficiente")
        val base=e.game.drawn.toDouble()/e.game.size
        val ranked=ready.sortedByDescending{ev.getValue(it.stableId).rate()}
        val elite=ranked.take(maxOf(1,ranked.size/3))
        val weak=ranked.asReversed().filter{a->ev.getValue(a.stableId).rate()<base-0.02&&elite.any{b->a!==b&&similarity(a,b)<0.20}}
        // Retire one redundant weak agent per review; keep the minimum useful coverage.
        if(e.agents.size>e.game.drawn&&weak.isNotEmpty()){
            val a=weak.first();retired.add(a.stableId);e.retire(a)
        }
        // Transfer small amounts of experience only from better-performing, sufficiently distinct peers.
        for(a in ready.filter{it in e.agents}){
            val donor=elite.filter{it!==a&&it in e.agents&&ev.getValue(it.stableId).rate()>ev.getValue(a.stableId).rate()+0.02}.maxByOrNull{similarity(a,it)}?:continue
            for(i in a.strategy.indices)a.strategy[i]=(0.98*a.strategy[i]+0.02*donor.strategy[i]).coerceIn(-0.8,0.8)
            // Transfer edges used on the donor's latest route, not the entire map.
            donor.last?.path?.zipWithNext()?.distinct()?.forEach{(u,v)->a.edges[u-1][v-1]=(0.98*a.edges[u-1][v-1]+0.02*donor.edges[u-1][v-1]).coerceIn(0.5,2.0)}
        }
        val lowCoverage=ready.map{ev.getValue(it.stableId).rate()}.average()<base
        val spread=elite.flatMap{a->elite.filter{it!==a}.map{similarity(a,it)}}.average().let{if(it.isFinite())it else 0.0}
        if(e.agents.size<budget&&(lowCoverage||spread<0.18)){
            val parents=elite.filter{it in e.agents}.sortedByDescending{a->e.agents.filter{it!==a}.minOfOrNull{similarity(a,it)}?:0.0}
            // One child per sufficiently distinct elite, subject to resource headroom. No target count.
            val distinct=mutableListOf<Agent>()
            for(parent in parents){if(e.agents.size>=budget)break;if(distinct.any{similarity(parent,it)<0.12})continue;distinct.add(parent);e.addChild(parent);born.add(e.agents.last().stableId)}
        }
        return Change(before,e.agents.size,retired,born,"Reușite exacte, redundanță hartă, diversitate, comunicare selectivă"+(if(e.agents.size>=budget)" · buget resurse atins" else ""))
    }
    /** Review the actual population after every revealed result. */
    fun organic(e:Engine, actual:Set<Int>, history:List<String>, allowGrowth:Boolean=true):String {
        check(!e.pending)
        val before=e.agents.size
        val near=e.agents.count{a->a.last?.let{d->actual.minOf{abs(it-d.number)} in 1..2}==true}
        val traversed=e.agents.sumOf{a->a.last?.path?.distinct()?.count{it in actual}?:0}
        val base=e.game.drawn.toDouble()/e.game.size
        fun evidence(a:Agent,n:Int):Double {val(h,k)=a.window(n);return if(k==0)0.0 else (h-k*base)/sqrt(k*base*(1-base))}
        val ready=e.agents.filter{it.window(50).second>=25}
        val elite=ready.filter{evidence(it,50)>1.25}.sortedByDescending{evidence(it,50)}
        val retired=ready.filter{it.window(100).second>=50&&evidence(it,50)<-1.25&&evidence(it,100)<-1.5}.minByOrNull{evidence(it,100)}
        var death="—";var birth="—";var parentId="—";var shared=0
        if(retired!=null&&e.agents.size>1){death=retired.stableId;e.retire(retired)}
        // CollectiveMemory already exchanged evidence at shared nodes in this evaluation.
        shared=e.collective.messages.size
        val cooldown=history.takeLast(25).mapNotNull{Regex("părinte=([0-9a-f-]{36})").find(it)?.groupValues?.get(1)}.toSet()
        val parent=elite.firstOrNull{it in e.agents&&it.stableId !in cooldown&&it.last?.number in actual&&evidence(it,25)>0.5&&e.collective.member(it).credit>=75}
        if(allowGrowth&&parent!=null&&e.agents.size<Engine.MAX_RECORD_AGENTS&&deviceBudget(e.game,e.agents.size)>0){parentId=parent.stableId;e.addChild(parent);birth=e.agents.last().stableId;e.collective.birth(parent,e.agents.last())}
        return "Populație $before → ${e.agents.size}; născut=$birth; părinte=$parentId; retras=$death; comunicări=$shared; aproape ±1/2=$near; noduri reale=$traversed"
    }

    fun validate(game:Game,rows:List<Draw>,incumbent:Int,budget:Int,seed:Int=7421,cancel:()->Boolean={false}):Report {
        require(incumbent in 1..Engine.MAX_RECORD_AGENTS);require(rows.zipWithNext().all{(a,b)->a.date<b.date})
        fun reject(reason:String)=Report(EvolutionSandbox.Result(incumbent,incumbent,0.0,0.0,false,null,reason),reason)
        if(rows.size<241)return reject("Minimum 241 extrageri pentru populația adaptivă")
        if(budget<incumbent)return reject("Resurse insuficiente pentru două rețele; memoria activă rămâne intactă")
        val cap=budget.coerceAtMost(Engine.MAX_RECORD_AGENTS)
        val sample=rows.takeLast(401);val train=sample.dropLast(1);val latest=sample.last();val warm=train.size-120
        val baseline=Engine(game,seed).also{it.resize(incumbent)};val candidate=Engine(game,seed).also{it.resize(incumbent)}
        val ev=mutableMapOf<String,Evidence>();val changes=mutableListOf<String>();val diffs=mutableListOf<Double>()
        val extra=ExtraPool(game,seed xor 0x1234)
        fun step(e:Engine,profile:Profile,row:Draw,collect:Boolean):Double {
            val decisions=e.propose(profile)
            if(collect)for((i,a) in e.agents.withIndex()){
                val d=decisions[i];val v=ev.getOrPut(a.stableId){Evidence()};v.rounds++;if(d.number in row.numbers)v.hits++
                val gap=row.numbers.minOf{abs(d.number-it)};if(gap in 1..2)v.near++;v.pathHits+=d.path.distinct().count{it in row.numbers}
            }
            val rate=decisions.count{it.number in row.numbers}.toDouble()/decisions.size;e.evaluate(row.numbers);return rate
        }
        for(i in train.indices){
            if(cancel())return reject("Validare întreruptă; nicio modificare")
            val prior=train.subList(0,i);val profile=Profile(game,prior);val row=train[i]
            val a=step(baseline,profile,row,false);val b=step(candidate,profile,row,true)
            if(extra.eligible(row)){extra.propose(prior);extra.evaluate(row.extra)}
            if(i<warm&&(i+1)%25==0&&i>=49){
                val c=rebalance(candidate,ev,cap)
                changes.add("${row.date}: ${c.before} → ${c.after}; născuți ${c.born.size}, retrași ${c.retired.size}; ${c.reason}")
                ev.clear()
            }
            if(i>=warm)diffs.add(b-a)
        }
        val first=diffs.take(60).average();val second=diffs.takeLast(60).average()
        val accepted=first>0.02&&second>0.02&&Research.health(candidate).isEmpty()
        // The last draw is never used to choose the population. Freeze its path and then calibrate.
        val profile=Profile(game,train);val a=baseline.propose(profile);val b=candidate.propose(profile)
        val hitsA=a.count{it.number in latest.numbers};val hitsB=b.count{it.number in latest.numbers}
        val mapLines=b.mapIndexed{i,d->val distance=NetworkComparison.distance(d.number,latest.numbers);"A${i+1}: ${d.number}; Δ ${distance.offsets.joinToString()}; traseu ${d.path.joinToString("→")}; noduri reale ${d.path.distinct().filter{it in latest.numbers}.joinToString().ifEmpty{"—"}}"}
        baseline.evaluate(latest.numbers);candidate.evaluate(latest.numbers)
        val near=ev.values.sumOf{it.near};val path=ev.values.sumOf{it.pathHits}
        fun pct(x:Double)="%.2f".format(java.util.Locale.US,x*100)
        val reason="Populație adaptivă: $incumbent → ${candidate.agents.size} · Δ60/60 ${pct(first)} / ${pct(second)} pp · ${if(accepted)"acceptată experimental" else "respinsă; configurația păstrată"}"
        val desc=buildString{
            appendLine(reason);appendLine("Antrenament până la ${train.last().date}; calibrare separată ${latest.date}; buget curent $cap; prag de siguranță pentru fișiere ${Engine.MAX_RECORD_AGENTS}.")
            appendLine("Ultima extragere: referință $hitsA/$incumbent, alternativă $hitsB/${candidate.agents.size}.")
            appendLine("Apropiere ±1/2 (diagnostic): $near; noduri reale traversate: $path în ultima fereastră de observație. Nu sunt reușite exacte.")
            appendLine("Evoluție în antrenament:");changes.forEach{appendLine(it)};appendLine("Trasee alternative înainte de calibrare:");mapLines.take(12).forEach{appendLine(it)}
        }
        return Report(EvolutionSandbox.Result(incumbent,candidate.agents.size,first,second,accepted,if(accepted)candidate else null,reason),desc)
    }
}
