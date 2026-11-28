package com.neuroprobability
import java.io.*
import java.time.LocalDate
import kotlin.random.Random

// Independent experiment for the auxiliary number pool. No shared weights with main agents.
class ExtraPool(val game:Game) {
    val size=if(game==Game.EURO)12 else 10
    val agents=List(if(game==Game.EURO)2 else 1){Agent(it+1,size,Random(Random.nextInt()))}
    fun propose(prior:List<Draw>){val rows=prior.filter{eligible(it)}.map{d->if(game==Game.LOTTO)d.extra.map{it+1}.toSet() else d.extra};val base=agents.size.toDouble()/size;val profile=Array(size){i->val n=i+1;fun freq(k:Int):Double{val tail=rows.takeLast(k);return if(tail.isEmpty())0.0 else ((tail.count{n in it}/tail.size.toDouble()-base)/base).coerceIn(-1.0,2.0)};val gap=rows.asReversed().indexOfFirst{n in it}.let{if(it<0)rows.size else it};doubleArrayOf(freq(10),freq(25),freq(50),freq(100),freq(500),freq(rows.size),(gap*base-1).coerceIn(-1.0,2.0),rows.asReversed().takeWhile{n in it}.size.toDouble().coerceAtMost(3.0)-base)};val used=mutableSetOf<Int>();agents.forEach{used.add(it.select(used,DoubleArray(size){1.0},profile).number)}}
    fun evaluate(values:Set<Int>){val encoded=if(game==Game.LOTTO)values.map{it+1}.toSet()else values;agents.forEach{it.learn(encoded)}}
    fun display(n:Int)=if(game==Game.LOTTO)n-1 else n
    fun save(out:DataOutputStream){agents.forEach{it.save(out)}}
    fun load(input:DataInputStream){agents.forEach{it.load(input,6)}}
    fun eligible(d:Draw)=d.extra.size==agents.size && (game==Game.LOTTO || d.date>=LocalDate.of(2022,3,25))
}
class Lab(val game:Game){
    var engine=Engine(game)
    val extra=ExtraPool(game)
    var lastDate:LocalDate?=null
    var target:LocalDate?=null
    fun prepare(date:LocalDate,prior:List<Draw>){require(target==null && prior.none{it.date>=date});engine.propose(Profile(game,prior));extra.propose(prior);target=date}
    fun resolve(row:Draw):Boolean{if(row.date!=target)return false;if(!extra.eligible(row))return false;engine.evaluate(row.numbers);extra.evaluate(row.extra);lastDate=row.date;history.add("${row.date}: "+engine.agents.joinToString(" "){"A${it.id}:${it.last!!.number}${if(it.last!!.number in row.numbers)"✓" else "×"}"});target=null;return true}
    val history=mutableListOf<String>()
    fun step(row:Draw,prior:List<Draw>){require(lastDate==null || row.date>lastDate);engine.propose(Profile(game,prior));if(extra.eligible(row)){extra.propose(prior);extra.evaluate(row.extra)};engine.evaluate(row.numbers);lastDate=row.date;history.add("${row.date}: "+engine.agents.joinToString(" "){"A${it.id}:${it.last!!.number}${if(it.last!!.number in row.numbers)"✓" else "×"}"});}
    fun save(out:OutputStream){val d=DataOutputStream(out);d.writeInt(1);d.writeUTF(lastDate?.toString()?:"");d.writeUTF(target?.toString()?:"");engine.save(d);extra.save(d);d.writeInt(history.size);history.forEach{d.writeUTF(it)};d.flush()}
    companion object{fun restore(game:Game,source:InputStream):Lab{val d=DataInputStream(source);require(d.readInt()==1);val l=Lab(game);l.lastDate=d.readUTF().takeIf{it.isNotEmpty()}?.let{LocalDate.parse(it)};l.target=d.readUTF().takeIf{it.isNotEmpty()}?.let{LocalDate.parse(it)};l.engine=Engine.restore(d);require(l.engine.game==game);l.extra.load(d);repeat(d.readInt()){l.history.add(d.readUTF())};return l}}
}
