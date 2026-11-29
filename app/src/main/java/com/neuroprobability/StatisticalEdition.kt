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
    data class Interval(val count:Int,val mean:Double?,val median:Double?,val max:Int?)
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
        val thermalWindow=25
        val thermalSamples=window-thermalWindow
        private val structureCategories=(1..49).associateWith{n->temperature(draws.takeLast(thermalWindow).count{n in it.numbers},thermalWindow,BASE)}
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
                if(i>=thermalWindow){val prior=draws.subList(i-thermalWindow,i);val before=categories.map{cat->nums.count{n->temperature(prior.count{n in it.numbers},thermalWindow,BASE)==cat}};bump(compositions,before)}
                bump(odds,s.odd);bump(lows,s.low);bump(sums,s.sumBand);bump(consecutive,s.consecutive);if(i>0)bump(repetitions,s.repeated)
                for(n in 1..49){val hit=n in d.numbers;val last=previousHits[n];val gap=if(last<0)-1 else i-last-1
                    if(gap>=0){val b=bin(gap);gapTrials[n][b]++;if(hit)gapHits[n][b]++}
                    if(i>=10){val recent=draws.subList(i-10,i).count{n in it.numbers}/10.0;val long=running[n]/i.toDouble();val signs=listOf(if(long>=BASE)1 else 0,if(recent>=long)1 else 0,if(gap>=8)1 else 0)
                        for(f in 0..2){if(f==2&&gap<0)continue;val k=signs[f];featureTrials[f][k]++;if(hit)featureHits[f][k]++}}
                    if(hit){previousHits[n]=i;running[n]++}
                }
            }
        }
        fun structureCategory(n:Int)=structureCategories.getValue(n)
        fun interval(n:Int):Interval{val positions=draws.indices.filter{n in draws[it].numbers};val gaps=positions.zipWithNext{a,b->b-a-1}.sorted();val k=gaps.size;return Interval(k,if(k==0)null else gaps.average(),if(k==0)null else (gaps[(k-1)/2]+gaps[k/2])/2.0,gaps.lastOrNull())}
        fun gapEvidence(n:Int):GapEvidence{val s=stats.getValue(n);val b=bin(s.gap);val own=Evidence(gapHits[n][b],gapTrials[n][b]);val pooled=Evidence((1..49).sumOf{gapHits[it][b]},(1..49).sumOf{gapTrials[it][b]});val shared=(pooled.hits+49*BASE)/(pooled.trials+49);val rate=(own.hits+20*shared)/(own.trials+20);return GapEvidence(own,pooled,rate,binNames[b])}
        fun featureEvidence(f:Int,positive:Boolean):Evidence{val k=if(positive)1 else 0;return Evidence(featureHits[f][k],featureTrials[f][k])}
        private fun scale(f:Int,w:Double):Double{if(w==0.0)return 0.0;val a=featureEvidence(f,w>0);val b=featureEvidence(f,w<0);val ar=(a.hits+49*BASE)/(a.trials+49);val br=(b.hits+49*BASE)/(b.trials+49);val support=min(a.trials,b.trials).toDouble();return (w*(1+(ar-br)/BASE*support/(support+100)).coerceIn(0.7,1.3)).coerceIn(-3.0,3.0)}
        fun effective(agent:Agent):Weights{val w=agent.weights;return Weights(scale(0,w.frequency),scale(1,w.recent),scale(2,w.absence),w.groups,w.shape)}
        fun shape(nums:List<Int>,previous:Set<Int> = draws.last().numbers):Shape{val ns=nums.sorted();return Shape(categories.map{cat->ns.count{structureCategories.getValue(it)==cat}},ns.count{it%2==1},ns.count{it<=24},ns.sum(),ns.zipWithNext().count{(a,b)->b==a+1},ns.count{it in previous})}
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
            fun shaped():List<Int>{val possible=topCompositions().take(6).filter{(v,_)->v.indices.all{i->structureCategories.values.count{it==categories[i]}>=v[i]}};if(possible.isEmpty())return sample();val v=possible[r.nextInt(possible.size)].first;return v.indices.flatMap{i->structureCategories.filterValues{it==categories[i]}.keys.toList().shuffled(r).take(v[i])}.sorted()}
            val candidates=(List(120){sample()}+List(60){(1..49).shuffled(r).take(6).sorted()}+List(60){shaped()}).distinct().map{ns->val s=shape(ns);val score=ns.map{scores.getValue(it)}.average()*0.6+w.groups*groupScore(ns).coerceIn(0.0,1.0)*0.6+w.shape*shapeScore(s);Triple(ns,s,score)}
            val first=candidates.maxByOrNull{it.third}!!
            val second=candidates.filter{it.first!=first.first}.maxByOrNull{it.third-0.25*it.first.count{n->n in first.first}}!!
            return Result(agent,listOf(first,second).map{(ns,s,score)->Ticket(ns,s,100*shapeScore(s),counts(s),score,ns.map{scores.getValue(it)})},w,candidates.size)
        }
    }
    data class SavedSet(val agent:Int,val index:Int,val numbers:List<Int>)
    data class SavedRound(val context:LocalDate,val window:Int,val created:String,val version:String,val sets:List<SavedSet>,val evaluated:LocalDate?=null,val actual:List<Int> = emptyList())
    fun capture(t:Table,results:List<Result>,created:String)=SavedRound(t.end,t.window,created,"3.9",results.flatMap{a->a.tickets.mapIndexed{i,b->SavedSet(a.agent.id,i+1,b.numbers)}})
    fun settle(journal:List<SavedRound>,rows:List<Draw>)=journal.map{r->if(r.evaluated!=null)r else rows.firstOrNull{it.date>r.context}?.let{r.copy(evaluated=it.date,actual=it.numbers.sorted())}?:r}
    fun record(journal:List<SavedRound>,round:SavedRound)=if(journal.any{it.context==round.context&&it.version==round.version})journal else (journal+round).sortedBy{it.context}
    fun encode(journal:List<SavedRound>)=journal.joinToString("\n"){r->listOf(r.context,r.window,r.created,r.version,r.evaluated?.toString().orEmpty(),r.actual.joinToString(","),r.sets.joinToString(";"){b->"${b.agent}:${b.index}:${b.numbers.joinToString(",")}"}).joinToString("|")}
    fun decode(raw:String):List<SavedRound> = raw.lineSequence().filter{it.isNotBlank()}.map{line->val p=line.split('|');require(p.size==7);SavedRound(LocalDate.parse(p[0]),p[1].toInt(),p[2],p[3],p[6].split(';').map{v->val q=v.split(':');SavedSet(q[0].toInt(),q[1].toInt(),q[2].split(',').map{it.toInt()})},p[4].takeIf{it.isNotEmpty()}?.let{LocalDate.parse(it)},p[5].split(',').filter{it.isNotEmpty()}.map{it.toInt()})}.toList()
    fun legacy(raw:String):SavedRound{val l=raw.lines().filter{it.isNotBlank()};return SavedRound(LocalDate.parse(l.first()),0,"necunoscut","3.8",l.drop(1).map{v->val q=v.split(':');SavedSet(q[0].toInt(),q[1].toInt(),q[2].split(',').map{it.toInt()})})}
    data class Ranking(val id:Int,val hist:List<Int>){val tickets get()=hist.sum();val hits get()=hist.indices.sumOf{it*hist[it]};val three get()=hist.drop(3).sum();val rate get()=if(tickets==0)0.0 else three.toDouble()/tickets}
    fun ranking(rounds:List<SavedRound>):List<Ranking>{val m=sortedMapOf<Int,IntArray>();for(r in rounds.filter{it.evaluated!=null})for(b in r.sets)m.getOrPut(b.agent){IntArray(7)}[b.numbers.count{it in r.actual}]++;return m.map{Ranking(it.key,it.value.toList())}.sortedWith(compareByDescending<Ranking>{it.rate}.thenByDescending{it.hits.toDouble()/it.tickets}.thenBy{it.id})}
    fun journalText(journal:List<SavedRound>,title:String="JURNAL SALVAT LOCAL · prima selecție pe dată de context și versiune"):String=buildString{appendLine(title);for(r in journal){appendLine("${r.context} · fereastră ${if(r.window==0)"necunoscută" else r.window.toString()} · capturat ${r.created} · v${r.version} · rezultat ${r.evaluated?:"în așteptare"} ${r.actual}");for(b in r.sets)appendLine("A${b.agent}.${b.index} ${b.numbers} ${if(r.evaluated==null)"" else "→ ${b.numbers.count{it in r.actual}}/6"}")}}
    data class Backtest(val rounds:List<SavedRound>,val control:List<SavedRound>,val window:Int){fun report():String=buildString{appendLine("TEST RETROSPECTIV · $window context · ${rounds.size} extrageri · profiluri curente, fără antrenament");appendLine("${rounds.first().evaluated} – ${rounds.last().evaluated} · nu este jurnal prospectiv");val base=ranking(control).associateBy{it.id};for(a in ranking(rounds)){val b=base.getValue(a.id);appendLine("A${a.id}: ${a.hits}/${a.tickets*6} exacte · 3+ ${a.three}/${a.tickets} · hist ${a.hist} | control ${b.hits}/${b.tickets*6} · 3+ ${b.three}/${b.tickets} · hist ${b.hist}")};appendLine(journalText(rounds,"DETALII RETROSPECTIVE"));appendLine(journalText(control,"CONTROL ALEATORIU RETROSPECTIV"))}}
    fun backtest(rows:List<Draw>,window:Int,count:Int,agents:List<Agent>,progress:(Int,Int)->Unit={_,_->}):Backtest{
        require(count in 1..100&&rows.size>=window+count);require(agents.isNotEmpty()&&agents.map{it.id}.distinct().size==agents.size);require(rows.zipWithNext().all{(a,b)->a.date<b.date});val out=mutableListOf<SavedRound>();val control=mutableListOf<SavedRound>();for(i in rows.size-count until rows.size){val t=Table(rows.subList(i-window,i),window);val result=rows[i];val r=capture(t,agents.map{t.generate(it)},"retrospectiv").copy(evaluated=result.date,actual=result.numbers.sorted());out.add(r);val random=Random((result.date.toEpochDay()*7919+71).toInt());control.add(r.copy(version="uniform",sets=r.sets.map{it.copy(numbers=(1..49).shuffled(random).take(6).sorted())}));progress(out.size,count)};return Backtest(out,control,window)
    }
    fun describeComposition(v:List<Int>)="FR ${v[0]} · R ${v[1]} · N ${v[2]} · C ${v[3]} · F ${v[4]}"
}

