package com.neuroprobability
import java.io.*
import java.time.LocalDate
import kotlin.random.Random

// Independent experiment for the auxiliary number pool. No shared weights with main agents.
class ExtraPool(val game:Game, seed:Int=Random.nextInt()) {
    private val rng=Random(seed)
    val size=if(game==Game.EURO)12 else 10
    val agents=List(if(game==Game.EURO)2 else 1){Agent(it+1,size,Random(rng.nextInt()))}
    fun propose(prior:List<Draw>){val rows=prior.filter{eligible(it)}.map{d->if(game==Game.LOTTO)d.extra.map{it+1}.toSet() else d.extra};val profile=NumberProfile(size,agents.size,rows).matrix();val used=mutableSetOf<Int>();agents.forEach{used.add(it.select(used,DoubleArray(size){1.0},profile).number)}}
    fun adopt(trained:ExtraPool){require(game==trained.game&&agents.all{it.rounds==0});agents.zip(trained.agents).forEach{(a,b)->a.adopt(b)}}
    fun evaluate(values:Set<Int>){val encoded=if(game==Game.LOTTO)values.map{it+1}.toSet()else values;agents.forEach{it.learn(encoded)}}
    fun display(n:Int)=if(game==Game.LOTTO)n-1 else n
    fun save(out:DataOutputStream){agents.forEach{it.save(out)}}
    fun load(input:DataInputStream){agents.forEach{it.load(input,6)}}
    fun saveIds(out:DataOutputStream){agents.forEach{out.writeUTF(it.stableId);it.saveRecent(out)}}
    fun loadIds(input:DataInputStream,withRecent:Boolean=true){agents.forEach{it.stableId=java.util.UUID.fromString(input.readUTF()).toString();if(withRecent)it.loadRecent(input)};require(agents.map{it.stableId}.distinct().size==agents.size)}
    fun eligible(d:Draw)=d.extra.size==agents.size && (game==Game.LOTTO || d.date>=LocalDate.of(2022,3,25))
}
class Lab(val game:Game){
    var engine=Engine(game)
    val extra=ExtraPool(game)
    var lastDate:LocalDate?=null
    var target:LocalDate?=null
    var preparedAt:java.time.Instant?=null;private set
    var trainedUntil:LocalDate?=null;private set
    fun adopt(trained:Lab){require(game==trained.game&&target==null&&engine.round==0&&trained.lastDate!=null);engine.adopt(trained.engine);extra.adopt(trained.extra);trainedUntil=trained.lastDate}
    val traces=mutableListOf<String>()
    private var pendingTrace=""
    var pendingSets:List<List<Int>> = emptyList();private set
    var pendingExtraSets:List<List<Int>> = emptyList();private set
    var pendingMapScores:List<Double> = emptyList();private set
    fun extraForSet(index:Int):List<Int> = pendingExtraSets.getOrNull(index) ?: extra.agents.mapNotNull{it.last?.number?.let(extra::display)}
    val setHistory=mutableListOf<String>()
    private fun capture(date:LocalDate,includeExtra:Boolean)=buildString {
        appendLine("$date · înainte de evaluare · ${engine.agents.size} agenți")
        engine.agents.forEach{appendLine("A${it.id} · UUID ${it.stableId} · ${it.decisionTrace()}")}
        if(includeExtra)extra.agents.forEach{appendLine("E${it.id} · UUID ${it.stableId} · ${it.decisionTrace()}")}
    }
    private fun finishTrace(result:String){if(pendingTrace.isNotEmpty()){traces.add(pendingTrace+"Rezultat: "+result);while(traces.size>25)traces.removeAt(0)};pendingTrace=""}
    fun prepare(date:LocalDate,prior:List<Draw>,setLimit:Int=5,filter:Boolean=false){require(setLimit in 1..100);require(target==null && prior.none{it.date>=date} && (trainedUntil==null || date>trainedUntil));engine.propose(Profile(game,prior));extra.propose(prior);val sets=MapSets.build(game,engine,extra,prior,setLimit,filter);pendingSets=sets.map{it.main};pendingExtraSets=sets.map{it.extra};pendingMapScores=sets.map{it.score};pendingTrace=capture(date,true);target=date;preparedAt=java.time.Instant.now()}
    fun resolve(row:Draw):Boolean{if(row.date!=target)return false;if(!extra.eligible(row))return false;engine.evaluate(row.numbers);extra.evaluate(row.extra);lastDate=row.date;history.add(record(row)+" | Pregătit: ${preparedAt?:"—"}");finishTrace(history.last());if(pendingSets.isNotEmpty()){
        val aux=extra.agents.mapNotNull{it.last?.number?.let{n->extra.display(n)}};val eh=aux.count{it in row.extra}
        setHistory.add(buildString{appendLine("${row.date} · ${pendingSets.size} seturi evaluate · ${engine.agents.size} agenți principali · Agenți extra ${aux.joinToString()} ($eh/${aux.size})");pendingSets.forEachIndexed{i,v->val x=extraForSet(i);appendLine("${i+1}. ${v.joinToString()} · ${v.count{it in row.numbers}}/${game.drawn} principale | Extra ${x.joinToString()} · ${x.count{it in row.extra}}/${x.size}")}})
        while(setHistory.size>100)setHistory.removeAt(0)
    };pendingSets=emptyList();pendingExtraSets=emptyList();pendingMapScores=emptyList();target=null;preparedAt=null;history[history.lastIndex]+=" | "+AdaptivePopulation.organic(engine,row.numbers,history.dropLast(1));return true}
    private fun record(row:Draw)= "${row.date}: "+engine.agents.joinToString(" "){"A${it.id}:${it.last!!.number}${if(it.last!!.number in row.numbers)"✓" else "×"}"}+" | "+(if(extra.eligible(row))extra.agents.joinToString(" "){ "E${it.id}:${extra.display(it.last!!.number)}${if(extra.display(it.last!!.number) in row.extra)"✓" else "×"}"}else "Extra indisponibil")
    val history=mutableListOf<String>()
    fun step(row:Draw,prior:List<Draw>){require((lastDate==null || row.date>lastDate) && prior.none{it.date>=row.date});engine.propose(Profile(game,prior));if(extra.eligible(row))extra.propose(prior);pendingTrace=capture(row.date,extra.eligible(row));if(extra.eligible(row))extra.evaluate(row.extra);engine.evaluate(row.numbers);lastDate=row.date;history.add(record(row));finishTrace(history.last());history[history.lastIndex]+=" | "+AdaptivePopulation.organic(engine,row.numbers,history.dropLast(1));}
    fun save(out:OutputStream){val d=DataOutputStream(out);d.writeInt(8);d.writeUTF(lastDate?.toString()?:"");d.writeUTF(target?.toString()?:"");d.writeUTF(preparedAt?.toString()?:"");d.writeUTF(trainedUntil?.toString()?:"");engine.save(d);extra.save(d);d.writeInt(history.size);history.forEach{d.writeUTF(it)};writeText(d,pendingTrace);d.writeInt(traces.size);traces.forEach{writeText(d,it)};d.writeInt(pendingSets.size);pendingSets.forEach{v->v.forEach{d.writeInt(it)}};d.writeInt(setHistory.size);setHistory.forEach{writeText(d,it)};extra.saveIds(d);d.writeInt(pendingExtraSets.size);pendingExtraSets.forEach{v->v.forEach{d.writeInt(it)}};d.writeInt(pendingMapScores.size);pendingMapScores.forEach{d.writeDouble(it)};d.flush()}
    companion object{
        private fun writeText(d:DataOutputStream,s:String){val b=s.toByteArray(Charsets.UTF_8);require(b.size<=1024*1024);d.writeInt(b.size);d.write(b)}
        private fun readText(d:DataInputStream):String{val n=d.readInt();require(n in 0..1024*1024);val b=ByteArray(n);d.readFully(b);return b.toString(Charsets.UTF_8)}
        fun restore(game:Game,source:InputStream):Lab{val d=DataInputStream(source);val version=d.readInt();require(version in 1..8);val l=Lab(game);l.lastDate=d.readUTF().takeIf{it.isNotEmpty()}?.let{LocalDate.parse(it)};l.target=d.readUTF().takeIf{it.isNotEmpty()}?.let{LocalDate.parse(it)};if(version>=2)l.preparedAt=d.readUTF().takeIf{it.isNotEmpty()}?.let{java.time.Instant.parse(it)};if(version>=3)l.trainedUntil=d.readUTF().takeIf{it.isNotEmpty()}?.let{LocalDate.parse(it)};l.engine=Engine.restore(d);require(l.engine.game==game);l.extra.load(d);val count=d.readInt();require(count in 0..100000);repeat(count){l.history.add(d.readUTF())};if(version>=4){l.pendingTrace=readText(d);val n=d.readInt();require(n in 0..25);repeat(n){l.traces.add(readText(d))}};if(version>=5){val n=d.readInt();require(n in 0..100);l.pendingSets=List(n){List(game.drawn){d.readInt().also{require(it in 1..game.size)}}.also{require(it.distinct().size==game.drawn)}};require(l.pendingSets.distinct().size==n);val h=d.readInt();require(h in 0..100);repeat(h){l.setHistory.add(readText(d))}};if(version>=6)l.extra.loadIds(d,version>=7);if(version>=8){val n=d.readInt();require(n==0||n==l.pendingSets.size);val range=if(game==Game.EURO)1..12 else 0..9;l.pendingExtraSets=List(n){List(l.extra.agents.size){d.readInt().also{require(it in range)}}.also{require(it.distinct().size==l.extra.agents.size)}};val m=d.readInt();require(m==n);l.pendingMapScores=List(m){d.readDouble().also{require(it.isFinite())}}};return l}}
}
