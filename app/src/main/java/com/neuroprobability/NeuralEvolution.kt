package com.neuroprobability

import java.time.LocalDate
import kotlin.math.*
import kotlin.random.Random

/** Isolated chronological set-level experiment. No writes to Historical or Live. */
object NeuralEvolution {
    data class Ticket(val main:List<Int>,val extra:List<Int>,val path:List<Int>) : java.io.Serializable
    data class Match(val hits:Int,val extra:Int,val offsets:List<Int>,val extraOffsets:List<Int>){
        val distance get()=offsets.sumOf{abs(it)}
    }
    data class AgentView(val id:Int,val parents:List<Int>,val age:Int,val credit:Double,val hits:Int,val extraHits:Int,val tickets:Int,val dna:List<Int>,val extraDna:List<Int>,val trials:Int,val adopted:Int,val messages:Int,val path:List<Int>,val retired:Boolean,val histogram:List<Int> = emptyList(),val councilScore:Double=0.0,val window:String="",val windowAdoptions:Int=0) : java.io.Serializable
    data class Round(val date:LocalDate,val population:Int,val born:List<Int>,val retired:List<Int>,val council:List<Int>,val hits:Int,val randomHits:Int,val extraHits:Int,val randomExtra:Int,val distance:Double,val randomDistance:Double,val best:Int,val messages:Int,val adopted:Int,val sets:List<Ticket>,val offsets:List<Int>,val metrics:Metrics,val histogram:List<Int> = emptyList(),val randomHistogram:List<Int> = emptyList(),val allHistogram:List<Int> = emptyList(),val councilWeights:Map<Int,Double> = emptyMap(),val windowCounts:Map<String,Int> = emptyMap(),val extraEligibleSets:Int=0,val nextCouncil:Map<Int,Double> = emptyMap()) : java.io.Serializable
    data class Metrics(val allHits:Int,val populationRate:Double,val pathDiversity:Double,val setDiversity:Double,val shadowHits:Int,val shadowDistance:Double,val trials:Int,val accepted:Int,val rejected:Int,val transferHits:Int,val transferDistance:Double,val correctionCompleted:Int,val transferChanged:Int) : java.io.Serializable
    data class Report(val game:Game,val contextStart:LocalDate,val contextEnd:LocalDate,val rounds:List<Round>,val agents:List<AgentView>,val limit:Int,val lastStats:String,val checkpoint:String="",val mode:String="",val synthetic:Boolean=false,val extraAudit:String="",val resumeState:String="",val cumulativeRounds:Int=0) : java.io.Serializable
    // Same information for every agent; 50 active draws, up to 100 for descriptive reference only.
    private class Table(val game:Game,val prior:List<Draw>,activeN:Int,referenceN:Int){
        val active=prior.takeLast(activeN);val reference=prior.takeLast(referenceN)
        val scale=50.0/activeN
        val size=game.size;val k=game.drawn;val extraSize=if(game==Game.EURO)12 else 10;val extraCount=if(game==Game.EURO)2 else 1
        val freq=IntArray(size+1);val recent=IntArray(size+1);val ref=IntArray(size+1);val gap=IntArray(size+1){active.size};val pair=Array(size+1){IntArray(size+1)};val triple=HashMap<Int,Int>();val aux=IntArray(extraSize+1)
        private fun key(a:Int,b:Int,c:Int):Int {val s=listOf(a,b,c).sorted();return (s[0]*64+s[1])*64+s[2]}
        fun triples(a:Int,b:Int,c:Int)=triple[key(a,b,c)]?:0
        init {for(d in reference)for(n in d.numbers)ref[n]++
            for((i,d) in active.withIndex()){val ns=d.numbers.sorted();for(n in ns){freq[n]++;gap[n]=active.lastIndex-i;if(i>=active.size-10)recent[n]++};for(a in ns.indices)for(b in a+1 until ns.size){pair[ns[a]][ns[b]]++;pair[ns[b]][ns[a]]++;for(c in b+1 until ns.size){val key=key(ns[a],ns[b],ns[c]);triple[key]=(triple[key]?:0)+1}};if(game!=Game.LOTTO&&extraEligible(game,d))for(n in d.extra)aux[if(game==Game.LOTTO)n+1 else n]++}
        }
        fun summary():String {
            val cats=(1..size).sortedWith(compareByDescending<Int>{freq[it]}.thenBy{it}).groupBy{temperature(freq[it],active.size,k.toDouble()/size)}
            val text=cats.entries.joinToString("\n"){(s,v)->"$s: ${v.joinToString{n->"$n (${freq[n]})"}}"}+"\nReferință: ${reference.size} extrageri · perechi și tripleți: ${active.size} extrageri"
            if(game!=Game.LOTTO)return text
            val pairs=(1..size).flatMap{u->(u+1..size).mapNotNull{v->if(pair[u][v]>0)Triple(u,v,pair[u][v])else null}}.sortedWith(compareByDescending<Triple<Int,Int,Int>>{it.third}.thenBy{it.first}.thenBy{it.second}).take(10)
            val triples=triple.entries.sortedWith(compareByDescending<Map.Entry<Int,Int>>{it.value}.thenBy{it.key}).take(10)
            return text+"\nFrecvență referință: "+(1..size).sortedWith(compareByDescending<Int>{ref[it]}.thenBy{it}).joinToString{n->"$n (${ref[n]})"}+"\nTop 10 perechi (apariții): "+pairs.joinToString{"${it.first}-${it.second} (${it.third})"}+"\nTop 10 tripleți (apariții): "+triples.joinToString{"${it.key/4096}-${it.key/64%64}-${it.key%64} (${it.value})"}+"\nContext înainte de extragere: ${active.first().date} – ${active.last().date}. Egalități ordonate numeric; topuri descriptive, nu probabilități viitoare."
        }
    }
    private data class Transfer(val donor:Int,val edges:List<Triple<Int,Int,Double>>,var n:Int=0,var hits:Int=0,val dna:IntArray?=null,val extraDna:IntArray?=null,val nodes:List<Pair<Int,Double>> = emptyList(),var extraHits:Int=0,var screeningHits:Int=0,var screeningExtra:Int=0) : java.io.Serializable
    private class Brain(val id:Int,val parents:List<Int>,val dna:IntArray,val extraDna:IntArray,val size:Int) : java.io.Serializable {
        val histogram=IntArray(7);val recentThree=java.util.ArrayDeque<Int>();var window=1;var windowTrial=-1;var windowN=0;var windowDelta=0;var windowScreen=0;var windowAdoptions=0
        fun eliteScore():Double {
            val base=threePlusProbability();fun smoothed(k:Int,n:Int)=(k+50*base)/(n+50)
            val recent=recentThree.toList();return 0.5*smoothed(recent.takeLast(20).sum(),min(20,recent.size)*5)+0.3*smoothed(recent.sum(),recent.size*5)+0.2*smoothed(histogram.drop(3).sum(),tickets)
        }
        val edges=Array(size+1){DoubleArray(size+1)};val weights=DoubleArray(size+1);var age=0;var credit=1000.0;var hits=0;var extraHits=0;var tickets=0;var trials=0;var adopted=0;var messages=0;var retired=false;var weakChecks=0;var path=emptyList<Int>();val recent=java.util.ArrayDeque<Double>();var suggestedMain:IntArray?=null;var suggestedExtra:IntArray?=null;var shadowMain=dna.copyOf();var shadowExtra=extraDna.copyOf();var shadowN=0;var shadowDiff=0;var shadowExtraDiff=0;var shadowDistance=0;var shadowExtraDistance=0
        var transfer:Transfer?=null;var validatedMain=0;var usefulTransfers=0
        val coefficients=doubleArrayOf(0.15,0.12,0.05,0.05,0.10,0.05,1.0,1.0)
        var profile:DoubleArray?=null;var profileN=0;var profileDelta=0;var profileScreen=0;var profileAccepted=0
        fun view()=AgentView(id,parents,age,credit,hits,extraHits,tickets,dna.toList(),extraDna.toList(),trials,adopted,messages,path,retired,histogram.toList(),eliteScore(),windowLabel(window),windowAdoptions)
        fun snapshot():String=buildString {
            appendLine("A$id parents=${parents.joinToString()} age=$age credit=$credit hits=$hits extraHits=$extraHits tickets=$tickets trials=$trials adopted=$adopted messages=$messages weakChecks=$weakChecks validatedMain=$validatedMain usefulTransfers=$usefulTransfers")
            appendLine("dna=${dna.joinToString()} extra=${extraDna.joinToString()} recent=${recent.joinToString()} path=${path.joinToString()}")
            appendLine("histogram=${histogram.joinToString()} recent3=${recentThree.joinToString()} elite=${eliteScore()} window=${windowLabel(window)} windowTrial=$windowTrial windowN=$windowN windowDelta=$windowDelta windowScreen=$windowScreen windowAdoptions=$windowAdoptions")
            appendLine("coefficients=${coefficients.joinToString()} profileAccepted=$profileAccepted profile=${profile?.joinToString()} profileN=$profileN profileDelta=$profileDelta profileScreen=$profileScreen")
            appendLine("weights=${weights.joinToString()}");edges.forEachIndexed{u,row->appendLine("edge[$u]=${row.joinToString()}")}
            appendLine("shadow=${shadowMain.joinToString()} extraShadow=${shadowExtra.joinToString()} n=$shadowN diff=$shadowDiff extraDiff=$shadowExtraDiff distance=$shadowDistance extraDistance=$shadowExtraDistance")
            appendLine("suggested=${suggestedMain?.joinToString()} suggestedExtra=${suggestedExtra?.joinToString()}")
            transfer?.let{appendLine("pending donor=${it.donor} n=${it.n} hits=${it.hits} extraHits=${it.extraHits} screen=${it.screeningHits}/${it.screeningExtra} dna=${it.dna?.joinToString()} extra=${it.extraDna?.joinToString()} edges=${it.edges} nodes=${it.nodes}")}
        }
        fun score(base:Double):Double {val n=recent.size;return (recent.sum()+5*base)/(n+5)}
    }
    private fun extraEligible(g:Game,d:Draw)=if(g==Game.LOTTO)d.extra.size==1&&d.extra.all{it in 0..9} else d.date>=LocalDate.of(2022,3,25)&&d.extra.size==2&&d.extra.all{it in 1..12}
    private fun shiftedByGene(base:List<Int>,dna:IntArray,min:Int,max:Int):List<Int>{val used=mutableSetOf<Int>();return base.sorted().mapIndexed{i,n->val wanted=(n+dna[i]).coerceIn(min,max);val v=(min..max).filter{it !in used}.minWithOrNull(compareBy<Int>{abs(it-wanted)}.thenBy{abs(it-n)}.thenBy{it})!!;used.add(v);v}}
    private fun shifted(base:List<Int>,dna:IntArray,min:Int,max:Int)=shiftedByGene(base,dna,min,max).sorted()
    private fun geneErrors(raw:List<Int>,dna:IntArray,min:Int,max:Int,errors:List<Int>):List<Int>{val byGene=shiftedByGene(raw,dna,min,max);val byValue=byGene.sorted().zip(errors).toMap();return byGene.map{byValue.getValue(it)}}
    /** Exact hits first, then minimum absolute-distance bijection of remaining sorted numbers. */
    fun offsets(selected:List<Int>,actual:Set<Int>):List<Int>{require(selected.size==actual.size&&selected.distinct().size==selected.size);val common=selected.toSet().intersect(actual);val pairs=selected.filter{it !in common}.sorted().zip(actual.filter{it !in common}.sorted()).toMap();return selected.sorted().map{if(it in common)0 else it-pairs.getValue(it)}}
    fun match(t:Ticket,d:Draw,g:Game):Match=Match(t.main.count{it in d.numbers},if(t.extra.isNotEmpty()&&extraEligible(g,d))t.extra.count{it in d.extra}else 0,offsets(t.main,d.numbers),if(t.extra.isNotEmpty()&&extraEligible(g,d))offsets(t.extra,d.extra)else emptyList())
    private fun baseTicket(t:Table,b:Brain,r:Random,used:IntArray):Ticket{
        val path=mutableListOf<Int>();val base=t.k.toDouble()/t.size
        while(path.size<t.k){val selected= (1..t.size).filter{it !in path}.maxByOrNull{n->
            val frequency=(t.freq[n]-t.active.size*base)/sqrt(max(1.0,t.active.size*base*(1-base)))
            val recent=(t.recent[n]-min(10,t.active.size)*base)/2.0
            val reference=(t.ref[n]-t.reference.size*base)/sqrt(max(1.0,t.reference.size*base*(1-base)))
            val pairs=path.sumOf{t.pair[it][n]}.toDouble()/max(1,path.size)
            var triples=0.0;for(i in path.indices)for(j in i+1 until path.size)triples+=t.triples(path[i],path[j],n)
            val parity=if(path.count{it%2==n%2}>=((t.k+1)/2))0.18 else 0.0
            val edge=path.lastOrNull()?.let{b.edges[it][n]}?:0.0
            b.coefficients[0]*frequency+b.coefficients[1]*recent+b.coefficients[2]*reference+b.coefficients[3]*min(4.0,t.gap[n]*base)+b.coefficients[4]*(pairs*t.scale)+b.coefficients[5]*(triples*t.scale)+b.coefficients[6]*edge+b.coefficients[7]*b.weights[n]-0.18*used[n]-parity+r.nextDouble(-0.9,0.9)
        }!!;path.add(selected)}
        if(t.game==Game.LOTTO)return Ticket(path.sorted(),emptyList(),path.toList())
        val extra=(1..t.extraSize).map{it to (0.12*(t.aux[it]*t.scale)+r.nextDouble(-1.0,1.0))}.sortedByDescending{it.second}.take(t.extraCount).map{if(t.game==Game.LOTTO)it.first-1 else it.first}.sorted()
        return Ticket(path.sorted(),extra,path.toList())
    }
    private fun correct(t:Ticket,dna:IntArray,extraDna:IntArray,g:Game):Ticket{val m=shifted(t.main,dna,1,g.size);val x=if(g==Game.LOTTO)emptyList() else shifted(t.extra,extraDna,if(g==Game.LOTTO)0 else 1,if(g==Game.LOTTO)9 else 12);return Ticket(m,x,t.path)}
    private fun mutate(d:IntArray,r:Random):IntArray=d.copyOf().also{if(it.isEmpty())return@also;val i=r.nextInt(it.size);it[i]=(it[i]+if(r.nextBoolean())1 else -1).coerceIn(-5,5)}
    private fun suggest(dna:IntArray,errors:List<List<Int>>,r:Random):IntArray {
        if(dna.isEmpty()||errors.isEmpty())return mutate(dna,r)
        val mean=DoubleArray(dna.size){i->errors.map{it[i].toDouble()}.average()};val i=mean.indices.maxByOrNull{abs(mean[it])}!!
        return dna.copyOf().also{it[i]=(it[i]-mean[i].compareTo(0.0)).coerceIn(-5,5)}.let{if(it.contentEquals(dna))mutate(dna,r) else it}
    }
    private fun randomTicket(g:Game,r:Random)=Ticket((1..g.size).shuffled(r).take(g.drawn).sorted(),if(g==Game.LOTTO)emptyList() else (1..12).shuffled(r).take(2).sorted(),emptyList())
    private fun choose(n:Int,k:Int):Double {if(k<0||k>n)return 0.0;var v=1.0;for(i in 1..k)v=v*(n-i+1)/i;return v}
    fun threePlusProbability()=(3..6).sumOf{choose(6,it)*choose(43,6-it)}/choose(49,6)
    private fun windowLabel(w:Int)=listOf("50/50","50/100","100/100")[w]
    private fun windowIndex(r:Rules)=if(r.activeWindow==100)2 else if(r.referenceWindow==50)0 else 1
    private fun eliteCouncil(p:List<Brain>,base:Double):List<Brain>{
        val rank=p.sortedWith(compareByDescending<Brain>{it.eliteScore()}.thenByDescending{it.score(base)}.thenByDescending{it.age}.thenBy{it.id})
        val mature=rank.filter{it.age>=10};return (if(mature.isEmpty())rank else mature).take(15)
    }
    private fun councilWeights(p:List<Brain>,base:Double,elite:Boolean):Map<Int,Double>{val scores=p.associate{it.id to (if(elite)it.eliteScore() else it.score(base))};val total=scores.values.sum();return scores.mapValues{if(total>0)it.value/total else 1.0/p.size}}
    /** Single permanent extra agent, no main numbers, no shared PRNG, no reproduction. */
    private class Superzahl(seed:Int) : java.io.Serializable {
        private val rng=Random(seed xor 0x185c21);private val baseline=Random(seed xor 0x6a10);private val weights=DoubleArray(10);var hits=0;var randomHits=0;var attempts=0;var eligibleRounds=0
        fun propose(prior:List<Draw>,limit:Int):Pair<List<Int>,List<Int>>{val counts=IntArray(10);val valid=prior.takeLast(50).filter{extraEligible(Game.LOTTO,it)};valid.forEach{counts[it.extra.single()]++};val denom=sqrt(max(1.0,valid.size*0.09));val predictions=List(limit){(0..9).maxByOrNull{n->0.15*(counts[n]-valid.size*0.1)/denom+weights[n]+rng.nextDouble(-1.0,1.0)}!!};return predictions to List(limit){baseline.nextInt(10)}}
        fun evaluate(pred:List<Int>,ref:List<Int>,d:Draw):Pair<Int,Int>{if(!extraEligible(Game.LOTTO,d))return 0 to 0;val actual=d.extra.single();val h=pred.count{it==actual};val rh=ref.count{it==actual};attempts+=pred.size;eligibleRounds++;hits+=h;randomHits+=rh;for(n in pred.distinct())weights[n]=(weights[n]+0.02*((if(n==actual)1.0 else 0.0)-0.1)).coerceIn(-0.6,0.6);return h to rh}
        fun audit()="Superzahl · 1 agent fix · memorie 50 · runde eligibile $eligibleRounds · corecte $hits/$attempts · control $randomHits/$attempts · ponderi ${weights.joinToString()}"
    }
    private fun council(p:List<Brain>,base:Double,minAge:Int=5):List<Brain>{val ranked=p.sortedWith(compareByDescending<Brain>{it.score(base)}.thenByDescending{it.age}.thenBy{it.id});return ranked.filter{it.age>=minAge&&it.score(base)>=base}.distinctBy{Triple(it.dna.toList(),it.extraDna.toList(),it.path)}.ifEmpty{ranked.take(1)}}
    private fun selectSets(p:List<Brain>,choices:Map<Int,List<Ticket>>,limit:Int,base:Double,elite:Boolean=false):List<Ticket>{val all=p.flatMap{a->choices.getValue(a.id).map{it to (if(elite)a.eliteScore() else a.score(base))}}.sortedByDescending{it.second}.distinctBy{it.first.main to it.first.extra}.toMutableList();val out=mutableListOf<Ticket>();while(out.size<limit&&all.isNotEmpty()){val best=all.maxByOrNull{(t,s)->s-(if(elite)0.004 else 0.04)*out.sumOf{old->old.main.count{it in t.main}}/max(1,out.size)}!!;out.add(best.first);all.remove(best)};return out}
    private fun rawFive(t:Table,a:Brain,seed:Int):List<Ticket>{val rng=Random(seed);val used=IntArray(t.size+1);return List(5){baseTicket(t,a,rng,used).also{v->v.main.forEach{used[it]++}}}}
    private fun transferredRaw(t:Table,a:Brain,seed:Int,x:Transfer):List<Ticket>{val old=x.edges.map{(u,v,_)->a.edges[u][v]};val nodes=x.nodes.map{(u,_)->a.weights[u]};try{x.edges.forEach{(u,v,w)->a.edges[u][v]=(a.edges[u][v]+w).coerceIn(-0.6,0.6)};x.nodes.forEach{(u,w)->a.weights[u]=(a.weights[u]+w).coerceIn(-0.6,0.6)};return rawFive(t,a,seed)}finally{x.edges.forEachIndexed{i,(u,v,_)->a.edges[u][v]=old[i]};x.nodes.forEachIndexed{i,(u,_)->a.weights[u]=nodes[i]}}}
    private fun diversity(groups:List<Set<Int>>,width:Int):Double{if(groups.size<2)return 0.0;val freq=mutableMapOf<Int,Int>();groups.forEach{g->g.forEach{freq[it]=(freq[it]?:0)+1}};val common=freq.values.sumOf{it.toLong()*(it-1)/2};val pairs=groups.size.toLong()*(groups.size-1)/2;return (1-common.toDouble()/(pairs*width)).coerceIn(0.0,1.0)}
    data class Rules(val label:String,val correction:Boolean=true,val communication:Boolean=true,val reproduction:Boolean=true,val councilEvery:Int=1,val retirement:Boolean=reproduction,val hypotheses:Boolean=false,val evidenceBirth:Boolean=false,val activeWindow:Int=50,val referenceWindow:Int=100,val confirmTransfer:Boolean=false,val adaptProfile:Boolean=false,val elite:Boolean=false,val adaptWindow:Boolean=false) : java.io.Serializable {init{require(councilEvery in 1..5);require(activeWindow in listOf(50,100)&&referenceWindow in listOf(50,100))}}
    val modes=listOf(Rules("M1 · Mapare",false,false,false,5),Rules("M2 · Calibrare",true,false,false,5),Rules("M3 · Comunicare",true,true,false,5),Rules("M4 · Complet / 5 runde",true,true,true,5),Rules("M5 · Complet / fiecare rundă",true,true,true,1),Rules("M6 · Ipoteze complete",hypotheses=true),Rules("M7 · Ipoteze + reproducere validată",hypotheses=true,evidenceBirth=true),Rules("M8 · Ipoteze confirmate 5+10",hypotheses=true,confirmTransfer=true),Rules("M9 · Ponderi adaptive + confirmare",hypotheses=true,confirmTransfer=true,adaptProfile=true))
    val windowModes=listOf(modes[5].copy(label="W1 · M6 50/50",referenceWindow=50),modes[5].copy(label="W2 · M6 50/100"),modes[5].copy(label="W3 · M6 100/100",activeWindow=100))
    val lottoModes=listOf(
        modes[1].copy(label="L1 · Calibrare principală",councilEvery=1),
        modes[7].copy(label="L2 · Ipoteze principale 5+10"),
        modes[7].copy(label="L3 · Consiliu 3+",elite=true),
        modes[8].copy(label="L4 · Consiliu 3+ / ponderi",elite=true),
        modes[8].copy(label="L5 · Memorie adaptivă / consiliu 3+",elite=true,adaptWindow=true))
    val lottoWindows=listOf(lottoModes[2].copy(label="W1 · L3 50/50",referenceWindow=50),lottoModes[2].copy(label="W2 · L3 50/100"),lottoModes[2].copy(label="W3 · L3 100/100",activeWindow=100))
    fun run(game:Game,rows:List<Draw>,start:LocalDate,count:Int,limit:Int=5,seed:Int=2026,cancel:()->Boolean={false},progress:(Int,Int)->Unit={_,_->}):Report=runConfigured(game,rows,start,count,limit,seed,if(game==Game.LOTTO)lottoModes.last() else modes.last(),cancel,progress)
    private data class Saved(val schema:Int,val seed:Int,val limit:Int,val rules:Rules,val nextId:Int,val processed:Int,val lastDate:LocalDate,val prefixHash:String,val active:List<Brain>,val dead:List<AgentView>,val leaders:List<Int>,val rng:Random,val baseline:Random,val extra:Superzahl) : java.io.Serializable
    private fun historyHash(rows:List<Draw>,end:Int):String {
        val digest=java.security.MessageDigest.getInstance("SHA-256")
        for(i in 0 until end){val d=rows[i];digest.update((d.date.toString()+":"+d.numbers.sorted().joinToString(",")+":"+d.extra.sorted().joinToString(",")+"\n").toByteArray(Charsets.UTF_8))}
        return digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
    }
    private fun encode(s:Saved):String {val b=java.io.ByteArrayOutputStream();java.io.ObjectOutputStream(b).use{it.writeObject(s)};return java.util.Base64.getEncoder().encodeToString(b.toByteArray())}
    private fun decode(report:Report):Saved {
        require(report.game==Game.LOTTO&&report.resumeState.isNotBlank()&&report.resumeState.length<=64*1024*1024){"Nu există stare Lotto compatibilă."}
        return java.io.ObjectInputStream(java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode(report.resumeState))).use{it.readObject() as Saved}.also{require(it.schema==1&&it.rules==lottoModes.last()&&it.lastDate==report.rounds.last().date&&it.processed==report.cumulativeRounds)}
    }
    fun resumeLotto(rows:List<Draw>,previous:Report,count:Int,cancel:()->Boolean={false},progress:(Int,Int)->Unit={_,_->}):Report {
        val state=decode(previous);val last=rows.indexOfFirst{it.date==state.lastDate};require(last>=0&&last+count<rows.size){"Nu există $count extrageri noi după ${state.lastDate}."}
        require(historyHash(rows,last+1)==state.prefixHash){"Arhiva până la ${state.lastDate} s-a modificat. Repornește antrenamentul pentru consistență."}
        return execute(Game.LOTTO,rows,rows[last+1].date,count,state.limit,state.seed,state.rules,cancel,progress,state)
    }
    fun runConfigured(game:Game,rows:List<Draw>,start:LocalDate,count:Int,limit:Int=5,seed:Int=2026,rules:Rules=if(game==Game.LOTTO)lottoModes.last() else modes.last(),cancel:()->Boolean={false},progress:(Int,Int)->Unit={_,_->}):Report=execute(game,rows,start,count,limit,seed,rules,cancel,progress,null)
    private fun execute(game:Game,rows:List<Draw>,start:LocalDate,count:Int,limit:Int,seed:Int,rules:Rules,cancel:()->Boolean,progress:(Int,Int)->Unit,saved:Saved?):Report{
        require(count in 1..500&&limit in 1..50);require(rows.zipWithNext().all{(a,b)->a.date<b.date});require(rows.all{it.numbers.size==game.drawn&&it.numbers.all{n->n in 1..game.size}})
        val warmup=if(game==Game.LOTTO||rules.adaptWindow)max(rules.activeWindow,rules.referenceWindow) else rules.activeWindow;val first=rows.indexOfFirst{it.date>=start};require(first>=warmup&&first+count<=rows.size){"Sunt necesare $warmup extrageri anterioare și $count extrageri de test."}
        val rng=saved?.rng?:Random(seed);val baseline=saved?.baseline?:Random(seed xor 0x7f31);val base=game.drawn.toDouble()/game.size;val expected=game.drawn*base;val extraN=if(game==Game.LOTTO)0 else 2;val sz=if(game==Game.LOTTO)saved?.extra?:Superzahl(seed) else null
        var nextId=saved?.nextId?:1;val active=saved?.active?.toMutableList()?:MutableList(10){Brain(nextId++,emptyList(),IntArray(game.drawn){rng.nextInt(-2,3)},IntArray(extraN){rng.nextInt(-2,3)},game.size).also{it.window=windowIndex(rules)}};val dead=saved?.dead?.toMutableList()?:mutableListOf<AgentView>();val reports=mutableListOf<Round>();var leaders=saved?.leaders?.map{id->active.first{it.id==id}}?:active.toList();var stats="";val priorRounds=saved?.processed?:0
        for(i in first until first+count){check(!cancel()){"Test întrerupt"};val prior=rows.subList(max(0,i-100),i);val table=Table(game,prior,rules.activeWindow,rules.referenceWindow)
            val tables=if(rules.adaptWindow)listOf(Table(game,prior,50,50),table,Table(game,prior,100,100)) else emptyList()
            stats=if(game==Game.LOTTO){(if(tables.isEmpty())listOf(table)else tables).joinToString("\n\n"){t->"Tablou ${t.active.size}/${t.reference.size} înainte de ${rows[i].date}\n${t.summary()}"}}else table.summary();val windowVariants=linkedMapOf<Int,List<Ticket>>();val choices=linkedMapOf<Int,List<Ticket>>();val shadows=linkedMapOf<Int,List<Ticket>>();val raws=linkedMapOf<Int,List<Ticket>>();val transfers=linkedMapOf<Int,List<Ticket>>();val profiles=linkedMapOf<Int,List<Ticket>>()
            for(a in active){val agentTable=if(rules.adaptWindow)tables[a.window] else table;if(a.shadowN==0){a.shadowMain=a.suggestedMain?:mutate(a.dna,rng);a.shadowExtra=a.suggestedExtra?:mutate(a.extraDna,rng)};val localSeed=rng.nextInt();val raw=rawFive(agentTable,a,localSeed);raws[a.id]=raw;choices[a.id]=raw.map{correct(it,a.dna,a.extraDna,game)};shadows[a.id]=raw.map{correct(it,a.shadowMain,a.shadowExtra,game)};a.transfer?.let{x->transfers[a.id]=transferredRaw(agentTable,a,localSeed,x).map{correct(it,x.dna?:a.dna,x.extraDna?:a.extraDna,game)}}
                if(rules.adaptWindow){if(a.windowTrial<0){a.windowTrial=(a.window+1+Random(localSeed xor 0x5191).nextInt(2))%3};windowVariants[a.id]=rawFive(tables[a.windowTrial],a,localSeed).map{correct(it,a.dna,a.extraDna,game)}}
                if(rules.adaptProfile){if(a.profile==null){val pr=Random(localSeed xor 0x54a1);a.profile=a.coefficients.copyOf().also{v->val j=pr.nextInt(v.size);v[j]=(v[j]+(if(pr.nextBoolean())1 else -1)*(if(j<6)0.10 else 0.25)).coerceIn(if(j<6)-0.5 else 0.0,if(j<6)0.5 else 2.0)}};val old=a.coefficients.copyOf();try{checkNotNull(a.profile).copyInto(a.coefficients);profiles[a.id]=rawFive(agentTable,a,localSeed).map{correct(it,a.dna,a.extraDna,game)}}finally{old.copyInto(a.coefficients)}}
            }
            val currentLeaders=leaders.filter{it in active}.ifEmpty{active.toList()};val usedWeights=councilWeights(currentLeaders,base,rules.elite);val preferred=selectSets(currentLeaders,choices,limit,base,rules.elite).toMutableList();if(preferred.size<limit){val seen=preferred.map{it.main to it.extra}.toMutableSet();for(t in selectSets(active,choices,limit+0,base,rules.elite))if(preferred.size<limit&&seen.add(t.main to t.extra))preferred.add(t)}
            // Additional candidates from all agents if the council has fewer than requested. No use of current result.
            if(preferred.size<limit){val seen=preferred.map{it.main to it.extra}.toMutableSet();for(t in choices.values.flatten())if(preferred.size<limit&&seen.add(t.main to t.extra))preferred.add(t)}
            require(preferred.size==limit){"Prea puține seturi distincte pentru $limit"};val reference=mutableListOf<Ticket>();while(reference.size<limit){val t=randomTicket(game,baseline);if(reference.none{it.main==t.main&&it.extra==t.extra})reference.add(t)}
            val allControl=selectSets(active,choices,limit,base,rules.elite);require(allControl.size==limit);val extraChoices=sz?.propose(prior,limit);val row=rows[i];val szScore=extraChoices?.let{sz!!.evaluate(it.first,it.second,row)};val allScores=allControl.map{match(it,row,game)};val scored=preferred.map{match(it,row,game)};val refScores=reference.map{match(it,row,game)};val own=linkedMapOf<Int,List<Match>>();var adopted=0;var messages=0;var shadowHits=0;var shadowDistance=0;var transferHits=0;var transferDistance=0;var accepted=0;var rejected=0;var completed=0;var transferChanged=0;val rewards=mutableMapOf<Int,Double>()
            for(a in active){val ts=choices.getValue(a.id);val m=ts.map{match(it,row,game)};val shadow=if(rules.correction)shadows.getValue(a.id).map{match(it,row,game)}else m;own[a.id]=m;val h=m.sumOf{it.hits};val x=m.sumOf{it.extra};val oldDna=a.dna.copyOf();val oldExtra=a.extraDna.copyOf();shadowHits+=shadow.sumOf{it.hits}-h;shadowDistance+=m.sumOf{it.distance}-shadow.sumOf{it.distance};a.age++;a.hits+=h;a.extraHits+=x;a.tickets+=5;a.credit=(a.credit+20*(h-5*expected)-2).coerceIn(0.0,100000.0);m.forEach{a.histogram[it.hits]++};a.recentThree.addLast(m.count{it.hits>=3});if(a.recentThree.size>50)a.recentThree.removeFirst();a.recent.addLast(h/5.0/game.drawn);if(a.recent.size>20)a.recent.removeFirst()
                if(rules.correction){a.shadowN++;a.trials++;a.shadowDiff+=shadow.sumOf{it.hits}-h;a.shadowExtraDiff+=shadow.sumOf{it.extra}-x;a.shadowDistance+=m.sumOf{it.distance}-shadow.sumOf{it.distance};a.shadowExtraDistance+=m.sumOf{it.extraOffsets.sumOf{v->abs(v)}}-shadow.sumOf{it.extraOffsets.sumOf{v->abs(v)}}
                // Evaluate shadow on five future rounds, separately for main and extra. No reward for proximity alone.
                if(a.shadowN>=5){completed++;var changed=false;if(a.shadowDiff>0){a.shadowMain.copyInto(a.dna);a.validatedMain++;changed=true};if(a.shadowExtraDiff>0){a.shadowExtra.copyInto(a.extraDna);changed=true};if(changed){a.adopted++;adopted++};a.shadowN=0;a.shadowDiff=0;a.shadowExtraDiff=0;a.shadowDistance=0;a.shadowExtraDistance=0}}
                a.transfer?.let{tr->val variant=transfers.getValue(a.id);transferChanged+=variant.zip(ts).count{(v,t)->v.main!=t.main||v.extra!=t.extra};val cm=variant.map{match(it,row,game)};val delta=cm.sumOf{it.hits}-h;transferHits+=delta;transferDistance+=m.sumOf{it.distance}-cm.sumOf{it.distance};tr.n++;tr.hits+=delta;tr.extraHits+=cm.sumOf{it.extra}-x
                    if(rules.confirmTransfer&&tr.n==5&&tr.hits>0&&(game==Game.LOTTO||tr.extraHits>=0)){tr.screeningHits=tr.hits;tr.screeningExtra=tr.extraHits;tr.hits=0;tr.extraHits=0}
                    else if((!rules.confirmTransfer&&tr.n>=5)||(rules.confirmTransfer&&(tr.n==5||tr.n==15))){if(tr.hits>0&&(game==Game.LOTTO||!rules.hypotheses||tr.extraHits>=0)&&(!rules.confirmTransfer||tr.n==15&&tr.screeningHits>0)){tr.edges.forEach{(u,v,w)->a.edges[u][v]=(a.edges[u][v]+w).coerceIn(-0.6,0.6)};tr.nodes.forEach{(u,w)->a.weights[u]=(a.weights[u]+w).coerceIn(-0.6,0.6)};tr.dna?.copyInto(a.dna);tr.extraDna?.copyInto(a.extraDna);accepted++;if(rules.hypotheses){a.shadowN=0;a.shadowDiff=0;a.shadowExtraDiff=0;a.shadowDistance=0;a.shadowExtraDistance=0;a.validatedMain++;active.firstOrNull{it.id==tr.donor}?.let{it.usefulTransfers++}};rewards[tr.donor]=(rewards[tr.donor]?:0.0)+10.0}else rejected++;a.transfer=null}}
                if(rules.adaptWindow){val delta=windowVariants.getValue(a.id).sumOf{match(it,row,game).hits}-h;a.windowN++;a.windowDelta+=delta
                    if(a.windowN==5&&a.windowDelta>0){a.windowScreen=a.windowDelta;a.windowDelta=0}
                    else if(a.windowN==5||a.windowN==15){if(a.windowN==15&&a.windowScreen>0&&a.windowDelta>0){a.window=a.windowTrial;a.windowAdoptions++};a.windowTrial=-1;a.windowN=0;a.windowDelta=0;a.windowScreen=0}}
                if(rules.adaptProfile){val v=profiles.getValue(a.id).sumOf{match(it,row,game).hits}-h;a.profileN++;a.profileDelta+=v
                    if(a.profileN==5&&a.profileDelta>0){a.profileScreen=a.profileDelta;a.profileDelta=0}
                    else if(a.profileN==5||a.profileN==15){if(a.profileN==15&&a.profileScreen>0&&a.profileDelta>0){checkNotNull(a.profile).copyInto(a.coefficients);a.profileAccepted++};a.profile=null;a.profileN=0;a.profileDelta=0;a.profileScreen=0}}
                for(t in ts){for(n in t.main)a.weights[n]=(a.weights[n]+0.015*((if(n in row.numbers)1.0 else 0.0)-base)).coerceIn(-0.6,0.6);for((u,v) in t.path.zipWithNext())a.edges[u][v]=(a.edges[u][v]+0.02*((if(v in row.numbers)1.0 else 0.0)-base)).coerceIn(-0.6,0.6)};a.path=ts.first().path;a.suggestedMain=suggest(a.dna,raws.getValue(a.id).zip(m).map{(t,z)->geneErrors(t.main,oldDna,1,game.size,z.offsets)},rng);a.suggestedExtra=suggest(a.extraDna,raws.getValue(a.id).zip(m).filter{it.second.extraOffsets.isNotEmpty()}.map{(t,z)->geneErrors(t.extra,oldExtra,if(game==Game.LOTTO)0 else 1,if(game==Game.LOTTO)9 else 12,z.extraOffsets)},rng)
            }
            // Communication is a hypothesis, not an immediate overwrite of an agent map.
            active.forEach{a->a.credit=(a.credit+(rewards[a.id]?:0.0)).coerceAtMost(100000.0)}
            val ranked=active.sortedByDescending{it.score(base)}
            if(rules.communication&&rules.hypotheses)for(a in active){
                if(a.transfer!=null)continue
                val donor=ranked.firstOrNull{b->b!==a&&b.age>=5&&b.score(base)>a.score(base)&&(!b.dna.contentEquals(a.dna)||!b.extraDna.contentEquals(a.extraDna))}?:continue
                val edges=(1..game.size).flatMap{u->(1..game.size).mapNotNull{v->val delta=0.5*(donor.edges[u][v]-a.edges[u][v]);if(abs(delta)>0.00001)Triple(u,v,delta)else null}}
                val nodes=(1..game.size).mapNotNull{u->val delta=0.5*(donor.weights[u]-a.weights[u]);if(abs(delta)>0.00001)u to delta else null}
                a.transfer=Transfer(donor.id,edges,dna=donor.dna.copyOf(),extraDna=if(game==Game.LOTTO)null else donor.extraDna.copyOf(),nodes=nodes);a.messages++;messages++
            }
            if(rules.communication&&!rules.hypotheses)for(a in active){if(a.transfer!=null)continue;val donor=ranked.firstOrNull{b->b!==a&&b.score(base)>a.score(base)&&b.path.zipWithNext().any{(u,v)->a.path.zipWithNext().any{(x,y)->u==x&&v!=y}}}?:continue
                val edges=donor.path.zipWithNext().distinct().filter{(u,v)->u in a.path&&abs(donor.edges[u][v]-a.edges[u][v])>0.00001}.map{(u,v)->Triple(u,v,0.20*(donor.edges[u][v]-a.edges[u][v]))}
                if(edges.isNotEmpty()){a.transfer=Transfer(donor.id,edges);a.messages++;messages++}
            }
            val born=mutableListOf<Int>();val retired=mutableListOf<Int>();val round=priorRounds+i-first+1
            // Explore after a deficient round; existing untested offspring get priority over repeated births.
            // Safety guard is resource-based, with a bounded per-agent estimate and bounded experiment duration.
            val runtime=Runtime.getRuntime();val free=runtime.maxMemory()-(runtime.totalMemory()-runtime.freeMemory());val room=(free/8/(128*1024L)-active.size).coerceAtLeast(0)
            val weak=ranked.filter{own.getValue(it.id).sumOf{m->m.hits}<5*expected};val juvenile=active.count{it.age<5&&it.parents.isNotEmpty()}
            val parents=if(rules.evidenceBirth)ranked.filter{it.age>=5&&it.validatedMain>0&&it.score(base)>=base} else ranked
            if(rules.reproduction&&parents.size>=2&&(if(rules.evidenceBirth)true else weak.size*2>=active.size&&(round==1||ranked.map{it.score(base)}.average()<base))&&juvenile==0&&room>=2){val parent=parents.first();val partner=parents.drop(1).filter{b->b.path.intersect(parent.path.toSet()).isNotEmpty()&&!b.dna.contentEquals(parent.dna)}.maxByOrNull{b->b.score(base)+0.01*b.dna.indices.count{b.dna[it]!=parent.dna[it]}};if(partner!=null&&parent.credit>=75&&partner.credit>=75){parent.credit-=75;partner.credit-=75;repeat(2){childIndex->val dna=IntArray(game.drawn){j->if((j+childIndex)%2==0)parent.dna[j]else partner.dna[j]};val xd=IntArray(extraN){j->if((j+childIndex)%2==0)parent.extraDna[j]else partner.extraDna[j]};var childDna=mutate(dna,rng);val childExtra=mutate(xd,rng);repeat(12){if(active.any{it.dna.contentEquals(childDna)&&it.extraDna.contentEquals(childExtra)})childDna=mutate(childDna,rng)};val child=Brain(nextId++,listOf(parent.id,partner.id),childDna,childExtra,game.size).also{it.window=if(rules.adaptWindow){if(childIndex==0)parent.window else partner.window}else windowIndex(rules)};for(u in 1..game.size){child.weights[u]=(parent.weights[u]+partner.weights[u])*0.25;for(v in 1..game.size)child.edges[u][v]=(parent.edges[u][v]+partner.edges[u][v])*0.25};if(rules.adaptProfile)for(j in child.coefficients.indices)child.coefficients[j]=(parent.coefficients[j]+partner.coefficients[j])/2;active.add(child);born.add(child.id)}}}
            if(round%5==0&&rules.retirement){for(a in active.toList()){if(a.age>=10&&a.score(base)<base*0.75){a.weakChecks++;if(a.weakChecks==1){a.suggestedMain=mutate(a.dna,rng);a.suggestedExtra=mutate(a.extraDna,rng)}}else a.weakChecks=0;if(a.weakChecks>=2&&active.size>2){a.retired=true;dead.add(a.view());active.remove(a);retired.add(a.id)}}};if(round%rules.councilEvery==0)leaders=if(rules.elite)eliteCouncil(active,base)else council(active,base,1)
            val metrics=Metrics(allScores.sumOf{it.hits},own.values.flatten().sumOf{it.hits}.toDouble()/(own.size*5*game.drawn),diversity(choices.values.map{it.first().path.zipWithNext().map{(u,v)->u*64+v}.toSet()},game.drawn-1),diversity(choices.values.map{it.first().main.toSet()},game.drawn),shadowHits,shadowDistance.toDouble()/(own.size*5*game.drawn),transfers.size,accepted,rejected,transferHits,if(transfers.isEmpty())0.0 else transferDistance.toDouble()/(transfers.size*5*game.drawn),completed,transferChanged)
            reports.add(Round(row.date,active.size,born,retired,currentLeaders.map{it.id},scored.sumOf{it.hits},refScores.sumOf{it.hits},szScore?.first?:scored.sumOf{it.extra},szScore?.second?:refScores.sumOf{it.extra},scored.map{it.distance.toDouble()/game.drawn}.average(),refScores.map{it.distance.toDouble()/game.drawn}.average(),scored.maxOf{it.hits},messages,adopted,if(extraChoices==null)preferred else preferred.mapIndexed{j,t->t.copy(extra=listOf(extraChoices.first[j]))},scored.first().offsets,metrics,
                (0..game.drawn).map{n->scored.count{it.hits==n}},(0..game.drawn).map{n->refScores.count{it.hits==n}},(0..game.drawn).map{n->allScores.count{it.hits==n}},usedWeights,active.groupingBy{windowLabel(it.window)}.eachCount(),if(extraEligible(game,row))limit else 0,councilWeights(leaders,base,rules.elite)));progress(i-first+1,count)
        }
        val checkpoint=if(rules.hypotheses||game==Game.LOTTO)buildString{appendLine("Snapshot text audit (reluarea folosește starea binară locală, nu TXT) · $game · seed=$seed · ${rules.label} · nextId=$nextId · lideri=${leaders.map{it.id}} · ultima=${rows[first+count-1].date}");active.forEach{append(it.snapshot())};sz?.let{appendLine(it.audit())}}else ""
        val resumable=if(game==Game.LOTTO&&rules==lottoModes.last())encode(Saved(1,seed,limit,rules,nextId,priorRounds+count,rows[first+count-1].date,historyHash(rows,first+count),active.toList(),dead.toList(),leaders.map{it.id},rng,baseline,checkNotNull(sz))) else ""
        return Report(game,rows[first-rules.activeWindow].date,rows[first-1].date,reports,dead+active.map{it.view()},limit,stats,checkpoint,rules.label,extraAudit=sz?.audit().orEmpty(),resumeState=resumable,cumulativeRounds=priorRounds+count)
    }
    data class Comparison(val summary:String,val detail:String,val daily:Report)
    fun compare(game:Game,rows:List<Draw>,start:LocalDate,count:Int,limit:Int,seed:Int,repeats:Int=3,cancel:()->Boolean={false},progress:(Int,Int)->Unit={_,_->},variants:List<Rules> = if(game==Game.LOTTO)lottoModes else modes):Comparison{
        require(repeats in 1..5);require(variants.isNotEmpty());if(variants==windowModes||variants==lottoWindows)require(rows.indexOfFirst{it.date>=start}>=100){"Comparația ferestrelor necesită 100 extrageri înainte de prima rundă."}
        val sums=StringBuilder();val detail=StringBuilder();var daily:Report?=null
        val total=count*variants.size*repeats;var done=0
        val stats=linkedMapOf<Rules,MutableList<Report>>()
        for(rep in 0 until repeats){val sd=seed+rep;var full5:Report?=null
            for(mode in variants){check(!cancel()){ "Test întrerupt" };val r=runConfigured(game,rows,start,count,limit,sd,mode,cancel){n,_->progress(done+n,total)};done+=count
                stats.getOrPut(mode){mutableListOf()}.add(r)
                if(mode==modes[3])full5=r
                if(mode==modes[4]){val control=checkNotNull(full5);check(control.agents==r.agents&&control.rounds.map{it.metrics}==r.rounds.map{it.metrics}){"Consiliul a modificat populația în testul izolat"}}
                if(mode==variants.last()&&rep==0)daily=r
                detail.appendLine("${mode.label} | seed $sd")
                for(x in r.rounds)detail.appendLine("${x.date} | consiliu ${x.council.joinToString()} | exacte ${x.hits} | populație ${x.metrics.allHits} | aleatoriu ${x.randomHits} | extra ${x.extraHits}/${x.randomExtra} | distanță ${x.distance}/${x.randomDistance} | agenți ${x.population} | nașteri ${x.born.joinToString()} | retrageri ${x.retired.joinToString()} | corecții ${x.adopted} | transferuri ${x.metrics.accepted}/${x.metrics.rejected} | hist ${x.histogram.joinToString()} | hist control ${x.randomHistogram.joinToString()} | ponderi ${x.councilWeights} | următorul consiliu ${x.nextCouncil} | ferestre ${x.windowCounts}")
                detail.appendLine("TABLOURI ÎNAINTE DE ULTIMA EXTRAGERE\n${r.lastStats}")
                detail.appendLine()
            }
        }
        val first=checkNotNull(daily);val denom=count*limit*game.drawn*repeats
        sums.appendLine("Neural Evolution 3.6 · $game · ${first.rounds.first().date} – ${first.rounds.last().date}")
        sums.appendLine("Context grafic ${first.contextStart} – ${first.contextEnd} · $count runde · $limit seturi · $repeats seeds ($seed … ${seed+repeats-1})")
        if(game==Game.LOTTO)sums.appendLine("Lotto: principale complet separate de Superzahl; L1 calibrare, L2 ipoteze confirmate, L3 consiliu 3+, L4 ponderi, L5 memorie individuală. W1–W3: același L3. Seed-urile folosesc aceleași extrageri, nu istorice independente.") else sums.appendLine("Aceleași extrageri; seed-urile nu sunt eșantioane istorice independente. M1 are ADN inițial fix. M1–M3: fără nașteri/retrageri. M4/M5: aceeași populație, doar frecvența consiliului diferă. M6 transferă ADN și mapare; M7 schimbă și regula de reproducere. M8: M6 cu confirmare 5+10; M9: M8 + ponderi adaptive. W1–W3: același M6, doar ferestrele diferă.")
        fun fmt(x:Double)=String.format(java.util.Locale.ROOT,"%.2f",x)
        for((m,rs) in stats){val hits=rs.sumOf{r->r.rounds.sumOf{it.hits}};val random=rs.sumOf{r->r.rounds.sumOf{it.randomHits}};val all=rs.sumOf{r->r.rounds.sumOf{it.metrics.allHits}};val dist=rs.flatMap{it.rounds}.map{it.distance}.average();val extra=rs.sumOf{r->r.rounds.sumOf{it.extraHits}};val extraRef=rs.sumOf{r->r.rounds.sumOf{it.randomExtra}}
            sums.appendLine("${m.label}: $hits/$denom (${fmt(100.0*hits/denom)}%) · populație $all · aleatoriu $random · distanță ${fmt(dist)} · extra $extra/$extraRef · agenți finali ${rs.joinToString{it.rounds.last().population.toString()}}")
            sums.appendLine("  Ferestre ${m.activeWindow}/${m.referenceWindow} · transferuri ${rs.sumOf{r->r.rounds.sumOf{it.metrics.accepted}}}/${rs.sumOf{r->r.rounds.sumOf{it.metrics.rejected}}}")
            if(game==Game.LOTTO){val h=(0..6).map{n->rs.sumOf{r->r.rounds.sumOf{it.histogram[n]}}};val rh=(0..6).map{n->rs.sumOf{r->r.rounds.sumOf{it.randomHistogram[n]}}};sums.appendLine("  Seturi 0–6: $h · control $rh · 3+ ${h.drop(3).sum()}/${h.sum()} vs ${rh.drop(3).sum()}/${rh.sum()} · Superzahl eligibile ${rs.sumOf{r->r.rounds.sumOf{it.extraEligibleSets}}} · adoptări ferestre ${rs.sumOf{r->r.agents.sumOf{it.windowAdoptions}}}")}
            sums.appendLine("  Reușite pe seed: ${rs.joinToString{r->r.rounds.sumOf{it.hits}.toString()}}")
        }
        if(modes[3] in stats&&modes[4] in stats){val five=stats.getValue(modes[3]);val one=stats.getValue(modes[4]);val diffs=one.zip(five).map{(a,b)->a.rounds.sumOf{it.hits}-b.rounds.sumOf{it.hits}}
        sums.appendLine("Consiliu fiecare rundă minus 5 runde: ${diffs.sum()} reușite; per seed ${diffs.joinToString()}. Referință teoretică ${fmt(100.0*game.drawn/game.size)}%.")}
        return Comparison(sums.toString(),sums.toString()+"\nJURNAL CRONOLOGIC\n"+detail+"\nSTARE AGENȚI · ultima configurație, prima inițializare\n"+first.checkpoint,first)
    }


}