/** Read-only laboratory with independent V3.9 profiles. */
object DualStatisticalLab {
    val totals = listOf(200,300,500)
    private val windows = listOf(50,100)
    data class Outcome(val summary:String,val rounds:Int,val start:LocalDate,val end:LocalDate)
    private fun obj(vararg p:Pair<String,Any?>):Map<String,Any?> = linkedMapOf(*p)
    private fun weights(w:StatisticalEdition.Weights)=listOf("frequency","recent","absence","groups","shape").zip(w.values()).toMap()
    private fun evidence(e:StatisticalEdition.Evidence)=obj("hits" to e.hits,"trials" to e.trials,"rate" to e.rate)
    private fun draw(d:Draw)=obj("date" to d.date.toString(),"numbers" to d.numbers.sorted())
    private fun groups(o:List<StatisticalEdition.Occurrence>)=o.map{it.numbers+it.count}
    private fun snapshot(t:StatisticalEdition.Table)=obj("window" to t.window,"start" to t.start.toString(),"end" to t.end.toString(),"frequency_windows" to t.activeWindows,"thermal_window" to t.thermalWindow,"thermal_samples" to t.thermalSamples,
        "numbers" to t.stats.values.map{s->val e=t.gapEvidence(s.number);val i=t.interval(s.number);obj("number" to s.number,"counts" to s.counts,"observed_percent" to s.observedPercent,"category" to s.category,"category_25" to t.structureCategory(s.number),"gap" to s.gap,"gap_known" to s.gapKnown,"gap_bin" to e.bin,"return_own" to evidence(e.own),"return_pooled" to evidence(e.pooled),"return_adjusted_rate" to e.adjustedRate,"completed_gaps" to obj("count" to i.count,"mean" to i.mean,"median" to i.median,"max" to i.max))},
        "pairs" to groups(t.topPairs()),"triples" to groups(t.topTriples()),"thermal_compositions" to t.topCompositions().map{(v,n)->obj("counts" to v,"observations" to n)},"distributions" to t.distributions().associate{(k,v)->k to v.mapKeys{it.key.toString()}},"feature_evidence" to listOf("frequency","recent","absence").mapIndexed{i,k->obj("feature" to k,"positive" to evidence(t.featureEvidence(i,true)),"negative" to evidence(t.featureEvidence(i,false)))})
    private class Stats {
        val hist=IntArray(7);val tickets get()=hist.sum();val hits get()=hist.indices.sumOf{it*hist[it]};val three get()=hist.drop(3).sum();val rate get()=if(tickets==0)0.0 else hits.toDouble()/(6*tickets);val threeRate get()=if(tickets==0)0.0 else three.toDouble()/tickets
        fun add(h:Int){require(h in 0..6);hist[h]++}
        fun data()=obj("tickets" to tickets,"positions" to tickets*6,"hits" to hits,"hit_rate" to rate,"three_plus" to three,"three_plus_rate" to threeRate,"histogram_0_to_6" to hist.toList(),"expected_hits_uniform" to tickets*6*StatisticalEdition.BASE)
    }
    private class Team(val name:String){val total=Stats();val agents=(1..6).associateWith{Stats()};fun add(id:Int,h:Int){total.add(h);agents.getValue(id).add(h)};fun data()=obj("team" to name,"total" to total.data(),"agents" to agents.entries.sortedWith(compareByDescending<Map.Entry<Int,Stats>>{it.value.threeRate}.thenByDescending{it.value.rate}.thenBy{it.key}).map{(id,s)->obj("agent" to id,"metrics" to s.data())})}
    private fun leader(a:Int,b:Int)=when{a>b->"M50";b>a->"M100";else->"tie"}
    private fun teams()=listOf(Team("M50"),Team("M100"),Team("uniform"))
    private fun pooled(a:Stats,b:Stats)=Stats().also{v->for(i in 0..6)v.hist[i]=a.hist[i]+b.hist[i]}
    private fun aggregate(t:List<Team>)=obj("combined_M50_M100" to pooled(t[0].total,t[1].total).data(),"pooled_profiles" to (1..6).map{id->id to pooled(t[0].agents.getValue(id),t[1].agents.getValue(id))}.sortedWith(compareByDescending<Pair<Int,Stats>>{it.second.threeRate}.thenByDescending{it.second.rate}.thenBy{it.first}).map{(id,s)->obj("agent" to id,"metrics" to s.data())},"teams" to t.map{it.data()},"leader_hits" to leader(t[0].total.hits,t[1].total.hits),"leader_three_plus" to leader(t[0].total.three,t[1].total.three),"same_profile_comparison" to (1..6).map{id->val a=t[0].agents.getValue(id);val b=t[1].agents.getValue(id);obj("agent" to id,"M50" to a.data(),"M100" to b.data(),"leader_hits" to leader(a.hits,b.hits),"leader_three_plus" to leader(a.three,b.three),"hit_difference" to (a.hits-b.hits))},"combined_agent_ranking" to t.take(2).flatMap{x->x.agents.map{(id,s)->Triple(x.name,id,s)}}.sortedWith(compareByDescending<Triple<String,Int,Stats>>{it.third.threeRate}.thenByDescending{it.third.rate}.thenBy{it.first}.thenBy{it.second}).map{(name,id,s)->obj("team" to name,"agent" to id,"metrics" to s.data())})
    fun select(rows:List<Draw>,total:Int,end:LocalDate?=null):List<Draw>{require(total in totals){"Alege 200, 300 sau 500 extrageri"};require(rows.zipWithNext().all{(a,b)->a.date<b.date}){"Arhivă neordonată sau duplicate"};val eligible=if(end==null)rows else rows.filter{it.date<=end};require(eligible.size>=total){"Sunt necesare $total extrageri; există ${eligible.size}"};return eligible.takeLast(total).map{Draw(it.date,it.numbers.toSet())}.also{require(it.all{d->d.numbers.size==6&&d.numbers.all{n->n in 1..49}}){"Date Lotto invalide"}}}
    private fun ticket(b:StatisticalEdition.Ticket,index:Int,actual:Set<Int>)=obj("index" to index,"numbers" to b.numbers,"matched" to b.numbers.filter{it in actual},"hits" to b.numbers.count{it in actual},"score" to b.score,"compatibility" to b.compatibility,"number_contributions" to b.contributions,"shape_observations" to b.shapeCounts,"shape" to obj("thermal_counts" to b.shape.temperatures,"odd" to b.shape.odd,"low" to b.shape.low,"sum" to b.shape.sum,"sum_band" to b.shape.sumBand,"consecutive" to b.shape.consecutive,"repeated" to b.shape.repeated))
    fun run(rows:List<Draw>,total:Int,end:LocalDate?=null,writer:java.io.Writer,source:String="local_archive",progress:(Int,Int,String)->Unit={_,_,_->},cancel:()->Boolean={false}):Outcome{
        val selected=select(rows,total,end);val agents=(1..6).map{StatisticalEdition.defaultAgent(it)};val count=total-100;val cumulative=teams();val blocks=listOf(10,25,50,100).associateWith{teams()}.toMutableMap();val blockReports=mutableListOf<Map<String,Any?>>();val checkpoints=mutableListOf<Map<String,Any?>>()
        var wins50=0;var wins100=0;var ties=0
        val meta=obj("schema_version" to 1,"laboratory_version" to "4.0","engine_version" to "3.9","game" to "LOTTO_6_49","mode" to "historical_walk_forward_not_prospective","source" to source,"archive_officially_verified" to false,"total_draws" to total,"initial_context" to 100,"evaluated_rounds" to count,"windows" to windows,"requested_end" to end?.toString(),"base_number_probability" to StatisticalEdition.BASE,"superzahl_excluded" to true,"pair_columns" to listOf("n1","n2","count"),"triple_columns" to listOf("n1","n2","n3","count"),"thermal_category_order" to StatisticalEdition.categories,"shape_observations_order" to listOf("thermal","odd","low","sum_band","consecutive","repeated"),"profiles" to agents.map{obj("agent" to it.id,"label" to it.label,"base_weights" to weights(it.weights))},"method" to "Fixed default V3.9 profiles; effective weights recalculated from prior window only. Native deterministic V3.9 RNG includes window size. Shared uniform control seeded by last known date. Selected sets and scores, not rejected candidates. No training or changes to main journal.","source_draws" to selected.map{draw(it)})
        writer.write("{");meta.entries.forEachIndexed{i,(k,v)->if(i>0)writer.write(",");json(writer,k);writer.write(":");json(writer,v)};writer.write(",\"rounds\":[")
        for(i in 100 until total){check(!cancel()){"Test oprit"};val n=i-99;val past=selected.subList(0,i);val tables=windows.map{StatisticalEdition.Table(past,it)};val predictions=tables.map{t->agents.map{t.generate(it)}}
            // Every selection is made before accessing the held-out outcome.
            val random=Random((past.last().date.toEpochDay()*7919+71).toInt());val uniform=agents.flatMap{a->(1..2).map{j->Triple(a.id,j,(1..49).shuffled(random).take(6).sorted())}}
            val actual=selected[i];val local=teams();val sets=predictions.map{r->r.flatMap{a->a.tickets.map{it.numbers}}}
            fun add(j:Int,id:Int,h:Int){local[j].add(id,h);cumulative[j].add(id,h);blocks.values.forEach{it[j].add(id,h)}}
            val reports=tables.mapIndexed{j,t->val a=predictions[j].map{r->obj("agent" to r.agent.id,"effective_weights" to weights(r.effective),"candidate_count" to r.candidates,"tickets" to r.tickets.mapIndexed{k,b->add(j,r.agent.id,b.numbers.count{it in actual.numbers});ticket(b,k+1,actual.numbers)})};obj("team" to "M${t.window}","statistics" to snapshot(t),"agents" to a,"metrics" to local[j].total.data(),"diversity" to obj("distinct_tickets" to sets[j].distinct().size,"distinct_numbers" to sets[j].flatten().distinct().size))}
            val control=uniform.map{(id,j,ns)->val matched=ns.filter{it in actual.numbers};add(2,id,matched.size);obj("agent" to id,"index" to j,"numbers" to ns,"matched" to matched,"hits" to matched.size)}
            when(leader(local[0].total.hits,local[1].total.hits)){"M50"->wins50++;"M100"->wins100++;else->ties++}
            if(n>1)writer.write(",");json(writer,obj("round" to n,"source_index_1_based" to i+1,"context_end" to past.last().date.toString(),"actual" to draw(actual),"teams" to reports,"shared_exact_tickets" to sets[0].toSet().intersect(sets[1].toSet()).size,"uniform_control" to control,"uniform_metrics" to local[2].total.data(),"cumulative" to aggregate(cumulative)))
            for(size in blocks.keys.toList()){if(n%size==0||n==count){val first=((n-1)/size)*size+1;blockReports.add(obj("block_size" to size,"from_round" to first,"to_round" to n,"from_date" to selected[99+first].date.toString(),"to_date" to actual.date.toString(),"results" to aggregate(blocks.getValue(size))));blocks[size]=teams()}}
            if(n%10==0||n%25==0||n==count)checkpoints.add(obj("after_round" to n,"date" to actual.date.toString(),"results" to aggregate(cumulative)))
            if(n==1||n%5==0||n==count){writer.flush();progress(n,count,summary(cumulative,n))}
        }
        writer.write("],\"checkpoints\":");json(writer,checkpoints);writer.write(",\"blocks\":");json(writer,blockReports);writer.write(",\"summary\":");json(writer,obj("results" to aggregate(cumulative),"paired_rounds" to obj("M50_wins" to wins50,"M100_wins" to wins100,"ties" to ties),"hit_difference_M50_minus_M100" to (cumulative[0].total.hits-cumulative[1].total.hits)));writer.write("}\n");writer.flush()
        return Outcome(summary(cumulative,count)+"\nRunde câștigate: M50 $wins50 · M100 $wins100 · egale $ties\n"+(1..6).joinToString("\n"){id->val a=cumulative[0].agents.getValue(id);val b=cumulative[1].agents.getValue(id);"A$id: M50 ${a.hits} (${a.three} × 3+) · M100 ${b.hits} (${b.three} × 3+)"},count,selected[100].date,selected.last().date)
    }
    private fun summary(t:List<Team>,n:Int)="Runde $n · fiecare motor: ${n*12} seturi\n"+t.joinToString("\n"){x->val s=x.total;"${x.name}: ${s.hits}/${s.tickets*6} · ${String.format(java.util.Locale.US,"%.2f",100*s.rate)}% · 3+ ${s.three}"}
    private fun json(out:java.io.Writer,v:Any?){when(v){null->out.write("null");is String->{out.write("\"");for(c in v){when(c){'"'->out.write("\\\"");'\\'->out.write("\\\\");'\n'->out.write("\\n");'\r'->out.write("\\r");'\t'->out.write("\\t");else->if(c.code<32)out.write("\\u"+c.code.toString(16).padStart(4,'0'))else out.write(c.code)}};out.write("\"")};is Boolean->out.write(v.toString());is Number->{require(v.toDouble().isFinite());out.write(v.toString())};is Map<*,*>->{out.write("{");v.entries.forEachIndexed{i,e->if(i>0)out.write(",");json(out,e.key.toString());out.write(":");json(out,e.value)};out.write("}")};is Iterable<*>->{out.write("[");v.forEachIndexed{i,e->if(i>0)out.write(",");json(out,e)};out.write("]")};else->error("Tip JSON necunoscut")}}
}
